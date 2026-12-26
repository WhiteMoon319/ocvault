package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable
import com.whitemoon319.ocvault.data.roleplay.SliceClock

/** Full snapshots, not patches. A blank impression on one side never borrows the other side. */
@Serializable
data class RelationPhase(
    val id: String = newId(),
    val name: String = "",
    val since: Stamp? = null,
    val eventId: String? = null,
    val fromAddress: String = "",
    val toAddress: String = "",
    val fromView: String = "",
    val toView: String = "",
)

internal enum class BondIssue { Missing, Reversed, Outside, Collision, Invalid }
internal data class PhasePoint(val phase: RelationPhase, val date: Stamp?, val key: Long?)

/** One index per timeline. A missing/ambiguous source must not turn into an open boundary. */
internal class BondIndex(private val eras: List<Era>, events: List<TimelineEvent>, private val fullAxis: Timeline? = null) {
    constructor(axis: Timeline) : this(axis.eras, axis.events, axis)
    private val order by lazy { fullAxis?.takeIf { it.dayOrders.isNotEmpty() }?.let(::DayIndex) }
    fun rank(id: String?) = order?.rank(id)

    // Compare event groups only when both boundaries are explicit and confirmed. Otherwise
    // preserve the existing whole-date tests for open intervals and colliding phases.
    private fun compare(a: Long, first: String?, b: Long, second: String?): Int {
        if (a != b) return a.compareTo(b)
        val left = rank(first) ?: return 0
        return left.compareTo(rank(second) ?: return 0)
    }
    private val sources = events.groupBy { it.id }.mapValues { it.value.singleOrNull() }
    fun key(date: Stamp?): Long? = date?.takeIf { it.reignRange(eras) != null }?.let { TimelineMath.orderKey(eras, it) }
    fun source(id: String?) = sources[id]
    // A blank era points at the current first era. Preserve its identity for date confirmations.
    fun resolvedStamp(stamp: Stamp): Stamp? {
        val id = stamp.eraId.ifEmpty { eras.firstOrNull()?.id ?: return null }
        if (id.isBlank() || eras.count { it.id == id } != 1) return null
        return stamp.copy(eraId = id)
    }
    fun date(id: String?, manual: Stamp?) = if (id == null) manual else source(id)?.stamp
    fun span(r: Relation): TimelineMath.RelationSpan {
        val start = date(r.startEventId, r.since)
        val end = date(r.endEventId, r.until)
        return TimelineMath.RelationSpan(start, end,
            source(r.startEventId)?.title?.takeIf { it.isNotBlank() },
            source(r.endEventId)?.title?.takeIf { it.isNotBlank() },
            (r.startEventId != null || r.since != null) && key(start) == null,
            (r.endEventId != null || r.until != null) && key(end) == null)
    }

    fun history(r: Relation): BondHistory {
        val span = span(r)
        val start = key(span.since)
        val end = key(span.until)
        val points = r.phases.map {
            val stamp = date(it.eventId, it.since)
            PhasePoint(it, stamp, key(stamp))
        }.sortedWith(compareBy({ it.key ?: Long.MAX_VALUE }, { rank(it.phase.eventId) ?: -1 }))
        val issue = when {
            span.staleStart || span.staleEnd -> BondIssue.Missing
            start != null && end != null && compare(start, r.startEventId, end, r.endEventId) >= 0 -> BondIssue.Reversed
            r.phases.any { it.id.isBlank() || it.name.isBlank() || (it.since != null && it.eventId != null) } ||
                r.phases.distinctBy { it.id }.size != r.phases.size -> BondIssue.Invalid
            points.any { it.key == null } -> BondIssue.Missing
            points.any { p -> p.key != null && (
                start != null && compare(p.key, p.phase.eventId, start, r.startEventId) < 0 ||
                end != null && compare(p.key, p.phase.eventId, end, r.endEventId) >= 0) } -> BondIssue.Outside
            points.zipWithNext().any { (a, b) -> a.key != null && b.key != null &&
                compare(a.key, a.phase.eventId, b.key, b.phase.eventId) == 0 } -> BondIssue.Collision
            else -> null
        }
        return BondHistory(r, span, points, issue, start, end)
    }
}

