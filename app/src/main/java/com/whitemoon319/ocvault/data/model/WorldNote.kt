package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import kotlinx.serialization.Serializable
import java.security.MessageDigest

@Serializable internal enum class NoteKind { Link, Fact, Rule, Alias, Summary, Template, Identity }
@Serializable internal enum class TargetKind { World, Oc, Event, Article }

/** One independently synchronised assertion. A move never silently transfers evidence to another world. */
@Serializable
internal data class WorldNote(
    val id: String = newId(),
    val projectId: String,
    val rootId: String,
    val ownerId: String,
    val kind: NoteKind,
    val label: String,
    val text: String = "",
    val target: TargetKind? = null,
    val targetId: String? = null,
    val reverse: Boolean = false,
    val mutual: Boolean = false,
    val since: Stamp? = null,
    val until: Stamp? = null,
    val eventId: String? = null,
    val sourceId: String? = null,
    val sourceHash: String? = null,
    val confirmed: Boolean = false,
    val version: Int = 1,
    val evidence: List<String> = emptyList(),
    val image: String? = null,
    val cover: Boolean = false,
) {
    fun fields() = text.lines().map(String::trim).filter(String::isNotEmpty).distinct()
    fun validShape() = version == 1 && listOf(id, projectId, rootId, ownerId, label).all { it.isNotBlank() } &&
        (!cover || image != null && ownerId == rootId) &&
        (image == null || kind == NoteKind.Summary && image.length in 4..163840 && image.startsWith("/9j/")) &&
        evidence.size <= 24 && evidence.sumOf { it.length } <= 6000 && label.length <= 120 && text.length <= 16000 &&
        (if (kind == NoteKind.Link) target != null && !targetId.isNullOrBlank() &&
            !(target == TargetKind.World && targetId == ownerId) && !(reverse && mutual)
        else if (kind == NoteKind.Identity) target == TargetKind.Oc && !targetId.isNullOrBlank() &&
            !reverse && !mutual && text.isNotBlank()
        else target == null && targetId == null && !reverse && !mutual &&
            (kind == NoteKind.Alias || text.isNotBlank() || image != null)) &&
        (kind != NoteKind.Template || fields().size in 1..60 && fields().all { it.length <= 80 }) &&
        (eventId == null || since == null) && (sourceId == null) == (sourceHash == null)

    fun starts(events: Map<String, TimelineEvent>) = if (eventId == null) since else events[eventId]?.stamp
    fun inTime(events: Map<String, TimelineEvent>, clock: SliceClock?): Boolean {
        if (eventId != null && eventId !in events) return false
        if (clock == null) return true
        return clock.active(starts(events), until, eventId) &&
            (target != TargetKind.Event || events[targetId]?.let { clock.includes(it.stamp, it.id) } == true)
    }
}

internal fun String.worldHash(): String = MessageDigest.getInstance("SHA-256")
    .digest(toByteArray()).joinToString("") { "%02x".format(it) }

internal fun Article.evidenceHash() = listOf(id, title, body, eventId.orEmpty(), stamp.toString(),
    linkedWorldIds.toString()).joinToString("\u0000").worldHash()

internal enum class WorldIssue { Missing, Source, Interval, Pending, Duplicate, Empty, Overlap, Collision, Era, Causality, Section }

/** Endpoints only. A story link never grants access to the original letter. */
internal data class StoryEdge(val from: String, val to: String)

