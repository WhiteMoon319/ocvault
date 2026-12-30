package com.whitemoon319.ocvault.data.webdav

import androidx.core.content.edit
import android.content.Context
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.time.TimeTrack
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.net.SyncPullResponse
import com.whitemoon319.ocvault.data.net.SyncPushResponse
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.sync.SyncTransport
import kotlinx.serialization.json.Json

internal interface DavFiles {
    suspend fun list(path: String = ""): List<DavEntry>
    suspend fun get(path: String): ByteArray?
    suspend fun getVersioned(path: String): Pair<ByteArray, String?>?
    suspend fun put(path: String, bytes: ByteArray, ifMatch: String? = null, createOnly: Boolean = false): String
}

/**
 * 用 WebDAV 当同步后端。
 *
 * ── 和自建后端的语义对应 ────────────────────────────────────
 *
 * | 自建后端 | 这里 |
 * |---|---|
 * | 一行数据库记录 | 一个 JSON 文件：`{kind}/{id}.json` |
 * | 服务端递增的 rev | 文件里自带的 rev（客户端维护，写入时 +1） |
 * | 服务端比对 baseRev | `If-Match: <ETag>`，对不上服务端回 412 |
 * | serverSeq 游标增量 | ETag 缓存：只有 ETag 变了才下载 |
 * | 服务端裁决冲突并回传 server 版本 | 412 后自己 GET 一份当 server 版本 |
 *
 * 关键点是 **ETag 承担了 serverSeq + 服务端 rev 校验两个职责**：
 * 它由服务端在每次写入后重新生成，客户端伪造不了，等价于「这份文件现在是
 * 第几版」。所以冲突判据仍然不依赖设备时钟 —— 这一点比什么都重要。
 *
 * ── 为什么不用文件 mtime 当游标 ──────────────────────────────
 *
 * 大多数 WebDAV 服务器的 `getlastmodified` 只精确到秒。同一秒内改两条记录，
 * 游标推过去之后剩下的那条就永远拉不到了。ETag 没有这个问题，它是内容哈希
 * 或版本串，粒度是「每次写入」。
 */
