package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.time.MainAccess
import com.whitemoon319.ocvault.data.time.mainAccess
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.TurnRevision
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class Transcript(
    val session: RoleplaySession,
    val turns: List<RoleplayTurn>,
    val blocked: Boolean,
    val archived: Boolean = false,
    val outsideHistory: Boolean = false,
) {
    val readOnly get() = blocked || archived || outsideHistory
    fun canRemove(expected: Transcript) = !blocked && this == expected
}

private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun ItemEntity.session() = takeIf { !deleted && kind == Kind.RoleplaySession.wire }?.let {
    runCatching { codec.decodeFromString<RoleplaySession>(payload) }.getOrNull()
        ?.takeIf { it.id == id && it.supported() }
}

internal fun ItemEntity.turn() = takeIf { !deleted && kind == Kind.RoleplayTurn.wire }?.let {
    runCatching { codec.decodeFromString<RoleplayTurn>(payload) }.getOrNull()
        ?.takeIf { it.id == id && it.sequence > 0 }
}

internal fun transcript(session: RoleplaySession, rows: List<ItemEntity>, conflicts: Set<String>): Transcript {
    val turns = rows.mapNotNull { it.turn() }.filter {
        it.projectId == session.projectId && it.sessionId == session.id
    }.sortedWith(turnOrder)
    val blocked = session.id in conflicts || session.projectId in conflicts || session.ocId in conflicts ||
        turns.any { it.id in conflicts } || rows.any { row ->
            row.deleted && row.id in conflicts && row.copy(deleted = false).turn()?.let {
                it.projectId == session.projectId && it.sessionId == session.id
            } == true
        }
    return Transcript(session, turns, blocked)
}

/** Only group turns tombstoned in the same operation. Server update times vary per row. */
internal fun deletedChats(rows: List<ItemEntity>): Map<String, List<ItemEntity>> {
    val sessions = rows.filter { it.deleted && it.kind == Kind.RoleplaySession.wire }
        .mapNotNull { row -> row.copy(deleted = false).session()?.let { it.id to (it to row) } }.toMap()
    val groups = sessions.keys.associateWith { mutableListOf<ItemEntity>() }
    for (row in rows) {
        if (!row.deleted || row.kind != Kind.RoleplayTurn.wire) continue
        val turn = row.copy(deleted = false).turn() ?: continue
        val (session, parent) = sessions[turn.sessionId] ?: continue
        if (turn.projectId == session.projectId && row.ownerUid == parent.ownerUid &&
            row.clientUpdatedAt == parent.clientUpdatedAt && row.clientUpdatedAt > 0)
            groups.getValue(session.id).add(row)
    }
    return groups
}

internal fun restoreChatRows(
    parent: ItemEntity, candidates: List<ItemEntity>, expected: Set<String>, conflicts: Set<String>, now: Long,
): List<ItemEntity>? {
    val children = deletedChats(candidates + parent)[parent.id] ?: return null
    if (children.map { it.id }.toSet() != expected || parent.id in conflicts || expected.any { it in conflicts })
        return null
    return (children + parent).map { it.copy(deleted = false, dirty = true, clientUpdatedAt = now, updatedAt = now) }
}

internal data class TurnActivity(val sessionId: String, val at: Long, val matches: Boolean)

internal fun sessionHistory(
    sessions: List<RoleplaySession>, activity: Collection<TurnActivity>, query: String,
): List<RoleplaySession> {
    val latest = mutableMapOf<String, Long>()
    val matches = hashSetOf<String>()
    for (turn in activity) {
        latest[turn.sessionId] = maxOf(latest[turn.sessionId] ?: Long.MIN_VALUE, turn.at)
        if (turn.matches) matches += turn.sessionId
    }
    return sessions.filter { s ->
        query.isBlank() || s.id in matches || listOfNotNull(s.title, s.persona.name, s.persona.scene,
            s.identity.contact?.name, s.identity.description).any { it.contains(query, ignoreCase = true) }
    }.sortedWith(compareByDescending<RoleplaySession> { it.pinned }
        .thenByDescending { latest[it.id] ?: it.createdAt }.thenBy { it.id })
}

