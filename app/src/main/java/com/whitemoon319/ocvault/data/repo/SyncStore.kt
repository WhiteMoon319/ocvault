package com.whitemoon319.ocvault.data.repo
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.sync.MergeDecision
import com.whitemoon319.ocvault.data.sync.MergePolicy
import com.whitemoon319.ocvault.data.db.SyncBaseEntity
import com.whitemoon319.ocvault.data.net.DeleteContext
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.sync.mergedItem
import com.whitemoon319.ocvault.data.sync.sameInitialView
import com.whitemoon319.ocvault.data.sync.toSyncOp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.time.*
import kotlinx.serialization.encodeToString

internal class SyncStore(private val db: AppDb, private val uid: String) {
    private val items = db.items()
    private val conflicts = db.conflicts()
    private val syncState = db.syncState()

    suspend fun rememberBeforeEdit(item: ItemEntity) {
        if (!item.dirty && !item.deleted && item.rev > 0 && !conflicts.hasOpen(item.id)) {
            items.saveBase(SyncBaseEntity(uid, item.id, item.rev, item.payload))
        }
    }

    suspend fun baseFor(item: ItemEntity): String? =
        if (item.deleted || item.rev == 0) null else items.basePayload(uid, item.id, item.rev)

    private fun identical(a: String, b: String): Boolean = runCatching {
        Json.parseToJsonElement(a) == Json.parseToJsonElement(b)
    }.getOrDefault(false)

    suspend fun adoptIfSameContent(local: ItemEntity, server: SyncRecord): Boolean = db.withTransaction {
        if (items.get(uid, local.id) != local || local.id != server.id || local.deleted != server.deleted ||
            local.kind != server.kind) return@withTransaction false
        // Retried deletion after a lost acknowledgement. A remote tombstone may be empty or
        // retain an older manifest. Preserve the local trash payload and its deletion batch.
        if (local.deleted && local.kind == Kind.TimeTrack.wire && server.rev >= local.rev) {
            TimeTrack.validate(server.id, server.payload.toString(), true)
            items.clearBase(uid, local.id)
            items.upsert(local.copy(rev = server.rev, serverSeq = server.serverSeq, dirty = false))
            return@withTransaction true
        }
        if (!identical(local.payload, server.payload.toString())) {
            if (local.kind != Kind.RelationView.wire || local.rev != 0 || !local.toSyncOp(null).sameInitialView(server))
                return@withTransaction false
        }
        items.clearBase(uid, local.id)
        if (local.deleted) items.clearCascade(local)
        items.upsert(local.copy(rev = server.rev, serverSeq = server.serverSeq, dirty = false,
            payload = server.payload.toString(), clientUpdatedAt = server.clientUpdatedAt, updatedAt = server.updatedAt))
        true
    }

    suspend fun lineCommit(item: ItemEntity, base: String) = db.withTransaction {
        if (item.deleted || item.dirty.not() || items.get(uid,item.id) != item) return@withTransaction null
        val prior = items.readBook(uid,item.id,base)
        val current = items.readBook(uid,item.id,item.payload)
        current.lineCommit(prior,trialJson.decodeFromString<TimeTrack>(item.payload))
    }

    suspend fun reconcileTracks(local: ItemEntity, remote: SyncRecord): Boolean = db.withTransaction {
        if (local.kind != Kind.TimeTrack.wire || local.deleted || remote.deleted || remote.kind != local.kind ||
            local.id != remote.id || items.get(uid, local.id) != local || !local.dirty || conflicts.hasOpen(local.id) ||
            remote.rev <= local.rev) return@withTransaction false
        val base = baseFor(local) ?: return@withTransaction false
        val wire = remote.payload.toString()
        val result = runCatching {
            val server = items.readBook(uid, local.id, wire)
            val both = items.readBook(uid,local.id, local.payload).combineTracks(items.readBook(uid,local.id,base),server)
            if (both == server) wire else Json.encodeToString(items.stageBook(uid,both,true))
        }.getOrNull() ?: return@withTransaction false
        if (result != wire) items.saveBase(SyncBaseEntity(uid, local.id, remote.rev, wire))
        else items.clearBase(uid, local.id)
        items.upsert(local.copy(rev = remote.rev, serverSeq = remote.serverSeq, payload = result, dirty = result != wire))
        true
    }

