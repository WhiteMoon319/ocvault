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

internal data class EnrollmentPreview(val packet: TimePacket, val files: List<WorldFile>)

internal enum class LineStorage { Local, Restored, Pending, Synced, Conflict, Separate }

/** Existing local books remain local until the author opts in. An enrolled project has one
 * authoritative timeTrack record. Its cursor and last undo are private to this installation. */
internal class ProjectLineStore(private val db: AppDb, private val uid: String) {
    private val dao get() = db.items()
    private fun owner(pid: String) = "$uid/project-lines/$pid"

    // Reuse only the last verified payload for this store. Compare bytes, not timestamps or revisions,
    // because a local dirty write can keep both. All accesses are serialized by the Room transaction.
    private var cache: Pair<String, ProjectLines>? = null
    private suspend fun unpack(row: ItemEntity, pid: String): ProjectLines {
        if (trialJson.decodeFromString<TimeTrack>(row.payload).format == 2) return dao.readBook(uid,row.id,row.payload)
        val prior = cache
        if (prior != null && prior.second.projectId == pid && prior.first == row.payload) return prior.second
        return TimeTrack.read(row.id, row.payload).also { cache = row.payload to it }
    }

    private suspend fun current(pid: String, exportLocal: Boolean = false): ProjectLines {
        val project = dao.get(uid, pid)
        if (project == null || project.deleted || project.kind != Kind.Project.wire || !exportLocal && db.conflicts().hasOpen(pid))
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
            check(dao.exportIds(scope).all { it == "#cursor" || it == "#undo" || it == "#protected" ||
                it.startsWith("#round:") || it.startsWith("#part:#round:") || it.startsWith("#revision:") || it.startsWith("#snapshot:") || it.startsWith("#part:#snapshot:") })
            return ProjectLines.initial(pid)
        }
        return localBook(pid, row)
    }

    // Called in the project deletion transaction. The marker never enters the sync queue.
    internal suspend fun trashLocal(pid: String, batch: Long) {
        val scope = owner(pid)
        val index = dao.get(scope, "#index")
        if (index != null && !index.deleted) {
            dao.upsert(index.copy(id = "#trash-index", deleted = true, updatedAt = batch))
        }
        dao.setLocalDeleted(scope, true, batch)
    }

    internal suspend fun restorable(pid: String, batch: Long): Boolean {
        val scope = owner(pid)
        val marker = dao.get(scope, "#trash-index")
        val row = dao.get(scope, "#index") ?: return marker == null
        if (marker != null && (marker.updatedAt != batch || marker.payload != row.payload || !row.deleted)) return false
        return try {
            localBook(pid, row, batch.takeIf { row.deleted })
            true
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun localBook(pid: String, row: ItemEntity, deletedAt: Long? = null): ProjectLines {
        val scope = owner(pid)
        check(row.kind == "timeIndex")
        val blocks = LineBlocks(dao, scope)
        val index = trialJson.decodeFromString<LineIndex>(blocks.read(row, deletedAt))
        require(index.ids.distinct().size == index.ids.size && index.ids.none { it.startsWith('#') })
        val lines = index.ids.map { id ->
            val item = checkNotNull(dao.get(scope, id))
            check(item.kind == "timeTrack")
            trialJson.decodeFromString<ProjectLine>(blocks.read(item, deletedAt)).also { check(it.id == id) }
        }
        return ProjectLines(lines, index.selected, index.studio).checked(pid)
    }

    private suspend fun liveFacts(axis: Timeline) = HistoryFacts.read(axis,
        dao.archiveCandidates(uid, axis.projectId, HistoryFacts.kinds), db.conflicts().openIds().toSet())

    suspend fun facts(shown: ProjectLines, mainAxis: Timeline) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        if (shown.active != shown.main) return@withTransaction shown.active.localFacts()
        val read = db.readMainline(uid, shown.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        if (!read.matches(mainAxis)) throw TrialConflict()
        liveFacts(read.axis)
    }

    suspend fun exportLocal(pid: String) = db.withTransaction {
        if (dao.get(owner(pid), "#index") == null) throw TrialConflict()
        current(pid, exportLocal = true)
    }

    suspend fun load(pid: String) = db.withTransaction { current(pid) }

    suspend fun storage(pid: String): LineStorage = db.withTransaction {
        val id = TimeTrack.key(pid)
        val row = dao.get(uid, id) ?: return@withTransaction LineStorage.Local
        when {
            db.conflicts().hasOpen(id) || row.deleted || row.kind != Kind.TimeTrack.wire -> LineStorage.Conflict
            dao.get(owner(pid), "#index") != null -> LineStorage.Separate
            row.dirty -> LineStorage.Pending
            row.rev == 0 -> LineStorage.Restored
            else -> LineStorage.Synced
        }
    }

    private suspend fun saveHead(next: ProjectLines, enroll: Boolean = false) {
        val key = TimeTrack.key(next.projectId)
        val old = dao.get(uid, key)
        if (db.conflicts().hasOpen(key) || old?.deleted == true || old != null && old.kind != Kind.TimeTrack.wire)
            throw TrialConflict()
        val detached = old != null && old.rev == 0 && !old.dirty
        val head = dao.stageBook(uid, next, enroll || !detached)
        val payload = trialJson.encodeToString(head)
        if (old?.payload == payload && !(detached && enroll)) return
        if (old != null) {
            SyncStore(db, uid).rememberBeforeEdit(old)
            // IDs are project-scoped. Keep superseded bytes for local history, off the queue.
            val prior = trialJson.decodeFromString<TimeTrack>(old.payload)
            if (prior.format == 2) {
                val live = if (head.format == 2) head.parts(key).toSet() else emptySet()
                val obsolete = prior.parts(key) - live
                if (obsolete.isNotEmpty()) dao.setBlockQueue(uid, obsolete, false)
            }
        }
        val ts = nowMs()
        dao.upsert(ItemEntity(uid, key, Kind.TimeTrack.wire, rev = old?.rev ?: 0, serverSeq = old?.serverSeq ?: 0,
            payload = payload, updatedAt = ts, clientUpdatedAt = ts, dirty = enroll || !detached))
    }

    private suspend fun cursor(book: ProjectLines) = dao.upsert(ItemEntity(owner(book.projectId), "#cursor",
        "timeCursor", payload = book.selected, dirty = false))

    suspend fun editingPaused(pid: String) = dao.get(owner(pid),"#protected")?.deleted == false

    suspend fun protect(book: ProjectLines, enabled: Boolean) = db.withTransaction {
        val pid = book.projectId
        if (current(pid) != book) throw TrialConflict()
        if (enabled) dao.upsert(ItemEntity(owner(pid),"#protected","timeProtection",payload="1",dirty=false))
        else dao.removeLocal(owner(pid),"#protected")
        book
    }

    private suspend fun attachments(pid: String): List<WorldFile> = dao.archiveCandidates(uid, pid, listOf(Kind.WorldFile.wire))
        .map { row -> trialJson.decodeFromString<WorldFile>(row.payload).also { check(it.id == row.id && it.valid()) } }
        .filter { it.projectId == pid }

    suspend fun enrollmentPreview(shown: ProjectLines) = db.withTransaction {
        EnrollmentPreview(packet(shown), attachments(shown.projectId))
    }

    private suspend fun enqueueFiles(preview: EnrollmentPreview) {
        val worlds = preview.packet.source.filter { it.kind == Kind.World.wire }
            .map { trialJson.decodeFromString<WorldEntry>(it.payload) }
        val tree = WorldTree(worlds)
        suspend fun queue(id: String) {
            val row = requireNotNull(dao.get(uid, id))
            if (!row.dirty && row.rev == 0) dao.upsert(row.copy(dirty = true))
        }
        for (file in preview.files) {
            if (tree.rootById[file.ownerId] != file.rootId || db.conflicts().hasOpen(file.id)) throw TrialConflict()
            val valid = file.verify(com.whitemoon319.ocvault.data.repo.discardBytes) { id ->
                val row = dao.get(uid, id)
                if (row == null || row.deleted || row.kind != Kind.WorldPart.wire || db.conflicts().hasOpen(id)) null
                else trialJson.decodeFromString<WorldPart>(row.payload)
            }
            if (!valid) throw TrialConflict()
            for (i in 0 until file.count) queue(file.partId(i))
            queue(file.id)
        }
    }

    suspend fun enroll(shown: ProjectLines, preview: EnrollmentPreview? = null, includeFiles: Boolean = false) = db.withTransaction {
        val pid = shown.projectId
        if (editingPaused(shown.projectId)) throw TrialConflict()
        val packet = packet(shown)
        if (preview != null && (preview.packet != packet || preview.files != attachments(pid))) throw TrialConflict()
        if (includeFiles) enqueueFiles(requireNotNull(preview))
        val head = dao.get(uid, TimeTrack.key(pid))
        val next = if (head == null || storage(pid) == LineStorage.Restored) shown else {
            if (storage(pid) != LineStorage.Separate) throw TrialConflict()
            shown.mergeFrom(dao.readBook(uid,head.id, head.payload))
        }
        // An imported project may still have never-sent main records. Include its source on opt-in.
        for (source in packet.source) {
            val row = requireNotNull(dao.get(uid, source.id))
            if (!row.dirty && row.rev == 0) dao.upsert(row.copy(dirty = true, clientUpdatedAt = nowMs()))
        }
        saveHead(next, enroll = true)
        val blocks = LineBlocks(dao, owner(pid))
        for (id in shown.lines.map { it.id } + "#index") blocks.remove(id)
        cursor(next)
        current(pid).also { check(it == next) }
    }

    private fun log(pid: String) = RevisionLog(dao,uid,pid)
    suspend fun history(book: ProjectLines) = db.withTransaction {
        if (current(book.projectId) != book) throw TrialConflict()
        log(book.projectId).entries()
    }
    suspend fun version(book: ProjectLines, entry: RevisionEntry) = db.withTransaction {
        if (current(book.projectId) != book) throw TrialConflict()
        log(book.projectId).read(entry)
    }
    suspend fun repair(book: ProjectLines, entry: RevisionEntry, line: String, name: String) = db.withTransaction {
        if (current(book.projectId) != book || storage(book.projectId) == LineStorage.Conflict) throw TrialConflict()
        val prior = version(book,entry).at(line)
        val read = db.readMainline(uid,book.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        val next = book.repairBranch(prior,read.axis,name).recordEdit(book)
        db.timePacket(uid,next)
        publish(book.projectId,book,next,repairOnly=true)
    }

    suspend fun inverse(book: ProjectLines, entry: RevisionEntry) = db.withTransaction {
        if (current(book.projectId) != book) throw TrialConflict()
        val read = db.readMainline(uid,book.projectId) as? MainlineRead.Ready ?: throw TrialConflict()
        log(book.projectId).inverse(book,entry,read.axis).also { db.timePacket(uid,it) }
    }
    suspend fun undoEntry(book: ProjectLines, entry: RevisionEntry, preview: ProjectLines) = update(book) {
        if (inverse(book,entry) != preview) throw TrialConflict()
        preview
    }

    suspend fun undoPreview(shown: ProjectLines): ProjectLines? = db.withTransaction {
        val row = dao.get(owner(shown.projectId), "#undo") ?: return@withTransaction null
        if (row.deleted || row.kind != "timeUndo") return@withTransaction null
        if (row.payload.startsWith("@")) {
            val log = log(shown.projectId)
            val entry = log.entries().singleOrNull { "@" + it.id == row.payload } ?: return@withTransaction null
            return@withTransaction if (entry.expected == TimeTrack.stamp(shown)) log.read(entry) else null
        }
        val edit = trialJson.decodeFromString<LineUndo>(row.payload)
        if (edit.expected != TimeTrack.stamp(shown)) return@withTransaction null
        edit.before.unpack(TimeTrack.key(shown.projectId)).at(edit.selected)
    }

    suspend fun undo(shown: ProjectLines, preview: ProjectLines) = db.withTransaction {
        val pid = shown.projectId
        if (current(pid) != shown || undoPreview(shown) != preview) throw TrialConflict()
        val removed = shown.lines.map { it.id }.toSet() - preview.lines.map { it.id }.toSet()
        val restored = preview.copy(studio = preview.studio.copy(retired = preview.studio.retired + shown.studio.retired + removed)).recordEdit(shown)
        db.timePacket(uid, restored)
        val result = publish(pid, shown, restored, remember = false)
        dao.removeLocal(owner(pid), "#undo")
        result
    }

    private suspend fun publish(pid: String, old: ProjectLines, next: ProjectLines, remember: Boolean = true, repairOnly: Boolean = false): ProjectLines {
        if (editingPaused(pid) && old.copy(selected=next.selected) != next) {
            if (!repairOnly || next.lines.dropLast(1) != old.lines || next.studio != old.studio ||
                next.active != next.lines.last()) throw TrialConflict()
        }
        next.checked(pid)
        val scope = owner(pid)
        val enrolled = dao.get(scope, "#index") == null && dao.get(uid, TimeTrack.key(pid)) != null
        if (old == next && (enrolled || dao.get(scope, "#index") != null)) return old
        val edited = old.copy(selected = next.selected) != next
        if (edited && remember) {
            val record = log(pid).append(old,next)
            dao.upsert(ItemEntity(scope,"#undo","timeUndo",payload="@" + record.id,dirty=false))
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
        if (current(shown.projectId) != shown || storage(shown.projectId) == LineStorage.Conflict) throw TrialConflict()
        publish(shown.projectId, shown, edit().recordEdit(shown))
    }

    private val roundJson = kotlinx.serialization.json.Json(trialJson) { allowStructuredMapKeys = true }
    private fun draftKey(book: ProjectLines) = "#round:${book.selected}"
    suspend fun pendingRound(book: ProjectLines): RoundDraft? = db.withTransaction {
        val scope = owner(book.projectId)
        if (current(book.projectId) != book) throw TrialConflict()
        val row = dao.get(scope,draftKey(book)) ?: return@withTransaction null
        require(row.kind == "timeDraft")
        roundJson.decodeFromString<RoundDraft>(LineBlocks(dao,scope).read(row))
    }

    suspend fun keepRound(book: ProjectLines, draft: RoundDraft?) = db.withTransaction {
        if (current(book.projectId) != book || editingPaused(book.projectId)) throw TrialConflict()
        val blocks = LineBlocks(dao,owner(book.projectId))
        if (draft == null) blocks.remove(draftKey(book)) else {
            val axis = (db.readMainline(uid,book.projectId) as? MainlineRead.Ready)?.axis ?: throw TrialConflict()
            val events = book.active.axis(axis).events
            require(draft.start in events && draft.trigger in events && draft.memories.values.all { it.length <= 2000 })
            blocks.put(draftKey(book),"timeDraft",roundJson.encodeToString(draft))
        }
        book
    }

    suspend fun commitRound(preview: RoundPreview) = db.withTransaction {
        val (book, axis, draft) = preview
        val fresh = facts(book, axis)
        if (fresh != preview.source || book.previewRound(axis, fresh, draft) != preview) throw TrialConflict()
        val result = applyChange(book, axis, book.beginReviewedRound(axis, draft))
        LineBlocks(dao,owner(book.projectId)).remove(draftKey(book))
        result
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
        shown.checkPins(axis, next.studio.nodes.drop(shown.studio.end))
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
                val origin = if (parent == next.main) liveFacts(read.axis) else parent.localFacts()
                origin?.through(parent.axis(axis), base.cut)
            }
            child.copy(base = base.copy(facts = facts))
        }
        val result = next.copy(lines = lines).checked(shown.projectId)
        for (cause in result.studio.causes) if (cause !in shown.studio.causes && shown.studio.causes.any { it.id == cause.id })
            require(cause.current(result,axis))
        val changedScenes = result.studio.scenes.filter { it.witness != null && it !in shown.studio.scenes }
        if (changedScenes.isNotEmpty()) {
            val live = liveFacts(read.axis).people
            for (scene in changedScenes) {
                val line = result.line(scene.at.line)
                val cast = result.localNames(axis,line,scene.at.event,live)
                require(scene.witness in cast && scene.viewpoint in cast)
                scene.corrected?.let { event ->
                    val order = line.axis(axis).chronological()
                    require(order.indexOf(event) > order.indexOf(scene.at.event) && scene.witness in result.localNames(axis,line,event,live))
                }
            }
        }
        val priorLinks = shown.studio.links.associateBy { it.id }
        val changedLinks = result.studio.links.filter { priorLinks[it.id] != it }
        if (changedLinks.isNotEmpty()) {
            val people = liveFacts(read.axis).people
            for (link in changedLinks) result.checkMeeting(axis,people,link)
        }
        val added = result.studio.acts - shown.studio.acts.toSet()
        if (added.isNotEmpty()) result.checkBodies(axis, liveFacts(read.axis).people, added)
        result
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

    suspend fun repairParent(book: ProjectLines, axis: Timeline, expected: ParentReview, name: String) = db.withTransaction {
        if (review(book,axis) != expected || storage(book.projectId) == LineStorage.Conflict) throw TrialConflict()
        val next = book.repairBranch(book,axis,name).recordEdit(book)
        db.timePacket(uid,next)
        publish(book.projectId,book,next,repairOnly=true)
    }

    suspend fun chooseParent(book: ProjectLines, axis: Timeline, shown: ParentReview, take: Set<ParentField>) = update(book) {
        if (review(book,axis) != shown) throw TrialConflict()
        book.decideParent(shown,take).also { db.timePacket(uid,it) }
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
        if (shown.active != shown.main) return@withTransaction shown.active.localFacts()?.notes.orEmpty()
            .mapNotNull { note -> note.fact.eventId?.let { it to note.ocId } }.groupBy({ it.first }, { it.second })
        dao.archiveCandidates(uid, shown.projectId, listOf(Kind.Knowledge.wire)).mapNotNull {
            val note = trialJson.decodeFromString<KnowledgeNote>(it.payload)
            note.fact.eventId?.takeIf { note.projectId == shown.projectId }?.let { id -> id to note.ocId }
        }.groupBy({ it.first }, { it.second })
    }

    suspend fun packet(shown: ProjectLines) = db.withTransaction {
        if (storage(shown.projectId) == LineStorage.Conflict) throw TrialConflict()
        exportPacket(shown)
    }

    suspend fun exportPacket(shown: ProjectLines) = db.withTransaction {
        if (current(shown.projectId) != shown) throw TrialConflict()
        db.timePacket(uid, shown)
    }
    suspend fun saveSingle(expected: TimePacket, name: String) = db.withTransaction {
        if (exportPacket(expected.book) != expected) throw TrialConflict()
        val packet = expected.singleHistory(name)
        val pid = packet.book.projectId
        if (dao.hasRows(owner(pid)) || dao.get(uid,TimeTrack.key(pid)) != null ||
            packet.source.any { dao.get(uid,it.id) != null || db.conflicts().hasOpen(it.id) }) throw TrialConflict()
        val ts = nowMs()
        dao.upsertAll(packet.source.map { it.entity().copy(ownerUid=uid,rev=0,dirty=true,clientUpdatedAt=ts,updatedAt=ts) })
        check(db.timePacket(uid,current(pid)) == packet)
        pid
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
