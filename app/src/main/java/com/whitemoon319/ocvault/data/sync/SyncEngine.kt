package com.whitemoon319.ocvault.data.sync

import android.content.Context
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncPushRequest
import com.whitemoon319.ocvault.data.net.friendlyMessage
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/**
 * 一次同步的结果，给 UI 显示用。
 *
 * 刻意不做成异常：离线是常态，不是错误。「同步失败」这四个字对用户没有
 * 任何行动价值，他要知道的是「几条没推上去」和「是不是要重新登录」。
 */
data class SyncReport(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val error: String? = null,
    val pendingTarget: String? = null,
) {
    val ok: Boolean get() = error == null

    /** 一句话摘要，给设置页那行 InfoRow 用 */
    val summary: String
        get() = if (!ok) {
            error.orEmpty()
        } else {
            buildList {
                if (pushed > 0) add("推 $pushed")
                if (pulled > 0) add("拉 $pulled")
                if (conflicts > 0) add("冲突 $conflicts")
            }.joinToString(" · ").ifEmpty { "已是最新" }
        }
}

/**
 * 同步引擎。
 *
 * ── 顺序：先推后拉 ───────────────────────────────────────────
 *
 * 反过来（先拉后推）会让本地未推的改动静默消失：pull 拿回服务端版本，
 * 覆盖掉本地还没上去的那份，而用户以为自己的改动已经存了。
 *
 * 先推的好处是：服务端在推送阶段就把冲突判出来，冲突条目从此不再参与
 * 拉取覆盖（dirty 已被置 false，但 payload 留在 ConflictEntity 里）。
 *
 * ── 为什么不用「时间戳谁新留谁」──────────────────────────────
 *
 * 手机时钟不可信：时区、手动改时间、NTP 漂移。用时间戳判新旧，迟早出现
 * 「改得晚但时间早」的版本被覆盖，而且丢得无声无息。服务端的 rev 是它
 * 自己递增的，客户端伪造不了，是唯一可信的判据。
 */