    suspend fun purgeIdenticalConflicts(): Int {
        var n = 0
        conflicts.listOpen().forEach { c ->
            if (c.localDeleted == c.serverDeleted && identical(c.localPayload, c.serverPayload)) {
                db.withTransaction {
                    if (conflicts.openFor(c.itemId) != c) return@withTransaction
                    val row = items.get(uid, c.itemId) ?: return@withTransaction
                    // The two old snapshots can be identical even after another local edit.
                    if (row.kind != c.kind || row.deleted != c.localDeleted || row.payload != c.localPayload)
                        return@withTransaction
                    items.upsert(row.copy(rev = c.serverRev, serverSeq = c.serverSeq))
                    conflicts.markResolved(c.id)
                    n++
                }
            }
        }
        return n
    }

    /** 推送成功：回填服务端分配的 rev / serverSeq，并退出 dirty 队列 */
    suspend fun markPushed(sent: ItemEntity, result: SyncOpResult, wire: String): Boolean =
        db.withTransaction {
            val current = items.get(uid, sent.id) ?: return@withTransaction false
            if (current.rev != sent.rev) return@withTransaction false
            val accepted = if (result.merged) {
                mergedItem(sent, current, result) ?: run {
                    recordConflict(current, requireNotNull(result.server))
                    return@withTransaction false
                }
            } else {
                val ack = MergePolicy.acknowledge(sent, current, result.rev, result.serverSeq)
                if (ack.dirty || sent.deleted && sent.kind == Kind.TimeTrack.wire) ack else ack.copy(payload = wire)
            }
            if (accepted.dirty && !sent.deleted && !accepted.deleted) {
                val base = if (result.merged) requireNotNull(result.server).payload.toString() else wire
                items.saveBase(SyncBaseEntity(uid, sent.id, accepted.rev, base))
            } else items.clearBase(uid, sent.id)
            if (!accepted.dirty && sent.deleted) items.clearCascade(sent)
            items.upsert(accepted)
            true
        }

    private suspend fun detachOrphanTracks() {
        val pending = items.pendingTrackIds(uid)
        if (pending.isEmpty()) return
        val live = items.transferableTracks(uid, pendingOnly = true).heads
        for (key in pending) if (key !in live) {
            val head = items.get(uid, key) ?: continue
            items.upsert(head.copy(dirty = false))
        }
    }

    // Also repair unsent Alpha.3 heads written before retired IDs required format 2.
    internal suspend fun prepareTrackUploads(): Set<String> {
        val live = items.transferableTracks(uid, pendingOnly = true).heads
        val detached = items.pendingTrackIds(uid).toSet() - live
        for (id in live) {
            val row = items.get(uid, id) ?: continue
            if (conflicts.hasOpen(id)) continue
            val head = trialJson.decodeFromString<TimeTrack>(row.payload)
            if (head.format != 1) continue
            val book = head.unpack(id)
            if (book.requiresParts()) {
                val migrated = items.stageBook(uid, book, true)
                items.upsert(row.copy(payload = trialJson.encodeToString(migrated)))
            }
        }
        items.refreshBlockQueue(uid)
        return detached
    }

    suspend fun partsReady(head: ItemEntity) = db.withTransaction {
        if (items.get(uid, head.id) != head) return@withTransaction false
        val record = trialJson.decodeFromString<TimeTrack>(head.payload)
        if (record.format == 1) return@withTransaction true
        record.parts(head.id).all { key ->
            items.get(uid,key)?.let { it.kind == Kind.TimeBlock.wire && !it.deleted && !it.dirty && it.rev > 0 } == true
        }
    }

    /** A child may be in a later queue page, or left over from a previous process. A conflicted
     * parent is clean too, so dirty=false by itself is never an acknowledgement. */
    internal suspend fun checkedDelete(row: ItemEntity, op: SyncOp): SyncOp? = db.withTransaction {
        if (!row.deleted || !row.dirty || items.get(uid, row.id) != row || conflicts.hasOpen(row.id)) return@withTransaction null
        val undo = items.pendingCascade(row)
        val pid = row.childProject() ?: return@withTransaction if (undo == null) op else null
        val parent = items.get(uid, pid) ?: return@withTransaction null
        if (parent.kind != Kind.Project.wire || conflicts.hasOpen(pid)) return@withTransaction null
        if (undo != null && (undo.projectId != pid || !parent.deleted || parent.clientUpdatedAt != undo.batch))
            return@withTransaction null
        if (parent.deleted) {
            if (parent.dirty || parent.rev <= 0) return@withTransaction null
            val keys = listOf("timeline-$pid", TimeTrack.key(pid))
            if (items.unsettledHistory(uid, keys, parent.clientUpdatedAt)) return@withTransaction null
            op.copy(deleteContext = DeleteContext(pid, parent.rev, "project", parent.clientUpdatedAt))
        } else op.copy(deleteContext = DeleteContext(pid, parent.rev, "item"))
    }

