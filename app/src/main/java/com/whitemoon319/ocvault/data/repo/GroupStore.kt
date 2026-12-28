package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.time.MainAccess
import com.whitemoon319.ocvault.data.time.mainAccess
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val groupCodec = Json { encodeDefaults = true; ignoreUnknownKeys = true }
private fun ItemEntity.room() = takeIf { kind == Kind.GroupRoom.wire }?.let {
    runCatching { groupCodec.decodeFromString<GroupRoom>(payload) }.getOrNull()?.takeIf { r -> r.id == id && r.valid() }
}
internal fun ItemEntity.line() = takeIf { kind == Kind.GroupLine.wire }?.let {
    runCatching { groupCodec.decodeFromString<GroupLine>(payload) }.getOrNull()?.takeIf { l -> l.id == id }
}

internal fun ConflictEntity.groupRecovery(): GroupLine? {
    if (kind != Kind.GroupLine.wire || localDeleted || serverDeleted) return null
    return runCatching {
        val local = groupCodec.decodeFromString<GroupLine>(localPayload)
        if (local.id != itemId) null else local.recoveryCopy(groupCodec.decodeFromString(serverPayload))
    }.getOrNull()
}

internal fun deletedGroupChats(rows: List<ItemEntity>): Map<String, List<ItemEntity>> {
    val rooms = rows.filter { it.deleted && it.kind == Kind.GroupRoom.wire }.associateBy { it.id }
    val result = rooms.keys.associateWith { mutableListOf<ItemEntity>() }
    for (row in rows) {
        if (!row.deleted) continue
        val line = row.line() ?: continue
        val parent = rooms[line.roomId] ?: continue
        if (row.ownerUid == parent.ownerUid && row.clientUpdatedAt == parent.clientUpdatedAt)
            result.getValue(parent.id).add(row)
    }
    return result
}

