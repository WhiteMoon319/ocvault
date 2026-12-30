package com.whitemoon319.ocvault.data.sync

import androidx.core.content.edit
import android.content.Context
import com.whitemoon319.ocvault.data.auth.HttpAuthProvider
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.friendlyMessage
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val deferred: Int = 0,
) {
    val ok: Boolean get() = error == null && deferred == 0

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

    private val deviceId: String by lazy {
        val p = ctx.getSharedPreferences("oc_device", Context.MODE_PRIVATE)
        p.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            p.edit { putString("device_id", it) }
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
        return exchange(transport, target, confirmedTarget)
    }

    internal suspend fun exchange(transport: SyncTransport, target: String, confirmedTarget: String? = null): SyncReport {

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
            val received = pull(transport)
            pulled = received.pulled
            conflicts += received.conflicts
            return SyncReport(pushed = pushed, pulled = pulled, conflicts = conflicts, deferred = p.deferred)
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
            return SyncReport(
                pushed = pushed, pulled = pulled, conflicts = conflicts, error = msg,
            )
        }
    }

    /* ═════════════════════ ① 推 ═════════════════════ */

    private data class PushOutcome(val pushed: Int, val conflicts: Int, val deferred: Int = 0)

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

        val dirty = repo.dirtyIds()
        if (dirty.isEmpty()) return PushOutcome(0, 0)
        val stat = transport.capabilities()
        var deferred = 0
        val v2 = stat.pushProtocol() == 2
        val limit = stat.maxPushOps.coerceIn(1, MAX_OPS_PER_PUSH)
        val batch = mutableListOf<ItemEntity>()
        val ops = mutableListOf<SyncOp>()

        // One retry per automatically reconciled book. A second race needs an explicit decision.
        val retry = linkedSetOf<String>()
        suspend fun flush(allowRetry: Boolean = true) {
            if (ops.isEmpty()) return

            val resp = transport.push(deviceId, ops.toList())
            check(resp.results.size == ops.size && resp.results.map { it.id }.toSet() == ops.map { it.id }.toSet()) {
                "同步服务返回的确认记录不完整"
            }
            for (r in resp.results) {
                val index = batch.indexOfFirst { it.id == r.id }
                when (r.status) {
                    "ok" -> {
                        require(!r.merged || ops[index].merge || (v2 && ops[index].isInitialViewAck(r))) {
                            "服务端返回了未请求的合并"
                        }
                        if (repo.syncStore.markPushed(batch[index], r, ops[index].payload.toString())) {
                            pushed++
                        } else conflicts++
                    }

                    "deferred" -> {
                        require(ops[index].deleted && ops[index].deleteContext != null)
                        deferred++
                    }
                    "lineApplied" -> {
                        val sent = batch[index]
                        val canonical = requireNotNull(r.server)
                        require(ops[index].payload["format"].toString() == "3" && canonical.id == sent.id &&
                            sent.kind == com.whitemoon319.ocvault.data.model.Kind.TimeTrack.wire && canonical.kind == sent.kind && !canonical.deleted &&
                            canonical.rev == r.rev && r.rev > sent.rev && canonical.serverSeq == r.serverSeq)
                        // Missing pages leave the old local view dirty until pull verifies the assembly.
                        repo.syncStore.reconcileTracks(sent,canonical)
                        pushed++
                    }
                    "conflict" -> {
                        val srv = checkNotNull(r.server) { "缺少冲突版本，请重试" }
                        require(srv.id == r.id && srv.kind == batch[index].kind) { "冲突记录与提交不匹配" }
                        val local = repo.rawItem(r.id)
                        if (local != null) {
                            if (allowRetry && repo.syncStore.reconcileTracks(local, srv)) {
                                if (repo.rawItem(r.id)?.dirty == true) retry += r.id else pushed++
                            } else if (repo.syncStore.adoptIfSameContent(local, srv)) {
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
            batch.clear()
            ops.clear()
        }

        withContext(Dispatchers.Default) {
            var bytes = 0L
            val grouped = hashSetOf<String>()
            val history = setOf(Kind.Project.wire, Kind.Timeline.wire, Kind.TimeTrack.wire)
            // Keep file chunks out of the initial in-memory dirty snapshot.
            for (page in dirty.chunked(12)) for (row in repo.dirtyPage(page)) {
                if (row.isGroupCheckpoint() || row.id in grouped) continue
                if (row.deleted && row.kind in history) {
                    flush()
                    bytes = 0
                    val group = repo.syncStore.deletionGroup(row)
                    val deletes = group.map { it.toSyncOp(null) }
                    grouped.addAll(group.map { it.id })
                    if (group.isEmpty() || group.size > limit || group.any { !stat.canPush(it.kind) } ||
                        deletes.sumOf { it.encodedBytes().toLong() } > MAX_PUSH_BYTES) {
                        deferred += group.size.coerceAtLeast(1)
                        continue
                    }
                    batch.addAll(group)
                    ops.addAll(deletes)
                    flush()
                    continue
                }
                if (!stat.canPush(row.kind)) { deferred++; continue }
                if (!row.deleted && row.kind == com.whitemoon319.ocvault.data.model.Kind.TimeTrack.wire && row.payload != "{}") {
                    val head = com.whitemoon319.ocvault.data.time.trialJson.decodeFromString<com.whitemoon319.ocvault.data.time.TimeTrack>(row.payload)
                    if (head.format == 2) {
                        flush()
                        bytes = 0
                        if (!stat.canPush(com.whitemoon319.ocvault.data.model.Kind.TimeBlock.wire) || !repo.syncStore.partsReady(row)) {
                            deferred++
                            continue
                        }
                    }
                }
                val base = if (v2) repo.syncStore.baseFor(row) else null
                val raw = row.toSyncOp(base)
                val normal = if (row.deleted) repo.syncStore.checkedDelete(row, raw) else raw
                if (normal == null) { deferred++; continue }
                val delta = if (base != null && row.kind == com.whitemoon319.ocvault.data.model.Kind.TimeTrack.wire && "lineEditsV1" in stat.features &&
                    stat.canPush("timeBlock")) repo.syncStore.lineCommit(row,base) else null
                val op = if (delta == null) normal else normal.copy(payload=delta)
                val size = op.encodedBytes()
                if (batch.size >= limit || bytes + size > MAX_PUSH_BYTES) {
                    flush()
                    bytes = 0
                }
                batch += row
                ops += op
                bytes += size
            }
            flush()
            for (id in retry) {
                val row = repo.dirtyPage(listOf(id)).singleOrNull() ?: continue
                if (row.kind != com.whitemoon319.ocvault.data.model.Kind.TimeTrack.wire) continue
                val head = com.whitemoon319.ocvault.data.time.trialJson.decodeFromString<com.whitemoon319.ocvault.data.time.TimeTrack>(row.payload)
                if (!row.deleted && head.format == 2 && (!stat.canPush(com.whitemoon319.ocvault.data.model.Kind.TimeBlock.wire) || !repo.syncStore.partsReady(row))) {
                    deferred++
                    continue
                }
                batch += row
                ops += row.toSyncOp(null)
                flush(allowRetry = false)
            }
        }
        if (pushed + conflicts > 0) repo.syncStore.savePushed(nowMs())
        return PushOutcome(pushed, conflicts, deferred)
    }

    /* ═════════════════════ ② 拉 ═════════════════════ */

    private data class PullOutcome(val pulled: Int, val conflicts: Int)

    private suspend fun pull(transport: SyncTransport): PullOutcome {
        var pulled = 0
        var conflicts = 0
        var since = repo.syncStore.syncCursor()
        var rounds = 0

        while (transport is com.whitemoon319.ocvault.data.webdav.WebDavTransport || rounds++ < MAX_PULL_ROUNDS) {
            val resp = transport.pull(since, PULL_PAGE)
            val next = nextPullCursor(since, resp.serverSeq, resp.changes.size, resp.hasMore)
            // A fresh DAV scan that stops early must still restart at zero.
            val defer = resp.hasMore && transport is com.whitemoon319.ocvault.data.webdav.WebDavTransport
            val page = repo.syncStore.applyPage(resp.changes, next.takeUnless { defer })
            since = next
            pulled += page.applied
            conflicts += page.conflicts
            transport.confirmPull()
            if (!resp.hasMore) return PullOutcome(pulled, conflicts)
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
        runCatching { repo.syncStore.reviewPartialDeletions() }
        runCatching { repo.syncStore.purgeIdenticalConflicts() }
            .onFailure { android.util.Log.w(TAG, "清理假冲突失败", it) }
        runCatching { repo.purgeOldTombstones() }
            .onFailure { android.util.Log.w(TAG, "清理过期墓碑失败", it) }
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
