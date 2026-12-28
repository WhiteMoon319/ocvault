package com.whitemoon319.ocvault.data.time

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable
import com.whitemoon319.ocvault.data.repo.SyncStore
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import kotlinx.serialization.encodeToString

@Serializable
internal data class LineIndex(val ids: List<String>, val selected: String, val studio: Studio = Studio())

@Serializable
internal data class LineUndo(val before: TimeTrack, val selected: String, val expected: String)

internal enum class LineStorage { Local, Pending, Synced, Conflict, Separate }

/** Existing local books remain local until the author opts in. An enrolled project has one
 * authoritative timeTrack record. Its cursor and last undo are private to this installation. */
internal class ProjectLineStore(private val db: AppDb, private val uid: String) {
    private val dao get() = db.items()
    private fun owner(pid: String) = "$uid/project-lines/$pid"

    // Reuse only the last verified payload for this store. Compare bytes, not timestamps or revisions,
    // because a local dirty write can keep both. All accesses are serialized by the Room transaction.
    private var cache: Pair<String, ProjectLines>? = null
    private fun unpack(row: ItemEntity, pid: String): ProjectLines {
        val prior = cache
        if (prior != null && prior.second.projectId == pid && prior.first == row.payload) return prior.second
        return TimeTrack.read(row.id, row.payload).also { cache = row.payload to it }
    }

    private suspend fun current(pid: String): ProjectLines {
        val project = dao.get(uid, pid)
        if (project == null || project.deleted || project.kind != Kind.Project.wire || db.conflicts().hasOpen(pid))
            throw TrialConflict()
        val scope = owner(pid)
        val row = dao.get(scope, "#index") ?: run {
            val head = dao.get(uid, TimeTrack.key(pid))
            if (head != null) {
                if (head.kind != Kind.TimeTrack.wire || head.deleted) throw TrialConflict()
                val book = unpack(head, pid)
                val cursor = dao.get(scope, "#cursor")?.payload
                return if (book.lines.any { it.id == cursor }) book.at(requireNotNull(cursor)) else book
            }
            check(dao.exportIds(scope).all { it == "#cursor" || it == "#undo" })
            return ProjectLines.initial(pid)
        }
        check(!row.deleted && !row.dirty && row.kind == "timeIndex")
        val blocks = LineBlocks(dao, scope)
        val index = trialJson.decodeFromString<LineIndex>(blocks.read(row))
        require(index.ids.distinct().size == index.ids.size && index.ids.none { it.startsWith('#') })
        val lines = index.ids.map { id ->
            val item = checkNotNull(dao.get(scope, id))
            check(!item.deleted && !item.dirty && item.kind == "timeTrack")
            trialJson.decodeFromString<ProjectLine>(blocks.read(item)).also { check(it.id == id) }
        }
        return ProjectLines(lines, index.selected, index.studio).checked(pid)
    }

    private suspend fun liveFacts(axis: Timeline) = HistoryFacts.read(axis,
        dao.archiveCandidates(uid, axis.projectId, HistoryFacts.kinds), db.conflicts().openIds().toSet())