class SyncEngine(
    private val ctx: Context,
    private val repo: VaultRepo,
    private val auth: HttpAuthProvider,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /**
     * 设备 ID。
     *
     * 只用于服务端日志/审计，不参与冲突判据 —— 判据只有 rev。
     * 存 SharedPreferences 而不是 Room：这是设备属性，不是用户数据，
     * 不该跟着账号走、也不该被同步。
     */
    private val deviceId: String by lazy {
        val p = ctx.getSharedPreferences("oc_device", Context.MODE_PRIVATE)
        p.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            p.edit().putString("device_id", it).apply()
        }
    }

    /* ═════════════════════ 编排 ═════════════════════ */

    /**
     * 一次同步。
     *
     * 这里只做三件事：取会话、按顺序跑推和拉、把结果和错误收拢成 [SyncReport]。
     *
     * ── 清理去哪了 ────────────────────────────────────────────
     *
     * 原来这个函数开头会「清假冲突、清过期墓碑」。那两件事和推拉数据没有
     * 因果关系，绑在这里的后果是**不同步就永远不清理**：用户离线一周，
     * 墓碑就堆一周。
     *
     * 现在它们在 [housekeeping] 里，由启动和每天一次单独触发 ——
     * 和服务端「每小时清一次墓碑」对齐，而不是「跟着用户点同步」。
     */
    suspend fun syncNow(confirmedTarget: String? = null): SyncReport {
        /*
         * 前置条件按后端分。
         *
         * 自建服务要登录（token 就是身份）；WebDAV 是用户自己的网盘，
         * 用 Basic 认证，不需要「登录」这一步 —— 只要配了地址就能同步。
         * 这里如果还无条件要求 session，WebDAV 用户会一直看到「未登录云端账号」。
         */
        val cfg = SyncBackendStore.config.value
        if (cfg.type == SyncBackendType.OcService && auth.current() == null) {
            return SyncReport(error = "未登录云端账号")
        }
        if (cfg.type == SyncBackendType.WebDav && !cfg.davReady) {
            return SyncReport(error = "未配置 WebDAV 地址")
        }
        val session = auth.current()
        val target = when (cfg.type) {
            SyncBackendType.OcService -> "http:" + (session?.userId ?: return SyncReport(error = "请先登录"))
            SyncBackendType.WebDav -> "dav:" + cfg.davUrl.trimEnd('/') + "\n" + cfg.davUser
        }
        val transport = SyncBackendStore.transport(ctx, cfg, session, target)

        var pushed = 0
        var conflicts = 0
        var pulled = 0

        try {
            if (!repo.syncStore.prepareTarget(target, confirmedTarget == target)) {
                return SyncReport(error = "同步目标已更改，请手动确认", pendingTarget = target)
            }
            val p = push(transport)
            pushed = p.pushed
            conflicts = p.conflicts
            pulled = pull(transport).pulled
            return SyncReport(pushed = pushed, pulled = pulled, conflicts = conflicts)
        /*
         * 取消不算同步失败。
         *
         * CancellationException 是 Exception 的子类，会被下面那个 catch
         * 接住，于是「用户退出了页面 / ViewModel 被清掉」会被记成一条同步
         * 错误，下次打开还显示「上次同步失败」。取消就是取消，不写库。
         */
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            /* 存人话，不存 e.message —— 这一列会被设置页原样显示 */
            val msg = if (e is SyncProgressException) e.reason else friendlyMessage(e)
            repo.syncStore.saveSyncError(msg)
            /*
             * 401 才清会话。服务不可达不是未登录 —— 把它当 401 会把用户
             * 在飞行模式下踢下线，然后他回来看不到自己的档案。
             */
            if (e is ApiException && e.isUnauthorized) auth.forget()
            return SyncReport(
                pushed = pushed, pulled = pulled, conflicts = conflicts, error = msg,
            )
        }
    }

    /* ═════════════════════ ① 推 ═════════════════════ */

    private data class PushOutcome(val pushed: Int, val conflicts: Int)

    /**
     * 把本地 dirty 的记录送上去。
     *
     * 三种回执的处理：
     * - `ok`：标已推，rev / serverSeq 回填
     * - `conflict`：先比对内容 —— 一样就只是「服务端收下了、响应丢了」，
     *   对齐 rev 收工，不打扰用户；不一样才记一条冲突
     * - 其它（未知状态）：**什么都不做**，保持 dirty 下次再试。
     *   按「成功」处理会把没推上去的记录标成已同步，那才是真丢数据。
     */
    private suspend fun push(transport: SyncTransport): PushOutcome {
        var pushed = 0
        var conflicts = 0

        val dirty = repo.dirtyItems()
        for (batch in batches(dirty)) {
            val ops = batch.map { checkNotNull(toOp(it)) { "记录格式错误，无法上传：${it.id}" } }
            if (ops.isEmpty()) continue

            val resp = transport.push(deviceId, ops)
            check(resp.results.size == ops.size && resp.results.map { it.id }.toSet() == ops.map { it.id }.toSet()) {
                "同步服务返回的确认记录不完整"
            }
            for (r in resp.results) {
                when (r.status) {
                    "ok" -> {
                        repo.syncStore.markPushed(batch.first { it.id == r.id }, r.rev, r.serverSeq)
                        pushed++
                    }

                    "conflict" -> {
                        val srv = checkNotNull(r.server) { "缺少冲突版本，请重试" }
                        val local = repo.rawItem(r.id)
                        if (local != null) {
                            if (repo.syncStore.adoptIfSameContent(local, srv)) {
                                pushed++
                            } else {
                                repo.syncStore.recordConflict(local, srv)
                                conflicts++
                            }
                        }
                    }

                    else -> error("同步服务未确认记录：${r.id}")
                }
            }
        }
        if (dirty.isNotEmpty()) repo.syncStore.savePushed(nowMs())
        return PushOutcome(pushed, conflicts)
    }

    /* ═════════════════════ ② 拉 ═════════════════════ */

    private data class PullOutcome(val pulled: Int)

    private suspend fun pull(transport: SyncTransport): PullOutcome {
        var pulled = 0
        var since = repo.syncStore.syncCursor()
        var rounds = 0

        while (rounds++ < MAX_PULL_ROUNDS) {
            val resp = transport.pull(since, PULL_PAGE)
            val next = nextPullCursor(since, resp.serverSeq, resp.changes.size, resp.hasMore)
            resp.changes.forEach { rec ->
                if (repo.syncStore.applyRemote(rec)) pulled++
            }
            since = next
            repo.syncStore.savePulled(since, nowMs())

            transport.confirmPull()
            if (!resp.hasMore) return PullOutcome(pulled)
        }
        throw SyncProgressException("本轮同步已到分页上限，仍有数据待拉取，请再次同步")
    }

    /* ═════════════════════ 清理（和同步无关） ═════════════════════ */

    /**
     * 数据清理。**别把它挪回 [syncNow]**。
     *
     * 这两件事的成本是 O(表大小)，一天做一次就够；而同步是「用户改一个字
     * 就可能触发」的频率。绑在一起的代价是把全表扫描摊到每一次同步上。
     *
     * 每一项独立 runCatching：一项失败不该拖住另一项，但失败要留日志 ——
     * 原来这里是静默吞掉的，清理一直不成功也没人知道。
     */
    suspend fun housekeeping() {
        runCatching { repo.syncStore.purgeIdenticalConflicts() }
            .onFailure { android.util.Log.w(TAG, "清理假冲突失败", it) }
        runCatching { repo.purgeOldTombstones() }
            .onFailure { android.util.Log.w(TAG, "清理过期墓碑失败", it) }
    }

    /**
     * 按「条数」和「字节」双上限切批。
     *
     * ── 为什么不能只按条数 ──────────────────────────────────────
     *
     * 原来只有 `chunked(MAX_OPS_PER_PUSH)` = 每次 200 条，完全不看大小。
     * 而一条角色的 payload 是可能接近 1MB 的（图集 6 张 base64，单张
     * 约 160KB —— 见 GalleryStore）。200 条满载就是上百 MB，服务端
     * `MAX_PUSH_BODY` 8MB 直接返回 413。
     *
     * 更难受的是**整批失败**：一条大记录会拖着同批 199 条小记录一起推不上去，
     * 而且每次重试都一模一样，永远过不去。
     *
     * 单条超过预算时仍然让它单独成批：宁可那一条自己去撞 413（错误能落到
     * 具体是哪条），也不要它把别人的记录一起拖住。
     */
    private fun batches(items: List<ItemEntity>): List<List<ItemEntity>> {
        val out = ArrayList<List<ItemEntity>>()
        var cur = ArrayList<ItemEntity>()
        var bytes = 0L
        for (e in items) {
            /*
             * 按 UTF-8 字节数算，不是 String.length。
             *
             * `length` 是 UTF-16 码元数，一个汉字只算 1；而服务端量的是
             * 字节（readBody 里 size 就是 Buffer 长度），汉字 3 字节。
             *
             * 用字符数当字节，4MB 的客户端预算在纯中文内容下实际是 12MB ——
             * 服务端 MAX_PUSH_BODY 8MB 直接 413，而且整批回滚。
             */
            val size = e.payload.toByteArray(Charsets.UTF_8).size.toLong()
            val full = cur.size >= MAX_OPS_PER_PUSH || bytes + size > MAX_PUSH_BYTES
            if (cur.isNotEmpty() && full) {
                out += cur
                cur = ArrayList()
                bytes = 0L
            }
            cur += e
            bytes += size
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /**
     * 本地行 → 推送操作。
     *
     * payload 解析失败就返回 null 跳过：推一个空对象上去会覆盖服务端那份
     * 好的数据，比不推伤害大得多。这条会保持 dirty，等下次同步再试。
     */
    private fun toOp(e: ItemEntity): SyncOp? {
        val payload = runCatching {
            json.parseToJsonElement(e.payload) as? JsonObject
        }.getOrNull() ?: return null

        return SyncOp(
            id = e.id,
            kind = e.kind,
            baseRev = e.rev,
            deleted = e.deleted,
            payload = payload,
            clientUpdatedAt = e.clientUpdatedAt,
        )
    }

    private companion object {
        const val TAG = "SyncEngine"

        /** 服务端单次上限（超了 413 too_many_ops） */
        const val MAX_OPS_PER_PUSH = 200
        /**
         * 单批 payload 的字节预算。
         *
         * 服务端 `MAX_PUSH_BODY` 是 8MB，这里取一半：JSON 结构、base64 转义、
         * 以及 SyncOp 外层的包装都会再多占一些，留出余量比卡着上限安全。
         */
        const val MAX_PUSH_BYTES = 4L * 1024 * 1024
        const val PULL_PAGE = 200

        /**
         * 拉取最多翻多少轮。
         *
         * 正常情况 1-2 轮就结束（几百条数据）。50 轮是 1 万条，够任何真实
         * 用量；到这里还没完，说明服务端的 hasMore 有问题，继续转只会
         * 把用户流量烧光。
         */
        const val MAX_PULL_ROUNDS = 50
    }
}

private class SyncProgressException(val reason: String) : IllegalStateException(reason)

internal fun nextPullCursor(since: Long, serverSeq: Long, count: Int, hasMore: Boolean): Long {
    if (hasMore && (count == 0 || serverSeq <= since)) {
        throw SyncProgressException("远端分页未推进，请稍后重试同步")
    }
    return maxOf(since, serverSeq)
}