internal class GroupStore(
    private val db: AppDb, private val uid: String,
    private val appendDraft: suspend (Article) -> Boolean,
    private val save: suspend (String, Kind, String) -> Boolean,
) {
    private val commits = Channel<Unit>(Channel.CONFLATED)
    val localChanges = commits.receiveAsFlow()
    private fun notifyCommit(saved: Boolean) {
        if (saved) commits.trySend(Unit)
    }
    private val items = db.items()
    private val sources = CharacterSource(db, uid)
    private val changes = db.invalidationTracker.createFlow("oc_item", "oc_conflict")
    private suspend fun write(room: GroupRoom): Boolean {
        val payload = groupCodec.encodeToString(room)
        return payload.toByteArray().size <= 1024 * 1024 && save(room.id, Kind.GroupRoom, payload)
    }
    private suspend fun write(line: GroupLine) = save(line.id, Kind.GroupLine, groupCodec.encodeToString(line))
    private suspend fun project(pid: String) = items.get(uid, pid)?.let {
        !it.deleted && it.kind == Kind.Project.wire && !db.conflicts().hasOpen(pid)
    } == true

    fun rooms(pid: String) = items.observeKind(uid, Kind.GroupRoom.wire).map { rows ->
        rows.mapNotNull { it.room() }.filter { it.projectId == pid }
            .sortedWith(compareByDescending<GroupRoom> { it.pinned }.thenByDescending { it.createdAt })
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    internal suspend fun read(pid: String, id: String): GroupThread? {
        val room = items.get(uid, id)?.takeUnless { it.deleted }?.room() ?: return null
        if (room.projectId != pid) return null
        val conflicts = db.conflicts().openIds().toSet()
        val rows = items.archiveCandidates(uid, id, listOf(Kind.GroupLine.wire))
        val lines = rows.mapNotNull { it.line() }.filter { it.roomId == id }
        val blocked = !project(pid) || id in conflicts || rows.any { it.id in conflicts || it.line() == null } ||
            lines.any { !it.belongs(room) } || (conflicts.isNotEmpty() &&
            items.conflictedTombstones(uid, Kind.GroupLine.wire).any { it.line()?.roomId == id })
        return GroupThread(room, lines.filter { it.belongs(room) }.sortedWith(groupOrder), blocked)
    }
    fun observe(pid: String, id: String) = changes.map { db.withTransaction { read(pid, id) } }
        .distinctUntilChanged().flowOn(Dispatchers.Default)

    private suspend fun current(chat: GroupThread) = !chat.blocked && read(chat.room.projectId, chat.room.id) == chat

    private suspend fun authorized(room: GroupRoom, member: GroupMember, creating: Boolean): Boolean {
        if (db.mainAccess(uid, room.projectId, room.ids) == MainAccess.ReadOnly) return false
        val read = sources.current(room.projectId, member.ocId) as? ArchiveRead.Ready ?: return false
        val cast = read.archive.casting(room.anchor) ?: return false
        if (cast.orderDigest != room.orderDigest || (creating || room.anchor.eventId != null) && room.moved(read.archive.timeline)) return false
        return cast.era == room.era && member.allowedBy(cast)
    }

    suspend fun checkSpeakers(chat: GroupThread, order: List<String>): Set<String>? = db.withTransaction {
        if (!current(chat) || !chat.ready) return@withTransaction null
        order.filterNot { id -> id in chat.speakers && chat.room.member(id)?.let {
            authorized(chat.room, it, false)
        } == true }.toSet()
    }

    suspend fun create(room: GroupRoom): Boolean = db.withTransaction {
        if (!room.valid() || !project(room.projectId) || items.get(uid, room.id) != null ||
            room.members.any { !authorized(room, it, true) }) return@withTransaction false
        write(room)
    }.also(::notifyCommit)

    suspend fun update(chat: GroupThread, next: GroupRoom): Boolean = db.withTransaction {
        val old = chat.room
        val allowed = old.copy(title = next.title, pinned = next.pinned, summary = next.summary, readers = next.readers,
            reviewed = next.reviewed, members = old.members.map { it.copy(memory = next.member(it.ocId)?.memory.orEmpty()) })
        if (!current(chat) || !next.valid() || next != allowed ||
            (next.reviewed != old.reviewed && next.reviewed != chat.disputed) ||
            ((old.summary != next.summary || old.readers != next.readers) && !chat.present.containsAll(next.readers)))
            return@withTransaction false
        write(next)
    }.also(::notifyCommit)

    suspend fun append(chat: GroupThread, action: GroupAction, speaker: String?, text: String = "", reply: String? = null): GroupLine? =
        db.withTransaction {
            if (!current(chat) || !(chat.ready || (action == GroupAction.Enter && chat.canChangeCast))) return@withTransaction null
            if (action == GroupAction.Author && chat.room.anchor.eventId != null) {
                // Recheck inside this transaction, even if the editor still has the previous axis.
                val room = chat.room
                val row = items.get(uid, "timeline-${room.projectId}") ?: return@withTransaction null
                if (row.deleted || row.kind != Kind.Timeline.wire || db.conflicts().hasOpen(row.id)) return@withTransaction null
                val timeline = runCatching { groupCodec.decodeFromString<Timeline>(row.payload) }.getOrNull()
                    ?: return@withTransaction null
                if (!room.canContinue(timeline)) return@withTransaction null
            }
            if (action == GroupAction.Speech) {
                val member = chat.room.member(speaker) ?: return@withTransaction null
                if (!authorized(chat.room, member, false)) return@withTransaction null
            }
            val line = chat.newLine(action, speaker, text, reply)
            if (items.get(uid, line.id) == null && write(line)) line else null
        }.also { notifyCommit(it != null && action != GroupAction.Speech) }

    // Finishing one request never overwrites an independently appended line from another device.
    suspend fun finish(line: GroupLine, text: String, state: TurnState): Boolean = db.withTransaction {
        if (state == TurnState.Pending || line.state != TurnState.Pending || !project(line.projectId) ||
            db.conflicts().hasOpen(line.id) || db.conflicts().hasOpen(line.roomId)) return@withTransaction false
        val live = items.get(uid, line.id)?.takeUnless { it.deleted }?.line() ?: return@withTransaction false
        val room = items.get(uid, line.roomId)?.takeUnless { it.deleted }?.room() ?: return@withTransaction false
        val done = line.copy(state = state, text = text)
        if (!done.belongs(room)) return@withTransaction false
        if (live == line) return@withTransaction write(done)
        if (live.complete) return@withTransaction false
        val copy = done.recoveryCopy(live) ?: return@withTransaction false
        preserve(copy)
    }.also(::notifyCommit)

    internal suspend fun preserve(copy: GroupLine): Boolean = db.withTransaction {
        val room = items.get(uid, copy.roomId)?.takeUnless { it.deleted }?.room() ?: return@withTransaction false
        if (!copy.belongs(room) || copy.recoveredFrom == null) return@withTransaction false
        val existing = items.get(uid, copy.id)
        if (existing == null) write(copy) else !existing.deleted && existing.line() == copy
    }.also(::notifyCommit)

    suspend fun convert(chat: GroupThread, ids: Set<String>, title: String, workId: String?): Boolean = db.withTransaction {
        if (!current(chat)) return@withTransaction false
        val draft = chat.draft(ids, title, workId) ?: return@withTransaction false
        appendDraft(draft)
    }.also(::notifyCommit)

    suspend fun favorite(chat: GroupThread, line: GroupLine): Boolean = db.withTransaction {
        current(chat) && line in chat.lines && line.complete && write(line.copy(favorite = !line.favorite))
    }.also(::notifyCommit)

    suspend fun remove(chat: GroupThread): Boolean = db.withTransaction {
        if (!current(chat) || chat.pending.isNotEmpty()) return@withTransaction false
        val now = nowMs()
        chat.lines.forEach { items.tombstone(uid, it.id, now) }
        items.tombstone(uid, chat.room.id, now)
        true
    }.also(::notifyCommit)

    suspend fun restore(expected: TrashItem): Boolean = db.withTransaction {
        val row = items.get(uid, expected.id) ?: return@withTransaction false
        val room = row.room() ?: return@withTransaction false
        if (!row.deleted || row.updatedAt != expected.at || !project(room.projectId)) return@withTransaction false
        val batch = items.deletedInBatch(uid, Kind.GroupLine.wire, row.clientUpdatedAt)
        val deleted = deletedGroupChats(batch + row)[room.id] ?: return@withTransaction false
        if (deleted.map { it.id }.toSet() != expected.turnIds || deleted.any { it.line()?.belongs(room) != true })
            return@withTransaction false
        val rows = deleted + row
        if (rows.any { db.conflicts().hasOpen(it.id) }) return@withTransaction false
        val now = nowMs()
        rows.forEach { items.upsert(it.copy(deleted = false, dirty = true, updatedAt = now, clientUpdatedAt = now)) }
        true
    }.also(::notifyCommit)

    suspend fun deleteProject(pid: String) {
        val now = nowMs()
        for (row in items.archiveCandidates(uid, pid, listOf(Kind.GroupRoom.wire, Kind.GroupLine.wire))) {
            if (row.room()?.projectId == pid || row.line()?.projectId == pid) items.tombstone(uid, row.id, now)
        }
    }
}
