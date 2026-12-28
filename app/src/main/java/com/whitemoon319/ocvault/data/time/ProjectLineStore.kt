package com.whitemoon319.ocvault.data.time

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import kotlinx.serialization.encodeToString

@Serializable
internal data class LineIndex(val ids: List<String>, val selected: String, val studio: Studio = Studio())

/** Same Room transaction as the source check, separate owner from all 2.x reads, exports and sync.
 * No writes at all when opening a project. One row per history, plus a small selection/index row. */
internal class ProjectLineStore(private val db: AppDb, private val uid: String) {
    private val dao get() = db.items()
    private fun owner(pid: String) = "$uid/project-lines/$pid"

    private suspend fun current(pid: String): ProjectLines {
        val project = dao.get(uid, pid)
        if (project == null || project.deleted || project.kind != Kind.Project.wire || db.conflicts().hasOpen(pid))
            throw TrialConflict()
        val scope = owner(pid)
        val row = dao.get(scope, "#index") ?: run {
            check(dao.exportIds(scope).isEmpty())
            return ProjectLines.initial(pid)
        }
        check(!row.deleted && !row.dirty && row.kind == "timeIndex")
        val index = trialJson.decodeFromString<LineIndex>(row.payload)
        val lines = index.ids.map { id ->
            val item = checkNotNull(dao.get(scope, id))
            check(!item.deleted && !item.dirty && item.kind == "timeTrack")
            trialJson.decodeFromString<ProjectLine>(item.payload).also { check(it.id == id) }
        }
        return ProjectLines(lines, index.selected, index.studio).checked(pid)
    }

    suspend fun load(pid: String) = db.withTransaction { current(pid) }

    private suspend fun publish(pid: String, old: ProjectLines, next: ProjectLines): ProjectLines {
        next.checked(pid)
        if (old == next) return old
        suspend fun put(id: String, kind: String, text: String) {
            if (text.toByteArray().size > TrialArchive.limit) throw TrialFull()
            dao.upsert(ItemEntity(owner(pid), id, kind, payload = text, dirty = false))
        }
        val previous = old.lines.associateBy { it.id }
        for (line in next.lines) {
            if (previous[line.id] != line || dao.get(owner(pid), line.id) == null)
                put(line.id, "timeTrack", trialJson.encodeToString(line))
        }
        put("#index", "timeIndex", trialJson.encodeToString(LineIndex(next.lines.map { it.id }, next.selected, next.studio)))
        return current(pid).also { check(it == next) }
    }

    private suspend fun update(shown: ProjectLines, edit: suspend () -> ProjectLines) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        publish(shown.projectId, shown, edit().recordEdit(shown))
    }

    suspend fun applyChange(shown: ProjectLines, axis: Timeline, next: ProjectLines) = update(shown) {
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (read.axis != axis && !(read.version == null && axis.copy(updatedAt = 0) == read.axis)) throw TrialConflict()
        for (ref in next.studio.nodes.drop(shown.studio.end).flatMap { it.events } +
            next.studio.acts.drop(shown.studio.acts.size).mapNotNull { it.at }) {
            if (!ref.current(shown, axis)) throw TrialConflict()
        }
        next.checked(shown.projectId)
    }

    suspend fun select(shown: ProjectLines, id: String) = update(shown) { shown.copy(selected = id) }
    suspend fun write(shown: ProjectLines, value: Outcome) = update(shown) { shown.write(value) }
    suspend fun event(shown: ProjectLines, old: TimelineEvent?, next: TimelineEvent?) = update(shown) {
        shown.edit(shown.active.withEvent(old, next))
    }

    suspend fun fork(shown: ProjectLines, axis: Timeline, event: TimelineEvent, before: Boolean, name: String) = update(shown) {
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (read.axis != axis || shown.main.clips.isNotEmpty()) throw TrialConflict()
        val cut = requireNotNull(axis.cutAt(event, before))
        val past = requireNotNull(read.frozenPast(cut)).copy(pendingEvents = emptyList())
        // Display only confirmed slices of this event's participants. Authors can also branch an empty cast.
        val actors = if (shown.projectId == Treaty.project) (event.actorIds + Treaty.cast).distinct()
            else event.actorIds.distinct()
        val people = actors.mapNotNull { id -> read.personAt(id, cut)?.let { id to it } }.toMap()
        shown.branch(ForkBase(cut, past, people), event.title, name)
    }

    /** Explicit, one-time copy from the previous Alpha. Never repopulate deleted or colliding records. */
    suspend fun addSample(book: TrialBook, selected: String?) = db.withTransaction {
        val pid = Treaty.project
        val lines = ProjectLines.sample(book, selected)
        check(dao.exportIds(owner(pid)).isEmpty())
        for (row in Treaty.source) {
            check(dao.get(uid, row.id) == null && !db.conflicts().hasOpen(row.id))
        }
        dao.upsertAll(Treaty.source.map { it.entity().copy(ownerUid = uid, rev = 0) })
        check(db.readMainline(uid, pid) is MainlineRead.Ready)
        publish(pid, ProjectLines.initial(pid), lines)
    }

    suspend fun knowledge(shown: ProjectLines): Map<String, List<String>> = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        if (shown.active != shown.main) return@withTransaction emptyMap()
        dao.archiveCandidates(uid, shown.projectId, listOf(Kind.Knowledge.wire)).mapNotNull {
            val note = trialJson.decodeFromString<KnowledgeNote>(it.payload)
            note.fact.eventId?.takeIf { note.projectId == shown.projectId }?.let { id -> id to note.ocId }
        }.groupBy({ it.first }, { it.second })
    }

    suspend fun packet(shown: ProjectLines) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        db.timePacket(uid, shown)
    }
    suspend fun install(incoming: TimePacket, expected: TimePacket?) = db.withTransaction {
        val pid = incoming.book.projectId
        incoming.validate()
        if (expected == null) {
            if (dao.exportIds(owner(pid)).isNotEmpty() || incoming.source.any {
                dao.get(uid, it.id) != null || db.conflicts().hasOpen(it.id)
            }) throw TrialConflict()
            dao.upsertAll(incoming.source.map { it.entity().copy(ownerUid = uid, rev = 0) })
        } else if (packet(expected.book) != expected || expected.source != incoming.source ||
            expected.book.mergeFrom(incoming.book) != incoming.book) throw TrialConflict()
        val saved = publish(pid, expected?.book ?: ProjectLines.initial(pid), incoming.book)
        check(db.timePacket(uid, saved) == incoming)
        saved
    }
}