    /** Never let an operation/byte boundary separate a pending history deletion from its parent. */
    internal suspend fun deletionGroup(row: ItemEntity): List<ItemEntity> = db.withTransaction {
        val pid = row.historyOwner() ?: return@withTransaction emptyList()
        val keys = listOf(pid, "timeline-$pid", TimeTrack.key(pid))
        val rows = items.getByIds(uid, keys).associateBy { it.id }
        val parent = rows[pid] ?: return@withTransaction emptyList()
        if (rows[row.id] != row || !parent.deleted || parent.kind != Kind.Project.wire ||
            rows.values.any { !it.deleted || it.clientUpdatedAt != parent.clientUpdatedAt || conflicts.hasOpen(it.id) })
            return@withTransaction emptyList()
        keys.mapNotNull { rows[it]?.takeIf { member -> member.dirty } }
    }

    /** Older servers could delete both history rows after rejecting a rename. Recover only verified
     * matching pairs, locally, as open conflicts. No upload until the author makes a decision. */
    internal suspend fun reviewPartialDeletions() = db.withTransaction {
        for (pid in items.idsByKind(uid, Kind.Project.wire)) {
            val axis = items.get(uid, "timeline-$pid")?.takeIf { it.deleted && it.kind == Kind.Timeline.wire } ?: continue
            val head = items.get(uid, TimeTrack.key(pid))?.takeIf { it.deleted && it.kind == Kind.TimeTrack.wire } ?: continue
            val pair = listOf(axis, head)
            if (axis.clientUpdatedAt <= 0 || axis.clientUpdatedAt != head.clientUpdatedAt || conflicts.hasOpen(pid) ||
                pair.any { it.dirty || it.rev == 0 || it.payload == "{}" || conflicts.hasOpen(it.id) }) continue
            try {
                if (trialJson.decodeFromString<com.whitemoon319.ocvault.data.model.Timeline>(axis.payload).projectId != pid) continue
                if (items.readBook(uid, head.id, head.payload).projectId != pid) continue
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
              catch (_: Exception) { continue }
            for (old in pair) {
                val live = old.copy(deleted = false)
                items.upsert(live)
                recordConflict(live, SyncRecord(old.id, old.kind, old.rev, old.serverSeq, true,
                    Json.parseToJsonElement(old.payload).jsonObject, old.clientUpdatedAt, old.updatedAt))
            }
        }
    }

    data class PulledPage(val applied: Int, val conflicts: Int)

    /** A bad record rolls back this page together with its cursor. ETags are confirmed afterwards. */
    suspend fun applyPage(records: List<SyncRecord>, cursor: Long?): PulledPage = db.withTransaction {
        var applied = 0
        var created = 0
        for (record in records) if (applyRemote(record) { created++ }) applied++
        if (cursor != null) savePulled(cursor, nowMs())
        PulledPage(applied, created)
    }

    /** 与本地写入共用事务边界，未处理冲突保持原样。 */
    suspend fun applyRemote(rec: SyncRecord, onConflict: () -> Unit = {}): Boolean = db.withTransaction {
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
        if (rec.kind == Kind.TimeTrack.wire) items.checkBook(uid,rec.id,rec.payload.toString(),rec.deleted)
        if (rec.kind == Kind.TimeBlock.wire) {
            require(!rec.deleted)
            TrackPart.read(rec.id,rec.payload.toString())
        }
        val priorKind = items.get(uid, rec.id)?.kind
        if (priorKind in setOf(Kind.TimeTrack.wire,Kind.TimeBlock.wire) || rec.kind == Kind.TimeTrack.wire || rec.kind == Kind.TimeBlock.wire) require(priorKind == null || priorKind == rec.kind)
        // 在确认游标或 ETag 前保存新的远端版本，保留用户尚未处理的本地内容。
        conflicts.openFor(rec.id)?.let { open ->
            val updated = open.withRemote(rec)
            if (updated != open) conflicts.insert(updated)
            return@withTransaction false
        }
        val remotePayload = rec.payload.toString()
        val prev = items.get(uid, rec.id)

        // A project restored locally starts clean at revision zero. The first pull must not
        // replace it (even by a deletion) simply because it has never entered the upload queue.
        if (prev != null && !prev.dirty && prev.rev == 0 && rec.rev > 0) {
            require(prev.kind == rec.kind)
            // A detached ZIP and a change of target both start clean at revision zero.
            // A matching deletion acknowledges intent without replacing the local trash payload.
            if (prev.deleted && rec.deleted) {
                items.upsert(prev.copy(rev = rec.rev, serverSeq = rec.serverSeq))
                return@withTransaction true
            }
            if (adoptIfSameContent(prev, rec)) return@withTransaction true
            recordConflict(prev, rec)
            onConflict()
            return@withTransaction false
        }
        // A child tombstone can precede its project on another page, or arrive alone after a
        // rejected deletion on a legacy target. Keep the readable copy until ownership is settled.
        if (prev != null && !prev.deleted && rec.deleted && prev.kind == rec.kind && rec.rev > prev.rev) {
            val owner = prev.historyOwner()
            val protect = when {
                owner == null -> false
                rec.kind == Kind.Project.wire -> items.get("$uid/project-lines/$owner", "#index")?.deleted == false ||
                    listOf("timeline-$owner", TimeTrack.key(owner)).any { key ->
                        conflicts.openFor(key)?.let { it.serverDeleted && it.serverDeletedAt == rec.clientUpdatedAt } == true
                    }
                else -> items.get(uid, owner)?.deleted == false
            }
            if (protect) {
                recordConflict(prev, rec)
                onConflict()
                return@withTransaction false
            }
        }
        // A server can compose a newer full snapshot from concurrent per-line commits. Wait for
        // the last block before acknowledging it, even after a lost push response or process death.
        if (prev?.dirty == true && rec.kind == Kind.TimeTrack.wire && !rec.deleted && rec.rev > prev.rev &&
            reconcileTracks(prev,rec)) return@withTransaction true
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
                    if (base.kind == Kind.Project.wire && base.deleted && !rec.deleted) {
                        db.cancelCascade(base, restoreChildren = true)
                    }
                    items.upsert(
                        base.copy(
                            kind = rec.kind,
                            rev = rec.rev,
                            serverSeq = rec.serverSeq,
                            deleted = rec.deleted,
                            // WebDAV publishes an empty tombstone. Keep the verified local
                            // manifest for a later restore of this same project deletion batch.
                            payload = if (rec.deleted && rec.kind == Kind.TimeTrack.wire && rec.payload.isEmpty())
                                base.payload else remotePayload,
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
        if (local.kind == Kind.TimeTrack.wire) {
            require(local.id == server.id && server.kind == local.kind)
            TimeTrack.validate(server.id, server.payload.toString(), server.deleted)
        }
        if (items.get(uid, local.id) != local) return@withTransaction
        items.clearBase(uid, local.id)
        conflicts.insert(
            ConflictEntity(
                id = "${local.id}@${server.rev}",
                itemId = local.id,
                kind = local.kind,
                localPayload = local.payload,
                localDeleted = local.deleted,
                serverDeleted = server.deleted,
                serverDeletedAt = if (server.deleted) server.clientUpdatedAt else 0L,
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
            items.clearBases(uid)
            items.rebaseForNewTarget(uid)
            detachOrphanTracks()
            items.refreshBlockQueue(uid)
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

internal fun ConflictEntity.withRemote(record: SyncRecord): ConflictEntity {
    require(record.id == itemId && record.kind == kind) { "冲突记录类型不匹配" }
    if (record.rev <= serverRev) return this
    return copy(serverRev = record.rev, serverSeq = record.serverSeq,
        serverPayload = record.payload.toString(), serverDeleted = record.deleted,
        serverDeletedAt = if (record.deleted) record.clientUpdatedAt else 0L)
}

internal fun ItemEntity.historyOwner(): String? = when (kind) {
    Kind.Project.wire -> id
    Kind.Timeline.wire -> id.takeIf { it.startsWith("timeline-") }?.removePrefix("timeline-")
    Kind.TimeTrack.wire -> runCatching { trialJson.decodeFromString<TimeTrack>(payload).projectId }
        .getOrNull()?.takeIf { TimeTrack.key(it) == id }
    else -> null
}
