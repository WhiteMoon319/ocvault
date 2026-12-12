package com.whitemoon319.ocvault.data.repo
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.sync.MergeDecision
import com.whitemoon319.ocvault.data.sync.MergePolicy
import com.whitemoon319.ocvault.data.sync.PayloadDelta
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction

internal class SyncStore(private val db: AppDb, private val uid: String) {
    private val items = db.items()
    private val conflicts = db.conflicts()
    private val syncState = db.syncState()

    /**
     * 推送被判冲突，但两边内容其实一样 —— 直接对齐 rev，不当冲突记。
     *
     * ── 这种「假冲突」怎么来的 ────────────────────────────────
     *
     * 服务端判冲突只看 `baseRev !== 当前 rev`，不看内容。而请求可能**已经送达
     * 服务端并被处理、只是响应在回程丢了**（超时、切网、进程被杀）：
     *
     *   push(baseRev=1, 内容X) → 服务端 rev 变 2、存下 X → 响应丢失
     *   重试 push(baseRev=1, 内容X) → 服务端 rev=2 ≠ 1 → 判冲突
     *
     * 此时服务端存的就是客户端这份内容。用户打开冲突列表，看到两个一模一样的
     * 版本互相「冲突」，还得点一次「保留哪份」——选哪个结果都一样。
     *
     * 判据用扁平 map 而不是字符串：同一份数据在不同次序列化里键序可能不同，
     * 字符串比会漏掉真正相同的两份。
     */
    suspend fun adoptIfSameContent(local: ItemEntity, server: SyncRecord): Boolean = db.withTransaction {
        if (items.get(uid, local.id) != local || local.deleted != server.deleted) return@withTransaction false
        val a = PayloadDelta.flat(local.payload)
        val b = PayloadDelta.flat(server.payload.toString())
        if (a.isEmpty() && b.isEmpty()) return@withTransaction false
        if (a != b) return@withTransaction false
        items.upsert(
            local.copy(rev = server.rev, serverSeq = server.serverSeq, dirty = false)
        )
        return@withTransaction true
    }

    /**
     * 清掉「两边内容其实一样」的历史冲突。
     *
     * 修复之前，服务端只看 rev 判冲突，客户端也不复查内容 —— 一批假冲突已经
     * 记在用户库里了。用户升级后如果还得手动逐条点「保留哪份」，等于没修好。
     *
     * 同步开始时跑一次，幂等。
     */
    suspend fun purgeIdenticalConflicts(): Int {
        var n = 0
        conflicts.listOpen().forEach { c ->
            val a = PayloadDelta.flat(c.localPayload)
            val b = PayloadDelta.flat(c.serverPayload)
            if (c.localDeleted == c.serverDeleted && a.isNotEmpty() && a == b) {
                conflicts.markResolved(c.id)
                n++
            }
        }
        return n
    }

    /** 推送成功：回填服务端分配的 rev / serverSeq，并退出 dirty 队列 */
    suspend fun markPushed(sent: ItemEntity, rev: Int, serverSeq: Long) = db.withTransaction {
        val current = items.get(uid, sent.id) ?: return@withTransaction
        if (current.rev == sent.rev) {
            items.upsert(MergePolicy.acknowledge(sent, current, rev, serverSeq))
        }
    }