internal class BondHistory(
    val base: Relation, val span: TimelineMath.RelationSpan, val points: List<PhasePoint>, val issue: BondIssue?,
    private val start: Long?, private val end: Long?,
) {
    fun at(clock: SliceClock): Relation? {
        val key = clock.cutoff ?: return null
        if (issue != null || span.since?.let { !clock.includes(it, base.startEventId) } == true ||
            span.until?.let { clock.includes(it, base.endEventId) || base.endEventId == null && clock.uncertain(it) } == true)
            return null
        val point = points.lastOrNull { it.key != null && it.key <= key && it.date != null &&
            clock.includes(it.date, it.phase.eventId) }
        if (points.any { it.phase.eventId == null && clock.uncertain(it.date) }) return null
        return phase(point?.phase)
    }

    private fun phase(p: RelationPhase?): Relation {
        if (p == null) return base
        return base.withTypes(listOf(p.name)).copy(fromAddress = p.fromAddress, toAddress = p.toAddress,
            fromView = p.fromView, toView = p.toView)
    }

    /** Same whole-moment boundary for the graph, author view and character casting. */
    fun at(key: Long, before: Boolean = false): Relation? {
        fun included(k: Long) = k < key || (!before && k == key)
        if (issue != null || start != null && !included(start) || end != null && included(end)) return null
        return phase(points.lastOrNull { it.key != null && included(it.key) }?.phase)
    }
}

internal fun Relation.hasBoundary(eventId: String) =
    startEventId == eventId || endEventId == eventId || phases.any { it.eventId == eventId }

internal fun Relation.connects(a: String, b: String) = a != b &&
    (fromId == a && toId == b || fromId == b && toId == a)

@Serializable
enum class ChangeKind { Start, Phase, End }
internal data class BondChange(
    val relationId: String, val kind: ChangeKind, val name: String, val issue: BondIssue?,
    val phaseId: String? = null,
) {
    val slot get() = ChangeSlot(kind, phaseId)
}
internal data class Encounter(
    val id: String, val date: Stamp?, val event: TimelineEvent?, val together: Boolean,
    val changes: List<BondChange>, val chapters: List<Article>, val missing: Boolean,
)

/** Join by stable event ID only. An unrelated letter on the same day is not a meeting. */
internal class PairChronicle(axis: Timeline, a: String, b: String, relations: List<Relation>, articles: List<Article>) {
    val index = BondIndex(axis)
    val bonds = relations.filter { it.projectId == axis.projectId && it.connects(a, b) }
        .sortedBy { it.id }.map(index::history)
    val entries: List<Encounter>

