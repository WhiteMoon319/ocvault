package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.time.timePacket
import com.whitemoon319.ocvault.data.time.readBook
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

internal data class CopySlice(val person: String, val event: String, val relations: Int, val experiences: Int, val known: Int)
internal data class CopyProject(val id: String, val title: String)
internal data class CopyReport(
    val created: Long, val counts: Map<CopyBlock, Int>, val projects: Int, val people: Int,
    val orders: Int, val revisions: Int, val sessions: Int, val attachments: Int,
    val dirty: Int, val conflicts: Int, val since: Long?, val samples: List<CopySlice>,
    val problems: List<String>, val problemCount: Int,
    val recoverable: List<CopyProject> = emptyList(), val blockHashes: List<String> = emptyList(),
)

/** Report the archived state, never rebind a frozen opening to today's cast. Only expose short identifiers. */
internal suspend fun AppDb.inspectCopy(created: Long, counts: Map<CopyBlock, Int>): CopyReport {
    val uid = VaultRepo.LOCAL_UID
    val json = Json { ignoreUnknownKeys = true }
    val problems = mutableListOf<String>()
    var problemCount = 0
    fun issue(id: String) {
        problemCount++
        if (problems.size < 60) problems += id.filterNot { it.isISOControl() }.take(80)
    }
    val samples = mutableListOf<CopySlice>()
    val projects = mutableSetOf<String>()
    val recoverable = mutableMapOf<String, CopyProject>()
    val characters = mutableMapOf<String, String>()
    val axes = mutableMapOf<String, Timeline>()
    val eventIds = mutableMapOf<String, Set<String>>()
    val bonds = mutableMapOf<String, BondIndex>()
    val conflicts = conflicts().openIds().toSet()
    var sessions = 0
    var attachments = 0
    suspend fun read(kind: Kind, inspect: suspend (String, String) -> Unit) {
        for (id in items().idsByKind(uid, kind.wire)) {
            currentCoroutineContext().ensureActive()
            try { inspect(id, checkNotNull(items().get(uid, id)).payload) }
            catch (_: Exception) { currentCoroutineContext().ensureActive(); issue(id) }
        }
    }
    read(Kind.Project) { id, raw -> require(json.decodeFromString<Project>(raw).id == id); projects += id }
    read(Kind.TimeTrack) { id, raw ->
        val book = items().readBook(uid,id,raw)
        require(book.projectId in projects && id !in conflicts)
        val packet = timePacket(uid, book)
        recoverable[book.projectId] = CopyProject(book.projectId, packet.title)
    }
    val prefix = "$uid/project-lines/"
    for (owner in items().localLineOwners(prefix)) {
        val pid = owner.removePrefix(prefix)
        try {
            require(pid in projects)
            // A detached local index and a remote head are two candidates. Never pick one silently.
            require(pid !in recoverable)
            val packet = timePacket(uid, com.whitemoon319.ocvault.data.time.ProjectLineStore(this, uid).load(pid))
            recoverable[pid] = CopyProject(pid, packet.title)
        } catch (_: Exception) { currentCoroutineContext().ensureActive(); issue(pid) }
    }
    read(Kind.Oc) { id, raw ->
        val person = json.decodeFromString<Oc>(raw)
        require(person.id == id && person.projectId in projects)
        characters[id] = person.projectId
    }
    read(Kind.Timeline) { id, raw ->
        val axis = json.decodeFromString<Timeline>(raw)
        require(id == "timeline-${axis.projectId}" && axis.projectId in projects && axis.eras.isNotEmpty())
        val days = DayIndex(axis)
        require(axis.dayOrders.all { days.groups(it.day) == it.groups })
        val ids = axis.events.map { it.id }.toSet()
        require(ids.size == axis.events.size)
        for (e in axis.events) {
            if (e.actorIds.any { characters[it] != axis.projectId } || e.causeIds.any { it !in ids }) issue(e.id)
        }
        eventIds[axis.projectId] = ids
        axes[axis.projectId] = axis
    }
    read(Kind.Article) { id, raw ->
        val article = json.decodeFromString<Article>(raw)
        require(article.id == id && article.projectId in projects)
        val events = eventIds[article.projectId].orEmpty()
        require(article.scenes.mapNotNull { it.eventId }.plus(listOfNotNull(article.eventId)).all { it in events })
    }
    read(Kind.Relation) { id, raw ->
        val r = json.decodeFromString<Relation>(raw)
        require(r.id == id && r.projectId in projects && characters[r.fromId] == r.projectId && characters[r.toId] == r.projectId)
        val index = bonds.getOrPut(r.projectId) { BondIndex(axes[r.projectId] ?: Timeline(r.projectId)) }
        require(index.history(r).issue == null)
    }
    read(Kind.RoleplaySession) { id, raw ->
        val session = json.decodeFromString<RoleplaySession>(raw)
        require(session.id == id && session.projectId in projects && session.supported() && session.anchor.validFrozenDate(session.era))
        sessions++
    }
    read(Kind.GroupRoom) { id, raw ->
        val room = json.decodeFromString<GroupRoom>(raw)
        require(room.id == id && room.projectId in projects && room.valid())
        sessions++
    }
    read(Kind.WorldFile) { id, raw ->
        val file = json.decodeFromString<WorldFile>(raw)
        require(file.id == id && file.projectId in projects && file.valid())
        val missing = (0 until file.count).map(file::partId).filter { key ->
            val row = items().get(uid, key)
            row == null || row.kind != Kind.WorldPart.wire || row.deleted || key in conflicts
        }
        if (missing.isNotEmpty()) missing.forEach(::issue)
        else {
            var last = id
            if (file.verify(discardBytes) { key ->
                last = key
                json.decodeFromString<WorldPart>(checkNotNull(items().get(uid, key)).payload)
            }) attachments++ else issue(last)
        }
    }
    // Sample both the character and their time-specific relationships with the same resolver used by the editor.
    val source = CharacterSource(this, uid)
    for ((person, pid) in characters.entries.sortedBy { it.key }.take(8)) {
        val archive = (source.current(pid, person) as? ArchiveRead.Ready)?.archive
        if (archive == null) { issue(person); continue }
        val axis = archive.timeline
        val focus = axis.chronological().lastOrNull { person in it.actorIds || person in it.overrides }
        val anchor = focus?.let { event ->
            SliceAnchor(event.stamp, eventId = event.id.takeIf { DayIndex(axis).groups(event.stamp) != null })
        }
        val result = archive.resolve(anchor)
        if (result !is SliceResult.Ready || result.value.incomplete) { issue(person); continue }
        val value = result.value
        samples += CopySlice(value.name.take(40), focus?.title?.take(40).orEmpty(), value.relations.size,
            value.experiences.size, value.known.size)
    }
    val db = openHelper.readableDatabase
    db.query("SELECT articleId FROM oc_body_version v WHERE NOT EXISTS (SELECT 1 FROM oc_item i WHERE i.id=v.articleId AND i.kind='article')").use { c ->
        while (c.moveToNext()) issue(c.getString(0))
    }
    val history = db.query("SELECT DISTINCT itemId FROM oc_item_version ORDER BY itemId LIMIT 16").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
    }
    for (id in history) {
        val chain = versions().list(uid, id)
        if (chain.isEmpty() || replay(chain, chain.last().seq) == null) issue(id)
    }
    val bodyCount = db.query("SELECT COUNT(*) FROM oc_body_version WHERE slot != ?", arrayOf(NO_LEGACY_BACKFILL)).use {
        check(it.moveToFirst()); it.getInt(0)
    }
    return CopyReport(created, counts + (CopyBlock.Bodies to bodyCount), projects.size, characters.size, axes.values.sumOf { it.dayOrders.size },
        axes.values.sumOf { it.dateRevisions.size }, sessions, attachments, items().dirtyIds(uid).size,
        conflicts.size, syncState().get(uid)?.since, samples, problems, problemCount, recoverable.values.sortedBy { it.id })
}
