package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Author-side dates and labels. Never carry galleries, play grants, article text or chat into a fork. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class HistoryFacts(
    val people: List<Oc>, val worlds: List<WorldEntry>, val relations: List<Relation>,
    val reigns: List<CountryReigns>, val notes: List<KnowledgeNote>,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val chapters: List<ChapterLink> = emptyList(),
) {
    fun checked(pid: String): HistoryFacts {
        val ids = people.map { it.id } + worlds.map { it.id } + relations.map { it.id } + notes.map { it.id } + reigns.map { it.id }
        require(ids.none(String::isBlank) && ids.size == ids.toSet().size)
        require(chapters.all { it.id.isNotBlank() && it.event.isNotBlank() })
        require(people.all { it.projectId == pid && it.fields.isEmpty() && it.gallery.isEmpty() && it.avatar.isEmpty() && it.playVisibility.isEmpty() })
        require(worlds.all { it.projectId == pid && it.content.isEmpty() && it.sections.isEmpty() })
        require(relations.all { it.projectId == pid && it.dialogueLinks.isEmpty() })
        require(notes.all { it.projectId == pid } && reigns.all { it.projectId == pid && it.validIdentity() })
        return this
    }

    /** Boundaries outside this prefix remain entirely on the parent. Earlier phases are still
     * available for a later fork inside the prefix. A clipped dependency never widens a span. */
    fun through(axis: Timeline, cut: TimeAnchor): HistoryFacts {
        val clock = SliceClock(axis, SliceAnchor(cut.stamp, cut.before, cut.occurrenceId))
        require(clock.cutoff != null && cut.history.projectId == axis.projectId)
        val index = BondIndex(axis)
        val rows = axis.events.associateBy { it.id }
        val cast = people.filter { clock.valid(it.birth, it.death) && !clock.uncertain(it.death) && it.birth?.let(clock::includes) != false }.map { oc ->
            oc.copy(death = oc.death?.takeIf(clock::includes))
        }
        val world = worlds.filter { clock.valid(it.founded, it.ended) && !clock.uncertain(it.ended) && it.founded?.let(clock::includes) != false }.map { w ->
            w.copy(ended = w.ended?.takeIf(clock::includes))
        }
        val bonds = relations.mapNotNull { edge ->
            val history = index.history(edge)
            if (history.issue != null || edge.endEventId == null && clock.uncertain(history.span.until) ||
                history.points.any { it.phase.eventId == null && clock.uncertain(it.date) } || history.span.since?.let { clock.includes(it, edge.startEventId) } == false)
                return@mapNotNull null
            val ended = history.span.until?.let { clock.includes(it, edge.endEventId) } == true
            edge.copy(until = edge.until.takeIf { ended }, endEventId = edge.endEventId.takeIf { ended },
                phases = history.points.filter { it.date?.let { d -> clock.includes(d, it.phase.eventId) } == true }.map { it.phase })
        }
        val dates = reigns.map { table ->
            table.copy(periods = table.periods.filter { p ->
                !p.draft && !p.sourceChanged(rows, axis.eras) && clock.includes(p.start, p.sourceId)
            }.map { it.copy(until = it.until?.takeIf(clock::includes)) }, updatedAt = 0)
        }.filter { it.periods.isNotEmpty() }
        val known = notes.filter { !clock.uncertain(it.fact.until) && it.fact.validFor(axis) && clock.includes(it.fact.from, it.fact.startEvent(index)) }
        // An explicit knowledge expiry remains binding even when the new run outlives its origin.
        val links = chapters.filter { link -> rows[link.event]?.let { clock.includes(it.stamp, it.id) } == true }
        return HistoryFacts(cast, world, bonds, dates, known, links).checked(axis.projectId)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        val kinds = listOf(Kind.Oc, Kind.World, Kind.Relation, Kind.CountryReigns, Kind.Knowledge, Kind.Article).map { it.wire }
        fun read(axis: Timeline, rows: List<ItemEntity>, conflicts: Set<String>): HistoryFacts {
            val pid = axis.projectId
            val owned = rows.filter { !it.deleted && it.kind in kinds &&
                json.parseToJsonElement(it.payload).jsonObject["projectId"]?.jsonPrimitive?.content == pid }
            if (owned.any { it.id in conflicts }) throw TrialConflict()
            fun <T> records(kind: Kind, decode: (String) -> T) = owned.filter { it.kind == kind.wire }.sortedBy { it.id }.map { decode(it.payload) }
            val links = ChapterTimeline(axis).byEvent(records(Kind.Article) { json.decodeFromString<Article>(it) })
            return HistoryFacts(
                records(Kind.Oc) { json.decodeFromString<Oc>(it).copy(avatar = "", gallery = emptyList(), fields = emptyList(),
                    playVisibility = emptyMap(), tags = emptyList(), createdAt = 0, updatedAt = 0) },
                records(Kind.World) { json.decodeFromString<WorldEntry>(it).copy(content = "", sections = emptyList(), updatedAt = 0) },
                records(Kind.Relation) { json.decodeFromString<Relation>(it).copy(dialogueLinks = emptyList(), note = "", updatedAt = 0) },
                records(Kind.CountryReigns) { json.decodeFromString<CountryReigns>(it) },
                records(Kind.Knowledge) { json.decodeFromString<KnowledgeNote>(it) },
                links.flatMap { (event, chapters) -> chapters.map { ChapterLink(it.id, event, it.title) } },
            ).checked(pid)
        }
    }
}