    init {
        val rows = linkedMapOf<String, Encounter>()
        val changes = mutableMapOf<String, MutableList<BondChange>>()
        val chapters = mutableMapOf<String, MutableList<Article>>()
        fun eventRow(id: String): String {
            val key = "event:$id"
            rows.getOrPut(key) {
                val event = index.source(id)
                Encounter(key, event?.stamp, event, event != null && a in event.actorIds && b in event.actorIds,
                    emptyList(), emptyList(), index.key(event?.stamp) == null)
            }
            return key
        }
        for (event in axis.events) if (a != b && a in event.actorIds && b in event.actorIds) eventRow(event.id)
        for (bond in bonds) {
            val r = bond.base
            fun add(kind: ChangeKind, id: String?, date: Stamp?, name: String, suffix: String = "") {
                if (id == null && date == null && kind != ChangeKind.Phase) return
                val key = if (id != null) eventRow(id) else "${kind}:${r.id}:$suffix".also {
                    rows[it] = Encounter(it, date, null, false, emptyList(), emptyList(), index.key(date) == null)
                }
                val phaseId = suffix.takeIf { kind == ChangeKind.Phase }
                changes.getOrPut(key) { mutableListOf() }.add(BondChange(r.id, kind, name, bond.issue, phaseId))
            }
            add(ChangeKind.Start, r.startEventId, r.since, r.type)
            for ((p, date) in bond.points) add(ChangeKind.Phase, p.eventId, date, p.name, p.id)
            add(ChangeKind.End, r.endEventId, r.until, r.type)
        }
        // Establish the event set before collecting chapters: a chapter naming both
        // people may introduce an event even when it is read last.
        val candidates = articles.filter { a != b && it.projectId == axis.projectId }
        fun Article.linksPair() = a in linkedOcIds && b in linkedOcIds
        for (article in candidates) {
            if (article.linksPair()) article.eventId?.let(::eventRow)
        }
        for (article in candidates) {
            val id = article.eventId
            val key = when {
                id != null -> "event:$id".takeIf { it in rows } ?: continue
                !article.linksPair() -> continue
                else -> "chapter:${article.id}".also {
                    rows[it] = Encounter(it, article.stamp, null, false, emptyList(), emptyList(),
                        article.stamp != null && index.key(article.stamp) == null)
                }
            }
            chapters.getOrPut(key) { mutableListOf() }.add(article)
        }
        entries = rows.values.map { row ->
            row.copy(changes = changes[row.id].orEmpty(), chapters = chapters[row.id].orEmpty().sortedBy { it.id })
        }.sortedWith(compareBy({ index.key(it.date) ?: Long.MAX_VALUE }, { index.rank(it.event?.id) ?: -1 }, { it.id }))
    }
}

/** Do not silently move a staged change while its editor is open. Unrelated events may change. */
internal fun Relation.sourcesUnchanged(shown: Timeline, live: Timeline): Boolean {
    if (projectId != shown.projectId || projectId != live.projectId || shown.eras != live.eras) return false
    val references = (listOfNotNull(startEventId, endEventId) + phases.mapNotNull { it.eventId }).toSet()
    if (references.isEmpty()) return true
    val a = BondIndex(shown)
    val b = BondIndex(live)
    return references.all { a.source(it)?.stamp == b.source(it)?.stamp }
}

/** The actual links an author saw when confirming an event move or deletion. */
internal data class EventLinks(
    val relations: Map<String, Relation>,
    val reigns: Map<String, List<ReignPeriod>>,
) {
    companion object {
        fun forEvent(pid: String, eventId: String, relations: List<Relation>, tables: List<CountryReigns>) = EventLinks(
            relations.filter { it.projectId == pid && it.hasBoundary(eventId) }.associateBy { it.id },
            tables.filter { it.projectId == pid }.associate { table ->
                table.id to table.periods.filter { it.sourceId == eventId }
            }.filterValues { it.isNotEmpty() },
        )
    }
}

/** Only reject new damage: unrelated old errors must not block a repair. Deletions are explicit. */
internal fun invalidatedBonds(
    eras: List<Era>, events: List<TimelineEvent>, id: String, stamp: Stamp, relations: Collection<Relation>,
): Map<String, BondIssue> {
    val linked = relations.filter { it.hasBoundary(id) }
    if (linked.isEmpty() || events.singleOrNull { it.id == id }?.stamp == stamp) return emptyMap()
    val before = BondIndex(eras, events)
    val after = BondIndex(eras, events.map { if (it.id == id) it.copy(stamp = stamp) else it })
    return buildMap {
        for (r in linked) if (before.history(r).issue == null) {
            after.history(r).issue?.let { put(r.id, it) }
        }
    }
}

/** Author search only. Never aggregate both viewpoints for casting. */
internal fun Relation.matchedDetail(query: String): String? {
    if (query.isBlank()) return null
    fun match(vararg values: String) = values.firstOrNull { it.contains(query, ignoreCase = true) }
    match(fromAddress, toAddress, fromView, toView)?.let { return it }
    for (p in phases) match(p.name, p.fromAddress, p.toAddress, p.fromView, p.toView)?.let { return it }
    return null
}