class WebDavTransport internal constructor(
    private val client: DavFiles,
    private val etagOf: (String) -> String,
    private val rememberEtag: (String, String) -> Unit,
) : SyncTransport {
    constructor(ctx: Context, target: String, client: WebDavClient) : this(
        client,
        { path -> ctx.getSharedPreferences("oc_webdav_etag", Context.MODE_PRIVATE)
            .getString("$target\n$path", "").orEmpty() },
        { path, tag -> ctx.getSharedPreferences("oc_webdav_etag", Context.MODE_PRIVATE)
            .edit { putString("$target\n$path", tag) } },
    )

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /**
     * ETag 缓存：`路径 → ETag`。
     *
     * 存 SharedPreferences 而不是 Room：这是「上次同步时看到的样子」，
     * 丢了最多多下载一轮，不影响正确性；放进 Room 反而要加表、加迁移。
     */
    private val pending = mutableMapOf<String, String>()

    private fun pathOf(kind: String, id: String) = "$kind/$id.json"

    override suspend fun capabilities() = SyncStatResponse(kinds = Kind.entries.map { it.wire })

    // A different device may have restored the project after our preceding page. DAV only
    // supports single-file conditions, so re-read the parent immediately before each child PUT.
    private suspend fun cascadeAllowed(op: SyncOp): Boolean {
        val context = op.deleteContext ?: return true
        if (context.scope == "item") return true
        val pid = context.projectId
        require(context.scope == "project" && op.deleted && pid.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        val parent = client.get(pathOf(Kind.Project.wire, pid))?.let(::parseRecord) ?: return false
        return parent.id == pid && parent.kind == Kind.Project.wire && parent.deleted &&
            parent.rev == context.projectRev && parent.clientUpdatedAt == context.deletedAt
    }

    override suspend fun push(deviceId: String, ops: List<SyncOp>): SyncPushResponse {
        val results = ArrayList<SyncOpResult>(ops.size)
        var maxSeq = 0L

        for (op in ops) {
            val path = pathOf(op.kind, op.id)
            /* 现有那份（可能没有） */
            val response = client.getVersioned(path)
            val existingBytes = response?.first
            val existing = existingBytes?.let {
                parseRecord(it)?.takeIf { record -> record.id == op.id && record.kind == op.kind }
                    ?: throw DavException(409, "远端记录损坏或不匹配，已停止写入")
            }
            val block = op.kind == Kind.TimeBlock.wire
            val tracked = op.kind == Kind.TimeTrack.wire || block
            if (block) {
                require(!op.deleted)
                com.whitemoon319.ocvault.data.time.TrackPart.read(op.id,op.payload.toString())
                if (existing != null) require(!existing.deleted && existing.payload == op.payload)
            } else if (tracked) {
                TimeTrack.validate(op.id, op.payload.toString(), op.deleted)
                if (existing != null) TimeTrack.validate(existing.id, existing.payload.toString(), existing.deleted)
            }
            val existingEtag = response?.second

            val binary = op.kind == Kind.WorldFile.wire || op.kind == Kind.WorldPart.wire
            // SyncEngine sends the project first. A failed conditional PUT must not be followed
            // by a successful deletion of either history file on this non-transactional target.
            val parentFailed = op.deleted && (op.kind == Kind.Timeline.wire || op.kind == Kind.TimeTrack.wire) &&
                ops.any { parent -> parent.kind == Kind.Project.wire && parent.deleted &&
                    (op.id == "timeline-${parent.id}" || op.id == TimeTrack.key(parent.id)) &&
                    results.none { it.id == parent.id && it.status == "ok" || it.id == parent.id &&
                        it.server?.deleted == true && it.server.clientUpdatedAt == parent.clientUpdatedAt } }
            if (parentFailed && existing == null) throw DavException(409, "企划删除未确认，已保留历史")
            if (existing != null && (parentFailed || existing.rev != op.baseRev ||
                    binary && existing.payload.isNotEmpty() && existing.payload != op.payload)) {
                /*
                 * 版本对不上。这和自建后端返回 conflict 是一样的处境：
                 * 把云端那一份原样交回去，由引擎决定是「内容相同就收工」
                 * 还是「记一条冲突给用户选」。
                 */
                results.add(
                    SyncOpResult(
                        id = op.id,
                        status = "conflict",
                        rev = existing.rev,
                        serverSeq = existing.serverSeq,
                        server = existing,
                    )
                )
                continue
            }

            if (existing != null && (existingEtag.isNullOrBlank() || existingEtag.startsWith("W/") ||
                    tracked && !strongTag.matches(existingEtag))) {
                throw DavException(409, "WebDAV 未提供可用于条件写入的 ETag，已停止覆盖")
            }
            if (!cascadeAllowed(op)) {
                if (existing == null) results.add(SyncOpResult(op.id, "deferred"))
                else results.add(SyncOpResult(op.id, "conflict", existing.rev, existing.serverSeq, server = existing))
                continue
            }
            val nextRev = op.baseRev + 1
            val record = SyncRecord(
                id = op.id,
                kind = op.kind,
                rev = nextRev,
                serverSeq = System.currentTimeMillis(),
                deleted = op.deleted,
                payload = op.payload,
                clientUpdatedAt = op.clientUpdatedAt,
                updatedAt = System.currentTimeMillis(),
            )
            val body = json.encodeToString(SyncRecord.serializer(), record).toByteArray()

            val newEtag = try {
                client.put(
                    path = path,
                    bytes = body,
                    /*
                     * 有旧版本时必须带 If-Match：万一在「GET 到 PUT」这个
                     * 窗口里别的设备写了一次，服务端会回 412，我们就能
                     * 重新按冲突处理，而不是把人家的改动盖掉。
                     */
                    ifMatch = if (existing != null) existingEtag else null,
                    createOnly = existing == null,
                )
            } catch (e: DavException) {
                if (e.isPreconditionFailed) {
                    /* 窗口里被别人抢先写了，重读一次按冲突上报 */
                    val fresh = client.get(path)?.let { parseRecord(it) }
                    if (tracked) {
                        if (fresh == null || fresh.id != op.id || fresh.kind != op.kind) throw e
                        if (block) require(!fresh.deleted && fresh.payload == op.payload)
                        else TimeTrack.validate(fresh.id, fresh.payload.toString(), fresh.deleted)
                    }
                    results.add(
                        SyncOpResult(
                            id = op.id,
                            status = "conflict",
                            rev = fresh?.rev ?: 0,
                            server = fresh,
                        )
                    )
                    continue
                }
                throw e
            }

            // Some providers acknowledge an ignored PUT. Only advance the local revision and
            // ETag after the same complete snapshot has actually been read back.
            if (tracked) {
                val saved = client.getVersioned(path)
                if (saved == null || !saved.first.contentEquals(body) || !strongTag.matches(saved.second.orEmpty()) ||
                    saved.second == existingEtag)
                    throw DavException(409, "多线记录写入后未能完整核对，请检查远端版本")
                rememberEtag(path, saved.second.orEmpty().trim('"'))
            } else if (newEtag.isNotEmpty()) rememberEtag(path, newEtag)
            maxSeq = maxOf(maxSeq, record.serverSeq)
            results.add(
                SyncOpResult(
                    id = op.id,
                    status = "ok",
                    rev = nextRev,
                    serverSeq = record.serverSeq,
                )
            )
        }
        return SyncPushResponse(results = results, deviceId = deviceId, serverTime = System.currentTimeMillis())
    }

    // Build one directory snapshot per scan. Advance only after the caller commits the page.
    private var remaining: ArrayDeque<DavEntry>? = null
    private var pageSize = 0

    override suspend fun pull(since: Long, limit: Int): SyncPullResponse {
        val queue = remaining ?: ArrayDeque<DavEntry>().also { work ->
            for (kind in Kind.entries) {
                val entries = try { client.list(kind.wire) }
                    catch (e: DavException) { if (e.isNotFound) emptyList() else throw e }
                for (entry in entries) {
                    if (entry.isDirectory || !entry.path.endsWith(".json")) continue
                    val name = entry.path.removePrefix(kind.wire + "/").removeSuffix(".json")
                    require(name.isNotBlank() && '/' !in name && '\\' !in name &&
                        entry.path == pathOf(kind.wire, name) && name.none { it in "?#%" }) { "远端目录与记录不匹配" }
                    if (!canSkipDavFile(since, etagOf(entry.path), entry.etag)) work.add(entry)
                }
            }
            remaining = work.takeIf { it.isNotEmpty() }
        }
        pageSize = 0
        pending.clear()
        val changes = arrayListOf<SyncRecord>()
        var bytes = 0L
        var maxSeq = since
        for (entry in queue) {
            if (changes.size >= limit.coerceAtLeast(1) || bytes >= 4L * 1024 * 1024) break
            pageSize++
            val body = client.get(entry.path) ?: continue
            val record = checkNotNull(parseRecord(body)) { "无法读取远端记录：${entry.path}" }
            require(record.kind in Kind.entries.map { it.wire } && pathOf(record.kind, record.id) == entry.path &&
                '/' !in record.id && '\\' !in record.id) { "远端文件归属不匹配" }
            pending[entry.path] = entry.etag
            changes.add(record)
            bytes += body.size
            maxSeq = maxOf(maxSeq, entry.lastModified, record.serverSeq)
        }
        val more = pageSize < queue.size
        // DAV cursors indicate an initialized target. ETags, not clocks, govern skipping.
        return SyncPullResponse(changes, if (more) maxOf(since + 1, maxSeq) else maxSeq, more)
    }

    private fun parseRecord(bytes: ByteArray): SyncRecord? = runCatching {
        json.decodeFromString(SyncRecord.serializer(), bytes.decodeToString())
    }.getOrNull()

    override fun confirmPull() {
        remaining?.let { queue ->
            repeat(pageSize) { queue.removeFirst() }
            if (queue.isEmpty()) remaining = null
        }
        pageSize = 0
        pending.forEach { (path, etag) -> rememberEtag(path, etag) }
        pending.clear()
    }

}

private val strongTag = Regex("\"[!#-~\\x80-\\xFF]+\"")

// 切换目标会重置 Room 游标，但该目标在偏好设置中可能仍有上次的 ETag。
internal fun canSkipDavFile(since: Long, known: String, remote: String): Boolean =
    since > 0 && known.isNotEmpty() && known == remote