@Serializable
internal data class ChapterLink(val id: String, val event: String, val title: String)

internal data class LocalHistory(val anchor: TimeAnchor, val events: List<TimelineEvent>, val facts: HistoryFacts,
    val chapters: Set<String>, val origins: Map<String, Map<String, TimelineEvent>>,
    val holdings: Map<String,List<Holding>> = emptyMap())

/** Resolve exactly one history and run. Projected scenes are never used as field changes. */
internal fun ProjectLines.resolveAt(mainAxis: Timeline, anchor: TimeAnchor, live: HistoryFacts? = null, node: Int = studio.end): LocalHistory {
    require(mainAxis.projectId == projectId && anchor.history == active.history)
    val axis = active.axis(mainAxis)
    val clock = SliceClock(axis, SliceAnchor(anchor.stamp, anchor.before, anchor.occurrenceId))
    require(clock.cutoff != null)
    val source = if (active == main) requireNotNull(live).checked(projectId) else active.localFacts()
        ?: HistoryFacts(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    val frozen = source.through(axis, anchor)
    val events = axis.chronological().filter { clock.includes(it.stamp, it.id) }
    val windows = visitWindows(active.id,mainAxis,events,node)
    val presentVisits = windows.map { it.arrival }
    val visitors = presentVisits.map { op ->
        val snapshot = requireNotNull(op.arrival)
        Oc(op.guestId,projectId,snapshot.publicName,role=snapshot.socialRole,createdAt=0,updatedAt=0)
    }
    val present = frozen.people.filter { clock.active(it.birth, it.death) }
    val cast = active.castAt(present,events) + visitors
    val ids = cast.mapTo(hashSetOf()) { it.id }
    val index = BondIndex(axis)
    val bonds = frozen.relations.filter { it.fromId in ids && it.toId in ids }.mapNotNull { index.history(it).at(clock) }
    val changes = mutableMapOf<String, MutableMap<String, String>>()
    val origins = mutableMapOf<String, MutableMap<String, TimelineEvent>>()
    for (event in events) for ((id, updates) in event.overrides) {
        changes.getOrPut(id) { mutableMapOf() }.putAll(updates)
        val fields = origins.getOrPut(id) { mutableMapOf() }
        for (key in updates.keys) fields[key] = event
    }
    val worlds = frozen.worlds.filter { clock.active(it.founded, it.ended) }.map { world ->
        TimelineMath.applyOverrides(world, changes[world.id].orEmpty())
    }
    val facts = frozen.copy(people = cast, worlds = worlds, relations = bonds,
        notes = frozen.notes.filter { it.ocId in ids && clock.active(it.fact.from, it.fact.until, it.fact.startEvent(index)) })
    val visible = events.associateBy { it.id }
    val chapters = frozen.chapters.mapTo(linkedSetOf()) { it.id }
    studio.scenes.asSequence().filter { it.at.line == selected && visible[it.at.event.id] == it.at.event }
        .mapTo(chapters) { it.article }
    val claims = if (studio.acts.none { it.arrival != null } || staleActs(mainAxis).any { it.node <= node }) emptyMap() else {
        val bodies = presentVisits.associate { it.guestId to it.bodyAtDestination(this) }
        val current = studio.replay(this,node)
        val cutoffs = windows.associate { it.arrival.guestId to it.beforeDeparture }
        val frames = mutableMapOf<Int,CastFrame>()
        ids.associateWith { id ->
            val body = bodies[id] ?: BodyRef(active.history,id)
            val frame = cutoffs[id]?.let { stop ->
                frames.getOrPut(stop) { studio.copy(acts=studio.acts.take(stop)).replay(this,node) }
            } ?: current
            if (frame.location(body) != active.history) emptyList() else frame.holdings(body).filter { held ->
                held.at.line != selected || held.at.event in events
            }
        }.filterValues { it.isNotEmpty() }
    }
    return LocalHistory(anchor, events, withConsequences(mainAxis, events, facts), chapters, origins,claims)
}

internal fun ProjectLines.anchorAt(mainAxis: Timeline, event: TimelineEvent?, before: Boolean): TimeAnchor? {
    val axis = active.axis(mainAxis)
    if (event == null) {
        if (axis.events.isNotEmpty()) return null
        return active.base?.cut?.copy(history = active.history, occurrenceId = null)
    }
    return axis.cutAt(event, before)?.copy(history = active.history)
}

/** Old books can show the labels actually stored at the cut, never live replacement names. */
internal fun ProjectLine.castBase(live: List<Oc>): List<Oc> = when {
    base == null -> live.filter { it.projectId == history.projectId }
    base.facts != null -> base.facts.people
    else -> base.people.map { (id, label) -> Oc(id, history.projectId, label.name, role = label.role, createdAt = 0, updatedAt = 0) }
}

internal fun ProjectLine.namesAt(main: Timeline, event: TimelineEvent, live: List<Oc>): Map<String, String> {
    val axis = axis(main)
    val at = axis.cutAt(event, false) ?: return emptyMap()
    val clock = SliceClock(axis, SliceAnchor(at.stamp, false, at.occurrenceId))
    val people = castBase(live).filter { clock.active(it.birth, it.death) }
    return castAt(people, axis.chronological().filter { clock.includes(it.stamp, it.id) })
        .associate { it.id to it.name.ifBlank { it.id.take(8) } }
}

internal fun ProjectLine.castAt(present: List<Oc>, events: List<TimelineEvent>): List<Oc> {
    val boundaries = base?.carries.orEmpty()
    val kept = round?.kept.orEmpty()
    if (boundaries.isEmpty() && kept.isEmpty()) return TimelineMath.castThrough(present, events)
    val steps = if (kept.isEmpty()) boundaries else boundaries +
        IdentityBoundary(requireNotNull(base).past.events.lastOrNull()?.id, kept)
    val byEvent = steps.groupBy { it.after }
    var people = present
    var start = 0
    fun applyAt(key: String?, end: Int) {
        val rows = byEvent[key] ?: return
        people = TimelineMath.castThrough(people, events.subList(start, end))
        val fields = rows.flatMap { it.fields }.groupBy { it.person }
        people = people.map { oc ->
            val values = fields[oc.id] ?: return@map oc
            TimelineMath.applyOverrides(oc, values.associate { it.key to it.value })
        }
        start = end
    }
    applyAt(null, 0)
    events.forEachIndexed { index, event -> applyAt(event.id, index + 1) }
    return TimelineMath.castThrough(people, events.subList(start, events.size))
}
