package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.time.*
import kotlinx.serialization.encodeToString
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Check the displayed versions and resolve the conflict in one Room transaction. */
internal class ConflictStore(
    private val db: AppDb,
    private val reader: VaultReader,
    private val groups: GroupStore,
) {
    private val uid = reader.uid
    private val items = reader.items
    private val json = reader.json
    private val conflicts = db.conflicts()

    /** Compare BOTH sides of the displayed decision inside the same transaction as the write. */
    private suspend fun currentConflictRow(shown: ConflictEntity, localRev: Int?): ItemEntity? {
        val open = conflicts.openFor(shown.itemId) ?: return null
        val row = items.get(uid, shown.itemId) ?: return null
        if (localRev != null && row.rev != localRev) return null
        if (row.kind != open.kind || open.copy(localPayload = row.payload, localDeleted = row.deleted) != shown)
            return null
        return row
    }

    private fun ItemEntity.acceptServer(conflict: ConflictEntity) = copy(
        rev = conflict.serverRev, serverSeq = conflict.serverSeq, payload = conflict.serverPayload,
        deleted = conflict.serverDeleted, dirty = false, updatedAt = nowMs(),
        clientUpdatedAt = conflict.serverDeletedAt.takeIf {
            conflict.serverDeleted && it > 0 && kind in setOf(Kind.Project.wire, Kind.Timeline.wire, Kind.TimeTrack.wire)
        } ?: clientUpdatedAt,
    )

    // Do not write either archive until both live sides have been assembled. A push can
    // return the manifest before the pull containing its blocks has completed.
    private suspend fun archive(c: ConflictEntity): Boolean {
        val books = try {
            listOfNotNull(
                if (c.localDeleted) null else "local" to items.readBook(uid, c.itemId, c.localPayload),
                if (c.serverDeleted) null else "server" to items.readBook(uid, c.itemId, c.serverPayload),
            )
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
          catch (_: Exception) { return false }
        for ((side, book) in books) RevisionLog(items, uid, book.projectId).append(book, null, side)
        return true
    }

    /** A peer tombstones project and timeline independently, possibly on different pages.
     * Only pair unchanged local rows with deletion conflicts. Never consume an edit conflict. */
    private suspend fun resolveTimelineDeletion(project: ItemEntity, batch: Long, keep: Boolean): Boolean {
        val id = "timeline-${project.id}"
        val c = conflicts.openFor(id) ?: return true
        if (!c.serverDeleted || c.localDeleted || c.kind != Kind.Timeline.wire) return true
        if (batch <= 0 || c.serverDeletedAt != batch) return true
        val axis = currentConflictRow(c, null) ?: return false
        val next = if (keep) axis.copy(rev = c.serverRev, serverSeq = c.serverSeq, dirty = true)
            else axis.acceptServer(c).copy(clientUpdatedAt = project.clientUpdatedAt, payload = axis.payload)
        items.clearBase(uid, id)
        items.upsert(next)
        conflicts.markResolved(c.id)
        return true
    }

    /** 冲突处置：留本地版本（覆盖服务端）或留服务端版本（丢弃本地改动） */
    suspend fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean, localRev: Int?): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        val recovered = if (keepLocal) conflict.groupRecovery() else null
        if (recovered != null && !groups.preserve(recovered)) return@withTransaction false
        if (!keepLocal && conflict.serverDeleted && prev.kind == Kind.Timeline.wire) {
            val pid = prev.id.removePrefix("timeline-")
            // Do not let an individual decision discard the source while the author is
            // still choosing whether to keep its independent project.
            if (items.get("$uid/project-lines/$pid", "#index")?.deleted == false &&
                conflicts.openFor(pid)?.serverDeleted == true) return@withTransaction false
        }
        val next = if (keepLocal && recovered == null) {
            prev.copy(rev = conflict.serverRev, serverSeq = conflict.serverSeq, dirty = true, updatedAt = nowMs())
        } else if (conflict.serverDeleted && !prev.deleted &&
            (prev.kind == Kind.Project.wire || prev.kind == Kind.Timeline.wire ||
                prev.kind == Kind.TimeTrack.wire && conflict.serverPayload == "{}")) {
            prev.acceptServer(conflict).copy(payload = prev.payload)
        } else prev.acceptServer(conflict)
        if (next.kind == Kind.Project.wire && conflict.serverDeleted && !prev.deleted) {
            val scope = "$uid/project-lines/${next.id}"
            if (items.get(scope, "#index")?.deleted == false && !resolveTimelineDeletion(next, conflict.serverDeletedAt, keepLocal))
                return@withTransaction false
            if (next.deleted) items.setLocalDeleted(scope, true, next.clientUpdatedAt)
        }
        if (next.kind == Kind.TimeTrack.wire && !archive(conflict)) return@withTransaction false
        items.upsert(next)
        if (next.kind == Kind.TimeTrack.wire) items.refreshBlockQueue(uid)
        conflicts.markResolved(conflict.id)
        true
    }

    /**
     * 用一份**合并后**的 payload 结束冲突。
     *
     * 和 [resolveConflict] 的区别：那个是「二选一」，这里的结果两边都不等于 ——
     * 作者逐字段挑过。
     *
     * 两个字段不能省：
     * - `rev = serverRev`：合并基于服务端那份，下次推送的 baseRev 必须对上它，
     *   否则一推又被判冲突。
     * - `dirty = true`：合并结果是**没推过**的新内容，必须让同步送上去。
     */
    suspend fun resolveConflictWith(conflict: ConflictEntity, payload: String, localRev: Int?): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        if (conflict.kind == Kind.TimeTrack.wire && !conflict.localDeleted && !conflict.serverDeleted) {
            val merged = try {
                val pick = trialJson.decodeFromString<TrackSelection>(payload)
                val local = items.readBook(uid,prev.id,prev.payload)
                val server = items.readBook(uid,prev.id,conflict.serverPayload)
                val result = local.resolveRange(server,pick)
                val pid = result.projectId
                val axis = (db.readMainline(uid,pid) as? MainlineRead.Ready)?.axis ?: return@withTransaction false
                val live = HistoryFacts.read(axis,items.archiveCandidates(uid,pid,HistoryFacts.kinds),conflicts.openIds().toSet())
                result.copy(studio=result.studio.copy(nodes=emptyList())).checkPins(axis,result.studio.nodes)
                result.checkBodies(axis,live.people,result.studio.acts)
                for (link in result.studio.links) if (link in local.studio.links && link.isCurrent(local,axis) || link in server.studio.links && link.isCurrent(server,axis))
                    result.checkMeeting(axis,live.people,link)
                db.timePacket(uid,result)
                result
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
              catch (_: Exception) { return@withTransaction false }
            if (!archive(conflict)) return@withTransaction false
            val head = items.stageBook(uid,merged,true)
            val ts = nowMs()
            items.upsert(prev.copy(rev=conflict.serverRev,serverSeq=conflict.serverSeq,payload=trialJson.encodeToString(head),
                dirty=true,updatedAt=ts,clientUpdatedAt=ts))
            conflicts.markResolved(conflict.id)
            return@withTransaction true
        }
        if (!ConflictMerge.allowsFieldMerge(conflict.kind) || conflict.localDeleted || conflict.serverDeleted)
            return@withTransaction false
        items.upsert(
            prev.copy(
                rev = conflict.serverRev,
                serverSeq = conflict.serverSeq,
                payload = payload,
                dirty = true,
                updatedAt = nowMs(),
            )
        )
        conflicts.markResolved(conflict.id)
        true
    }

    /**
     * 「都留」：本地版本另存成一条新记录，原条目采用服务端版本。
     *
     * 通用条目更换 ID 并给标题加后缀。关系还要同步更换原话关联的归属，
     * 不修改阶段、事件或来源；若归属不明则不写副本，冲突保持待处理。
     *
     * 副本走 `dirty = true`、`rev = 0`，下次同步作为全新记录推上去，
     * 服务端会分配 rev=1，和原条目互不相干。
     *
     * 为什么必须「都留」而不是二选一：作者可能上午改了弱点、下午改了
     * 年龄，两台设备各自同步了其中一半。让他二选一，等于逼他放弃另一半。
     */
    suspend fun keepBothConflicts(conflict: ConflictEntity, localRev: Int?): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        if (!ConflictMerge.allowsCopy(conflict.kind) || conflict.localDeleted || conflict.serverDeleted)
            return@withTransaction false
        val obj = runCatching { json.parseToJsonElement(prev.payload) as? JsonObject }.getOrNull()
            ?: return@withTransaction false
        val copyId = newId()
        if (items.get(uid, copyId) != null || conflicts.hasOpen(copyId)) return@withTransaction false
        val map = obj.toMutableMap()
        map["id"] = JsonPrimitive(copyId)
        if (prev.kind == Kind.Relation.wire) {
            // Validate the whole relation first. Never claim links belonging to another
            // relation. Edit only self-references so unknown fields and sources survive.
            val relation = reader.decodeRelation(prev) ?: return@withTransaction false
            if (relation.id != prev.id || relation.dialogueLinks.any { it.relationId != prev.id })
                return@withTransaction false
            if ("dialogueLinks" in obj) {
                val links = obj["dialogueLinks"] as? JsonArray ?: return@withTransaction false
                map["dialogueLinks"] = JsonArray(links.map { link ->
                    if (link !is JsonObject || link["relationId"] != JsonPrimitive(prev.id))
                        return@withTransaction false
                    JsonObject(link + ("relationId" to JsonPrimitive(copyId)))
                })
            }
        }
        val nameKey = listOf("name", "title").firstOrNull { it in map }
        if (nameKey != null) {
            val base = (map[nameKey] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (base.isNotBlank()) map[nameKey] = JsonPrimitive("$base（副本）")
        }
        val ts = nowMs()
        items.upsert(ItemEntity(ownerUid = uid, id = copyId, kind = conflict.kind,
            rev = 0, serverSeq = 0, deleted = false, payload = JsonObject(map).toString(),
            clientUpdatedAt = ts, updatedAt = ts, dirty = true))
        items.upsert(prev.acceptServer(conflict))
        conflicts.markResolved(conflict.id)
        true
    }
}