/** Room owns the snapshot and whole turns. Streaming deltas stay in memory. */
internal class RoleplayStore(
    private val db: AppDb, private val uid: String,
    private val save: suspend (String, Kind, String) -> Boolean,
) {
    private val items = db.items()
    private val commits = Channel<Unit>(Channel.CONFLATED)
    val localChanges = commits.receiveAsFlow()
    private fun notifyCommit(saved: Boolean) {
        if (saved) commits.trySend(Unit)
    }
    private val changes get() = db.invalidationTracker.createFlow("oc_item", "oc_conflict")

    fun sessions(project: String, oc: String? = null, query: String = "") = flow {
        // Cache only activity and search hits. Read message bodies in bounded batches.
        val index = mutableMapOf<TurnRevision, TurnActivity>()
        val needle = query.trim()
        changes.collect {
            val sessions = items.archiveCandidates(uid, project, listOf(Kind.RoleplaySession.wire))
                .mapNotNull { it.session() }.filter { it.projectId == project && (oc == null || it.ocId == oc) }
            if (sessions.isEmpty()) {
                index.clear()
                emit(emptyList<RoleplaySession>())
                return@collect
            }
            val revisions = items.turnRevisions(uid, project, Kind.RoleplayTurn.wire)
            index.keys.retainAll(revisions.toHashSet())
            for (batch in revisions.filterNot(index::containsKey).chunked(48)) {
                for (row in items.getByIds(uid, batch.map { it.id })) {
                    val turn = row.turn()?.takeIf { it.projectId == project } ?: continue
                    val hit = needle.isNotEmpty() &&
                        (turn.input.contains(needle, true) || turn.reply.contains(needle, true))
                    index[TurnRevision(row.id, row.rev, row.updatedAt, row.clientUpdatedAt)] =
                        TurnActivity(turn.sessionId, turn.createdAt, hit)
                }
            }
            emit(sessionHistory(sessions, index.values, needle))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private suspend fun validProject(session: RoleplaySession): Boolean {
        val project = items.get(uid, session.projectId) ?: return false
        return !project.deleted && project.kind == Kind.Project.wire
    }

    private suspend fun validCharacter(session: RoleplaySession): Boolean {
        val row = items.get(uid, session.ocId) ?: return false
        if (row.deleted || row.kind != Kind.Oc.wire) return false
        val oc = runCatching { codec.decodeFromString<Oc>(row.payload) }.getOrNull()
        return oc?.id == session.ocId && oc.projectId == session.projectId
    }

    private suspend fun access(session: RoleplaySession) = db.mainAccess(uid, session.projectId,
        listOfNotNull(session.ocId, session.identity.contact?.id))

    private suspend fun allowed(session: RoleplaySession): Boolean = when (access(session)) {
        MainAccess.ReadOnly -> false
        MainAccess.Original -> true
        MainAccess.Tracked -> {
            // Includes both always-visible details and deferred tool lookups, even on whole-day openings.
            val current = CharacterSource(db, uid).current(session.projectId, session.ocId)
            (current as? ArchiveRead.Ready)?.archive?.casting(session.anchor, session.rootId)?.accepts(session) == true
        }
    }

    internal suspend fun read(id: String): Transcript? {
        val session = items.get(uid, id)?.session() ?: return null
        if (!validProject(session)) return null
        val rows = items.archiveCandidates(uid, session.id, listOf(Kind.RoleplayTurn.wire))
        val conflicts = db.conflicts().openIds().toSet()
        val removed = if (conflicts.isEmpty()) emptyList()
            else items.conflictedTombstones(uid, Kind.RoleplayTurn.wire)
        return transcript(session, rows + removed, conflicts).copy(archived = !validCharacter(session),
            outsideHistory = !allowed(session))
    }

    fun observe(id: String) = changes.map { db.withTransaction { read(id) } }
        .distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun create(session: RoleplaySession, expected: Casting): Boolean = db.withTransaction {
        // A sync may have committed after the last UI emission. Validate inside the insert transaction.
        val read = CharacterSource(db, uid).current(session.projectId, session.ocId)
        if (access(session) == MainAccess.ReadOnly || !session.supported() || !expected.accepts(session) ||
            items.get(uid, session.id) != null || read !is ArchiveRead.Ready ||
            read.archive.casting(session.anchor, session.rootId) != expected ||
            RoleplayPrompt.system(session).length > RoleplayPrompt.MAX_SYSTEM) return@withTransaction false
        save(session.id, Kind.RoleplaySession, codec.encodeToString(session))
    }.also(::notifyCommit)

    suspend fun organize(expected: RoleplaySession, title: String, pinned: Boolean): Boolean = db.withTransaction {
        val chat = read(expected.id) ?: return@withTransaction false
        if (chat.session != expected || chat.readOnly) return@withTransaction false
        val next = expected.organized(title, pinned)
        if (next == expected) return@withTransaction true
        save(next.id, Kind.RoleplaySession, codec.encodeToString(next))
    }.also(::notifyCommit)

    suspend fun updateMemory(expected: RoleplaySession, memory: SessionMemory): Boolean =
        updateMemory(expected, memory, null)

    suspend fun updateMemory(
        expected: RoleplaySession, memory: SessionMemory, expectedTurns: List<RoleplayTurn>?,
    ): Boolean = db.withTransaction {
        val chat = read(expected.id) ?: return@withTransaction false
        if (expectedTurns != null && chat.turns != expectedTurns) return@withTransaction false
        val next = memory.normalized()
        if (chat.session != expected || chat.readOnly || !next.fits()) return@withTransaction false
        if (next == expected.memory) return@withTransaction true
        save(expected.id, Kind.RoleplaySession, codec.encodeToString(expected.copy(memory = next)))
    }.also(::notifyCommit)

    /** Require exactly the history that was on screen at send time. */
    suspend fun begin(expected: Transcript, input: String): RoleplayTurn? = db.withTransaction {
        if (expected.readOnly || input.isBlank() || input.length > RoleplayPrompt.MAX_INPUT ||
            read(expected.session.id) != expected) return@withTransaction null
        val frozen = expected.session
        if (frozen.rootId != null || frozen.anchor.eventId != null) {
            val read = CharacterSource(db, uid).current(frozen.projectId, frozen.ocId)
            if (read !is ArchiveRead.Ready ||
                read.archive.casting(frozen.anchor, frozen.rootId)?.accepts(frozen) != true) return@withTransaction null
        }
        val sequence = (expected.turns.lastOrNull()?.sequence ?: 0L) + 1
        if (sequence <= 0L) return@withTransaction null
        val turn = RoleplayTurn(newId(), expected.session.projectId, expected.session.id, sequence, nowMs(), input)
        if (save(turn.id, Kind.RoleplayTurn, codec.encodeToString(turn))) turn else null
    }

    suspend fun finish(session: RoleplaySession, pending: RoleplayTurn, reply: String, state: TurnState) =
        db.withTransaction {
            if (pending.sessionId != session.id || pending.projectId != session.projectId ||
                pending.state != TurnState.Pending || state == TurnState.Pending ||
                !validProject(session) || !validCharacter(session) ||
                db.conflicts().hasOpen(session.ocId) || db.conflicts().hasOpen(session.projectId) ||
                items.get(uid, session.id)?.session()?.sameCastingAs(session) != true ||
                items.get(uid, pending.id)?.turn() != pending ||
                db.conflicts().hasOpen(pending.id) || db.conflicts().hasOpen(session.id)) return@withTransaction false
            val next = pending.copy(reply = reply, state = state)
            save(next.id, Kind.RoleplayTurn, codec.encodeToString(next))
        }.also(::notifyCommit)

    suspend fun remove(expected: Transcript): Boolean = db.withTransaction {
        val session = expected.session
        val chat = read(session.id) ?: return@withTransaction false
        if (!chat.canRemove(expected)) return@withTransaction false
        val now = nowMs()
        chat.turns.forEach { items.tombstone(uid, it.id, now) }
        items.tombstone(uid, session.id, now)
        true
    }.also(::notifyCommit)

    suspend fun favorite(expected: Transcript, turn: RoleplayTurn): Boolean = db.withTransaction {
        if (expected.readOnly || turn !in expected.turns || !turn.usableBy(expected.session) ||
            read(expected.session.id) != expected) return@withTransaction false
        save(turn.id, Kind.RoleplayTurn, codec.encodeToString(turn.copy(favorite = !turn.favorite)))
    }.also(::notifyCommit)

    suspend fun removeTurn(expected: Transcript, turn: RoleplayTurn): Boolean = db.withTransaction {
        if (expected.readOnly || turn !in expected.turns || read(expected.session.id) != expected)
            return@withTransaction false
        items.tombstone(uid, turn.id, nowMs())
        true
    }.also(::notifyCommit)

    suspend fun turnParent(expected: TrashItem): RoleplaySession? = db.withTransaction {
        val row = items.get(uid, expected.id) ?: return@withTransaction null
        if (!row.deleted || row.updatedAt != expected.at) return@withTransaction null
        val turn = row.copy(deleted = false).turn() ?: return@withTransaction null
        items.get(uid, turn.sessionId)?.copy(deleted = false)?.session()?.takeIf { it.projectId == turn.projectId }
    }

    suspend fun restoreTurn(expected: TrashItem): Boolean = db.withTransaction {
        val row = items.get(uid, expected.id) ?: return@withTransaction false
        if (!row.deleted || row.updatedAt != expected.at || db.conflicts().hasOpen(row.id))
            return@withTransaction false
        val turn = row.copy(deleted = false).turn() ?: return@withTransaction false
        val chat = read(turn.sessionId) ?: return@withTransaction false
        if (chat.readOnly || chat.session.projectId != turn.projectId) return@withTransaction false
        val now = nowMs()
        items.upsert(row.copy(deleted = false, dirty = true, clientUpdatedAt = now, updatedAt = now))
        true
    }.also(::notifyCommit)

    suspend fun restore(expected: TrashItem): Boolean = db.withTransaction {
        val parent = items.get(uid, expected.id) ?: return@withTransaction false
        if (!parent.deleted || parent.updatedAt != expected.at || parent.kind != Kind.RoleplaySession.wire)
            return@withTransaction false
        val session = parent.copy(deleted = false).session() ?: return@withTransaction false
        if (!validProject(session)) return@withTransaction false
        val conflicts = db.conflicts().openIds().toSet()
        if (session.ocId in conflicts || session.projectId in conflicts) return@withTransaction false
        val candidates = items.deletedInBatch(uid, Kind.RoleplayTurn.wire, parent.clientUpdatedAt)
        val rows = restoreChatRows(parent, candidates, expected.turnIds, conflicts, nowMs())
            ?: return@withTransaction false
        items.upsertAll(rows)
        true
    }.also(::notifyCommit)

    suspend fun deleteProject(id: String) {
        val now = nowMs()
        items.archiveCandidates(uid, id, listOf(Kind.RoleplaySession.wire, Kind.RoleplayTurn.wire)).forEach {
            if (it.session()?.projectId == id || it.turn()?.projectId == id) items.tombstone(uid, it.id, now)
        }
    }
}
