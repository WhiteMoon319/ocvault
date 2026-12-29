package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.roleplay.SliceResult
import kotlinx.serialization.Serializable

/** Only values already effective at the cut. No future death, dissolution, expiry or private archive. */
@Serializable
internal data class PersonAtCut(
    val name: String, val role: String, val age: Int?, val bonds: List<String>,
    val countries: Map<String, String>, val knowledge: List<String>, val chapters: List<String>,
)

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class ForkBase(val cut: TimeAnchor, val past: Timeline, val people: Map<String, PersonAtCut>,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val sourceId: String? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val facts: HistoryFacts? = null,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val carries: List<IdentityBoundary> = emptyList())

/** Null means a reset before the first event. Keep the effective position, not just the final
 * identity, so looking back before the reset still gives the earlier name and role. */
@Serializable internal data class IdentityBoundary(val after: String?, val fields: List<CarriedField>)

internal fun ProjectLine.freezeIdentities(past: Timeline): List<IdentityBoundary> {
    val inherited = base?.carries.orEmpty()
    val kept = round?.kept.orEmpty()
    if (inherited.isEmpty() && kept.isEmpty()) return emptyList()
    val visible = past.events.mapTo(hashSetOf()) { it.id }
    val result = inherited.filter { it.after == null || it.after in visible }
    if (kept.isEmpty()) return result
    val prefix = requireNotNull(base).past.events
    if (prefix.any { it.id !in visible }) return result
    return result + IdentityBoundary(prefix.lastOrNull()?.id, kept)
}

/** Freeze a confirmed prefix, including complete simultaneous groups. The original IDs stay local
 * to their new history. Drafts remain drafts. An unresolved cause or endpoint blocks the operation. */
internal fun MainlineRead.Ready.freeze(cut: TimeAnchor, cast: List<String>): ForkBase? {
    if (cast.isEmpty() || cast.distinct().size != cast.size) return null
    val past = frozenPast(cut) ?: return null
    val people = cast.associateWith { id -> personAt(id, cut) ?: return null }
    return ForkBase(cut, past, people)
}

internal fun MainlineRead.Ready.personAt(id: String, cut: TimeAnchor): PersonAtCut? {
    val state = (resolve(id, cut) as? SliceResult.Ready)?.value ?: return null
    if (state.incomplete) return null
    return PersonAtCut(state.name, state.role, state.age, state.relations.map { it.id },
        state.worlds.associate { it.id to it.title }, state.known.map { it.text }, state.articleTitles)
}

/** The event history is usable even for projects without any characters. */
internal fun MainlineRead.Ready.frozenPast(cut: TimeAnchor): Timeline? {
    if (cut.history != history) return null
    val clock = SliceClock(axis, SliceAnchor(cut.stamp, cut.before, cut.occurrenceId))
    if (clock.cutoff == null) return null
    val events = axis.chronological().filter { clock.includes(it.stamp, it.id) }
    val ids = events.mapTo(mutableSetOf()) { it.id }
    val periods = DurationIndex(axis.eras, axis.events)
    fun bounds(value: EventOrder) = EventOrder(value.afterId?.takeIf(ids::contains), value.beforeId?.takeIf(ids::contains))
    val frozen = events.map { event ->
        if (event.causeIds.any { it !in ids }) return null
        val span = event.duration?.let { duration ->
            val period = periods.period(event) ?: return null
            if (period.issue != null) return null
            when {
                duration.endEventId != null && duration.endEventId !in ids -> EventDuration()
                duration.until != null && !clock.includes(duration.until) -> EventDuration()
                else -> duration
            }
        }
        event.copy(duration = span, orderBounds = event.orderBounds?.let(::bounds))
    }
    val orders = axis.dayOrders.mapNotNull { order ->
        val groups = order.groups.filter { group -> group.any(ids::contains) }
        if (groups.isEmpty()) null else order.copy(groups = groups)
    }
    return axis.copy(events = frozen, dayOrders = orders, dateRevisions = emptyList(),
        pendingEvents = axis.pendingEvents.map { it.copy(order = bounds(it.order)) })
}