    suspend fun facts(shown: ProjectLines, mainAxis: Timeline) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        if (shown.active != shown.main) return@withTransaction shown.active.base?.facts
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (!read.matches(mainAxis)) throw TrialConflict()
        liveFacts(read.axis)
    }

    suspend fun load(pid: String) = db.withTransaction { current(pid) }

    suspend fun storage(pid: String): LineStorage = db.withTransaction {
        val id = TimeTrack.key(pid)
        val row = dao.get(uid, id) ?: return@withTransaction LineStorage.Local
        when {
            db.conflicts().hasOpen(id) || row.deleted || row.kind != Kind.TimeTrack.wire -> LineStorage.Conflict
            dao.get(owner(pid), "#index") != null -> LineStorage.Separate
            row.dirty -> LineStorage.Pending
            else -> LineStorage.Synced
        }
    }

    private suspend fun saveHead(next: ProjectLines) {
        val key = TimeTrack.key(next.projectId)
        val old = dao.get(uid, key)
        if (db.conflicts().hasOpen(key) || old?.deleted == true || old != null && old.kind != Kind.TimeTrack.wire)
            throw TrialConflict()
        val payload = trialJson.encodeToString(TimeTrack.pack(next))
        if (old?.payload == payload) return
        if (old != null) SyncStore(db, uid).rememberBeforeEdit(old)
        val ts = nowMs()
        dao.upsert(ItemEntity(uid, key, Kind.TimeTrack.wire, rev = old?.rev ?: 0, serverSeq = old?.serverSeq ?: 0,
            payload = payload, updatedAt = ts, clientUpdatedAt = ts))
    }

    private suspend fun cursor(book: ProjectLines) = dao.upsert(ItemEntity(owner(book.projectId), "#cursor",
        "timeCursor", payload = book.selected, dirty = false))

    suspend fun enroll(shown: ProjectLines) = db.withTransaction {
        val pid = shown.projectId
        val packet = packet(shown)
        val head = dao.get(uid, TimeTrack.key(pid))
        val next = if (head == null) shown else {
            if (storage(pid) != LineStorage.Separate) throw TrialConflict()
            shown.mergeFrom(TimeTrack.read(head.id, head.payload))
        }
        // An imported project may still have never-sent main records. Include its source on opt-in.
        for (source in packet.source) {
            val row = requireNotNull(dao.get(uid, source.id))
            if (!row.dirty && row.rev == 0) dao.upsert(row.copy(dirty = true, clientUpdatedAt = nowMs()))
        }
        saveHead(next)
        val blocks = LineBlocks(dao, owner(pid))
        for (id in shown.lines.map { it.id } + "#index") blocks.remove(id)
        cursor(next)
        current(pid).also { check(it == next) }
    }

    suspend fun undoPreview(shown: ProjectLines): ProjectLines? = db.withTransaction {
        val row = dao.get(owner(shown.projectId), "#undo") ?: return@withTransaction null
        if (row.deleted || row.kind != "timeUndo") return@withTransaction null
        val edit = trialJson.decodeFromString<LineUndo>(row.payload)
        if (edit.expected != TimeTrack.stamp(shown)) return@withTransaction null
        edit.before.unpack(TimeTrack.key(shown.projectId)).at(edit.selected)
    }

    suspend fun undo(shown: ProjectLines, preview: ProjectLines) = db.withTransaction {
        val pid = shown.projectId
        if (current(pid) != shown || undoPreview(shown) != preview) throw TrialConflict()
        val restored = preview.recordEdit(shown)
        db.timePacket(uid, restored)
        val result = publish(pid, shown, restored, remember = false)
        dao.removeLocal(owner(pid), "#undo")
        result
    }

    private suspend fun publish(pid: String, old: ProjectLines, next: ProjectLines, remember: Boolean = true): ProjectLines {
        next.checked(pid)
        val scope = owner(pid)
        val enrolled = dao.get(scope, "#index") == null && dao.get(uid, TimeTrack.key(pid)) != null
        if (old == next && (enrolled || dao.get(scope, "#index") != null)) return old
        val edited = old.copy(selected = next.selected) != next
        if (edited && remember) {
            val record = try { LineUndo(TimeTrack.pack(old), old.selected, TimeTrack.stamp(next)) }
                catch (_: TrialFull) { null }
            if (record == null) dao.removeLocal(scope, "#undo")
            else dao.upsert(ItemEntity(scope, "#undo", "timeUndo", payload = trialJson.encodeToString(record), dirty = false))
        }
        if (enrolled) {
            if (edited) saveHead(next)
            cursor(next)
            return current(pid).also { check(it == next) }
        }
        val blocks = LineBlocks(dao, scope)
        val previous = old.lines.associateBy { it.id }
        for (id in previous.keys - next.lines.map { it.id }.toSet()) blocks.remove(id)
        for (line in next.lines) {
            if (previous[line.id] != line || dao.get(owner(pid), line.id) == null)
                blocks.put(line.id, "timeTrack", trialJson.encodeToString(line))
        }
        blocks.put("#index", "timeIndex", trialJson.encodeToString(LineIndex(next.lines.map { it.id }, next.selected, next.studio)))
        return current(pid).also { check(it == next) }
    }

    private suspend fun update(shown: ProjectLines, edit: suspend () -> ProjectLines) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        publish(shown.projectId, shown, edit().recordEdit(shown))
    }

    suspend fun commitRound(preview: RoundPreview) = db.withTransaction {
        val (book, axis, draft) = preview
        val fresh = facts(book, axis)
        if (fresh != preview.source || book.previewRound(axis, fresh, draft) != preview) throw TrialConflict()
        val (start, trigger, before, memories, loop, rule) = draft
        applyChange(book, axis, book.rewind(axis, start, trigger, before, memories, loop, rule))
    }

    suspend fun saveExchange(expected: TimePacket, axis: Timeline, scene: DirectScene, input: String,
        reply: String, grant: SceneGrant?) = db.withTransaction {
        val fresh = packet(expected.book)
        if (fresh != expected) throw TrialConflict()
        applyChange(expected.book, axis, fresh.acceptReply(axis, scene, input, reply, grant))
    }

    suspend fun applyChange(shown: ProjectLines, axis: Timeline, next: ProjectLines) = update(shown) {
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (read.axis != axis && !(read.version == null && axis.copy(updatedAt = 0) == read.axis)) throw TrialConflict()
        for (ref in next.studio.nodes.drop(shown.studio.end).flatMap { it.events } +
            next.studio.acts.drop(shown.studio.acts.size).mapNotNull { it.at }) {
            if (!ref.current(shown, axis)) throw TrialConflict()
        }
        val known = shown.lines.mapTo(hashSetOf()) { it.id }
        val lines = next.lines.map { child ->
            val base = child.base
            if (base == null || child.id in known || base.facts != null) return@map child
            val facts = if (child.independent) {
                val live = liveFacts(read.axis)
                HistoryFacts(live.people.map { it.copy(birth = null, death = null) },
                    live.worlds.map { it.copy(founded = null, ended = null) }, emptyList(), emptyList(), emptyList())
            } else {
                val parent = next.byHistory(base.cut.history)
                val origin = if (parent == next.main) liveFacts(read.axis) else parent.base?.facts
                origin?.through(parent.axis(axis), base.cut)
            }
            child.copy(base = base.copy(facts = facts))
        }
        next.copy(lines = lines).checked(shown.projectId)
    }

    suspend fun select(shown: ProjectLines, id: String) = db.withTransaction {
        val pid = shown.projectId
        val live = current(pid)
        if (live != shown) throw TrialConflict()
        if (id == live.selected) return@withTransaction live
        val next = live.at(id)
        val index = dao.get(owner(pid), "#index")
        if (index == null) cursor(next) else {
            val text = trialJson.encodeToString(LineIndex(next.lines.map { it.id }, id, next.studio))
            LineBlocks(dao, owner(pid)).put("#index", "timeIndex", text)
        }
        next
    }
    suspend fun write(shown: ProjectLines, value: Outcome) = update(shown) { shown.write(value) }
    suspend fun event(shown: ProjectLines, old: TimelineEvent?, next: TimelineEvent?) = update(shown) {
        shown.edit(shown.active.withEvent(old, next))
    }

    suspend fun fork(shown: ProjectLines, axis: Timeline, event: TimelineEvent, before: Boolean, name: String) = update(shown) {
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (!read.matches(axis)) throw TrialConflict()
        val snapshot = shown.freezeParent(read, event, before, if (shown.active == shown.main) liveFacts(read.axis) else null) ?: throw TrialConflict()
        shown.branch(snapshot, event.title, name)
    }

    suspend fun review(shown: ProjectLines, axis: Timeline) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (!read.matches(axis)) throw TrialConflict()
        shown.reviewParent(read, if (shown.active.base?.cut?.history == shown.main.history) liveFacts(read.axis) else null)
    }

    suspend fun refresh(shown: ProjectLines, axis: Timeline, expected: ParentReview) = update(shown) {
        val fresh = review(shown, axis)
        if (fresh != expected || !fresh.safe) throw TrialConflict()
        shown.acceptParent(fresh)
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
        publish(pid, ProjectLines.initial(pid), lines, remember = false)
    }

    suspend fun knowledge(shown: ProjectLines): Map<String, List<String>> = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        if (shown.active != shown.main) return@withTransaction shown.active.base?.facts?.notes.orEmpty()
            .mapNotNull { note -> note.fact.eventId?.let { it to note.ocId } }.groupBy({ it.first }, { it.second })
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
            val key = TimeTrack.key(pid)
            val ids = incoming.source.mapTo(mutableSetOf()) { it.id }
            if (key in ids || dao.hasRows(owner(pid)) || (ids + key + "timeline-$pid").any {
                dao.get(uid, it) != null || db.conflicts().hasOpen(it)
            }) throw TrialConflict()
            dao.upsertAll(incoming.source.map { it.entity().copy(ownerUid = uid, rev = 0) })
        } else if (packet(expected.book) != expected || expected.source != incoming.source ||
            expected.book.mergeFrom(incoming.book) != incoming.book) throw TrialConflict()
        val saved = publish(pid, expected?.book ?: ProjectLines.initial(pid), incoming.book, remember = false)
        check(db.timePacket(uid, saved) == incoming)
        saved
    }
}