    /**
     * 把服务端的一条变更落到本地。返回 true 表示本地数据真的变了。
     *
     * 三种情况刻意不覆盖：
     *
     * 1. **本地有未推改动（dirty）** —— 覆盖会把作者刚写的东西吃掉。
     *    留着，等推送时由服务端判冲突，两份都能被看见。
     * 2. **服务端 rev 不比本地大** —— 说明这条已经在本地了（多半是自己
     *    刚推上去的回音），只推进 serverSeq 让游标能往前走。
     * 3. 本地没有 → 直接落，dirty = false。
     *
     * 注意情形 1 和 2 也要推进 serverSeq：游标不前进，下次 pull 又会拿到
     * 同一条，同步会卡在原地反复空转。
     */
    /**
     * 把一条远端记录落到本地。
     *
     * 「谁赢」的规则全部在 [MergePolicy.decide] 里 —— 这里只负责按决定写库。
     * 原来四个 if 散在这个函数里，每个都是某次「删了又冒出来」之后补的。
     */
    suspend fun applyRemote(rec: SyncRecord): Boolean = db.withTransaction {
        /*
         * 读 + 判 + 写必须在同一个事务里。
         *
         * 分开做的话有时间窗：读完 prev、判定「本地不 dirty，可以覆盖」，
         * 然后在这个判断和 upsert 之间，用户编辑触发的那次 saveArticle
         * 抢先写进来（dirty = true）—— 紧接着这次覆盖就把它抹掉，而且不报错。
         * 丢的是最多 800ms 的输入，用户只会觉得「刚打的字没了」。
         *
         * [write] 早就这么干了（墓碑检查在事务内二次确认），这里补上同一道保障。
         * Room 的写事务是串行的，事务内 get 到的 dirty 和随后的 upsert 之间
         * 插不进第三条写。
         */
        if (conflicts.hasOpen(rec.id)) return@withTransaction false
        val remotePayload = rec.payload.toString()
        val prev = items.get(uid, rec.id)

        when (MergePolicy.decide(prev, rec)) {
            MergeDecision.Insert -> {
                items.upsert(
                    ItemEntity(
                        ownerUid = uid,
                        id = rec.id,
                        kind = rec.kind,
                        rev = rec.rev,
                        serverSeq = rec.serverSeq,
                        deleted = rec.deleted,
                        payload = remotePayload,
                        clientUpdatedAt = rec.clientUpdatedAt,
                        updatedAt = rec.updatedAt,
                        dirty = false,
                    )
                )
                true
            }

            /*
             * 保留本地：内容一个字不动，只把游标位置推过去。
             *
             * serverSeq 必须推进，否则这条会被反复拉下来、每轮都走一次同样的
             * 判断。但只「推进」不「覆盖」—— 乱序到达时远端的 seq 可能比本地
             * 还小，退回去会让游标倒退。
             */
            is MergeDecision.KeepLocal -> {
                if (prev != null && rec.serverSeq > prev.serverSeq) {
                    items.upsert(prev.copy(serverSeq = rec.serverSeq))
                }
                false
            }

            MergeDecision.TakeRemote -> {
                val base = prev
                if (base == null) {
                    false
                } else {
                    items.upsert(
                        base.copy(
                            kind = rec.kind,
                            rev = rec.rev,
                            serverSeq = rec.serverSeq,
                            deleted = rec.deleted,
                            payload = remotePayload,
                            clientUpdatedAt = rec.clientUpdatedAt,
                            updatedAt = rec.updatedAt,
                            dirty = false,
                        )
                    )
                    true
                }
            }
        }
    }

    /**
     * 记一次冲突。
     *
     * 本地行会被置成 `dirty = false`：否则每次同步都会撞上同一个冲突，
     * 用户的冲突列表会无限膨胀。本地那份并没有丢 —— 它躺在
     * [ConflictEntity.localPayload] 里，等作者自己选。
     */
    suspend fun recordConflict(local: ItemEntity, server: SyncRecord) = db.withTransaction {
        if (items.get(uid, local.id) != local) return@withTransaction
        conflicts.insert(
            ConflictEntity(
                id = "${local.id}@${server.rev}",
                itemId = local.id,
                kind = local.kind,
                localPayload = local.payload,
                localDeleted = local.deleted,
                serverDeleted = server.deleted,
                serverPayload = server.payload.toString(),
                serverRev = server.rev,
                serverSeq = server.serverSeq,
                createdAt = nowMs(),
                resolved = false,
            )
        )
        items.upsert(local.copy(dirty = false))
    }

    suspend fun prepareTarget(target: String, confirmed: Boolean): Boolean = db.withTransaction {
        val state = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        if (state.target == target) return@withTransaction true
        if (state.target != null || state.lastPullAt > 0 || state.lastPushAt > 0) {
            if (!confirmed) return@withTransaction false
            check(conflicts.listOpen().isEmpty()) { "请先回到原同步服务处理冲突" }
            items.rebaseForNewTarget(uid)
        }
        // Legacy cursors could contain WebDAV timestamps even for HTTP accounts.
        syncState.upsert(SyncStateEntity(ownerUid = uid, target = target))
        true
    }

    suspend fun syncCursor(): Long = syncState.get(uid)?.since ?: 0L

    /** 拉完一批后推进游标。since 必须单调递增，回退会导致重复拉 */
    suspend fun savePulled(since: Long, at: Long) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(
            prev.copy(
                since = maxOf(prev.since, since),
                lastPullAt = at,
                lastError = "",
            )
        )
    }

    suspend fun savePushed(at: Long) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(prev.copy(lastPushAt = at, lastError = ""))
    }

    /** 同步失败只记一句话，不抛给 UI —— 离线是常态，不是错误状态 */
    suspend fun saveSyncError(message: String) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(prev.copy(lastError = message.take(300)))
    }

    suspend fun clearResolvedConflicts() = conflicts.clearResolved()
}