/** Author-side index. Only explicit references may bring people, articles and events into this root. */
internal class WorldIndex(
    val root: WorldEntry, all: List<WorldEntry>, people: List<Oc>, docs: List<Article>,
    val timeline: Timeline, records: List<WorldNote>, story: Set<StoryEdge> = emptySet(),
) {
    val project = root.projectId
    private val tree = WorldTree(all.filter { it.projectId == project })
    val ids = if (root.id in tree.roots) tree.descendants(listOf(root.id)) else emptySet()
    val entries = all.filter { it.projectId == project && it.id in ids }.associateBy { it.id }
    private val outside = all.filter { it.projectId == project && it.id !in ids }
    private val otherNotes = records.filter { it.projectId == project && it.rootId != root.id }
    val shared = outside.flatMap { it.linkedOcIds }.toSet() +
        otherNotes.filter { it.target == TargetKind.Oc }.mapNotNull { it.targetId }
    private val foreignIds = outside.mapTo(hashSetOf()) { it.id }
    private val foreignEvents = otherNotes.filter { it.confirmed && it.target == TargetKind.Event }.mapNotNull { it.targetId }.toSet() +
        docs.filter { it.projectId == project && it.linkedWorldIds.any(foreignIds::contains) }.mapNotNull { it.eventId }
    fun foreign(e: TimelineEvent) = e.id in foreignEvents || e.overrides.keys.any(foreignIds::contains)
    val cast = people.filter { it.projectId == project }.associateBy { it.id }
    val articles = docs.filter { it.projectId == project && it.linkedWorldIds.none(foreignIds::contains) }.associateBy { it.id }
    val events = timeline.events.filter { timeline.projectId == project }.associateBy { it.id }
    val notes = records.filter { it.projectId == project && it.rootId == root.id }
    private val calendar = SliceClock(timeline.eras, SliceAnchor(Stamp(year = 1)))
    private val hashes = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun issue(n: WorldNote): WorldIssue? {
        if (!n.validShape() || n.projectId != project || n.rootId != root.id || n.ownerId !in ids ||
            when (n.target) {
                TargetKind.World -> n.targetId !in ids
                TargetKind.Article -> n.targetId !in articles
                TargetKind.Oc -> n.targetId !in cast
                TargetKind.Event -> events[n.targetId]?.let(::foreign) != false
                null -> false
            } || n.eventId != null && events[n.eventId]?.let(::foreign) != false) return WorldIssue.Missing
        if (!calendar.valid(n.starts(events), n.until)) return WorldIssue.Interval
        n.sourceId?.let { id ->
            val a = articles[id] ?: return WorldIssue.Source
            if (hashes.getOrPut(id) { a.evidenceHash() } != n.sourceHash) return WorldIssue.Source
        }
        return null
    }
    val valid = notes.filter { issue(it) == null }
    private val duplicates = valid.filter { it.cover }.takeIf { it.size > 1 }.orEmpty()
    val references = valid.flatMap { n ->
        listOfNotNull(n.ownerId, n.targetId, n.eventId, n.sourceId).distinct().map { it to n }
    }.groupBy({ it.first }, { it.second })
    val articleIds = articles.values.filter { it.linkedWorldIds.any(ids::contains) }.map { it.id }.toSet() +
        valid.mapNotNull { it.sourceId } + valid.filter { it.target == TargetKind.Article }.mapNotNull { it.targetId }
    val peopleIds = entries.values.flatMap { it.linkedOcIds }.toSet() +
        valid.filter { it.target == TargetKind.Oc }.mapNotNull { it.targetId }
    val eventIds = valid.mapNotNull { it.eventId }.toSet() +
        valid.filter { it.target == TargetKind.Event }.mapNotNull { it.targetId } +
        articleIds.mapNotNull { articles[it]?.eventId }
    val history = timeline.chronological().filter { event ->
        event.id in events && !foreign(event) && (event.overrides.keys.any(ids::contains) || event.id in eventIds ||
            event.actorIds.any { it in peopleIds && it !in shared } ||
            event.overrides.keys.any { it in peopleIds && it !in shared })
    }

    val causes = if (story.isEmpty()) emptySet() else {
        val visible = history.mapTo(hashSetOf()) { it.id }
        story.filterTo(linkedSetOf()) { it.from in visible && it.to in visible && it.from != it.to }
    }

    fun diagnostics(): List<Pair<WorldIssue, String>> = buildList {
        for (n in notes) {
            val problem = issue(n) ?: WorldIssue.Pending.takeIf { !n.confirmed && n.kind != NoteKind.Template }
            if (problem != null) add(problem to n.id)
        }
        duplicates.forEach { add(WorldIssue.Overlap to it.id) }
        val names = mutableMapOf<String, String>()
        fun index(name: String, id: String) {
            if (name.isBlank()) return
            val other = names.put(name.trim().lowercase(), id)
            if (other != null && other != id) add(WorldIssue.Duplicate to id)
        }
        for (w in entries.values) {
            if (w.title.isBlank() || w.content.isBlank() && w.sections.none { it.body.isNotBlank() })
                add(WorldIssue.Empty to w.id)
            index(w.title, w.id)
            if (!calendar.valid(w.founded, w.ended)) add(WorldIssue.Interval to w.id)
            if (w.linkedOcIds.any { it !in cast }) add(WorldIssue.Missing to w.id)
        }
        valid.filter { it.kind == NoteKind.Alias }.forEach { index(it.label, it.ownerId) }
        for (id in articleIds) {
            val doc = articles[id] ?: continue
            if (doc.eventId != null && doc.eventId !in events) add(WorldIssue.Missing to id)
        }
        val order = timeline.takeIf { it.dayOrders.isNotEmpty() }?.let(::DayIndex)
        val seen = mutableMapOf<Triple<Pair<Long, Int?>, String, String>, String>()
        val sections = entries.mapValues { (_,w) -> w.sections.mapTo(hashSetOf()) { it.key } }
        for (e in events.values) if (foreign(e) && e.overrides.keys.any(ids::contains))
            add(WorldIssue.Collision to e.id)
        for (e in history) {
            if (e.causeIds.any { it !in events } || e.actorIds.any { it !in cast }) add(WorldIssue.Missing to e.id)
            val time = calendar.key(e.stamp)
            if (time == null) { add(WorldIssue.Era to e.id); continue }
            if (e.causeIds.any { id -> id == e.id || StoryEdge(id, e.id) !in causes &&
                    events[id]?.let { calendar.key(it.stamp) }?.let { it > time } == true })
                add(WorldIssue.Causality to e.id)
            for ((id, changes) in e.overrides) if (id in ids) for ((field, value) in changes) {
                if (field.startsWith(WorldSection.PREFIX) && field !in sections.getValue(id)) add(WorldIssue.Section to e.id)
                val old = seen.put(Triple(time to order?.rank(e.id), id, field), value)
                if (old != null && old != value) add(WorldIssue.Collision to id)
            }
        }
        val groups = valid.filter { it.confirmed && it.kind in setOf(NoteKind.Fact, NoteKind.Rule, NoteKind.Identity) }
            .groupBy { if (it.kind == NoteKind.Identity) Triple(root.id, it.kind, it.targetId!!) else Triple(it.ownerId, it.kind, it.label.trim().lowercase()) }
        for (group in groups.values) {
            var end = Long.MIN_VALUE
            var value: String? = null
            for (n in group.sortedBy { it.starts(events)?.let(calendar::key) ?: Long.MIN_VALUE }) {
                val start = n.starts(events)?.let(calendar::key) ?: Long.MIN_VALUE
                val until = n.until?.let(calendar::key) ?: Long.MAX_VALUE
                if (start < end && (value != n.text || n.kind == NoteKind.Identity)) add(WorldIssue.Overlap to n.id)
                if (until > end) { end = until; value = n.text }
            }
        }
    }.distinct()
}
