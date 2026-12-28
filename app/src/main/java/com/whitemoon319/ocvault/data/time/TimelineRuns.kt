package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

@Serializable
internal data class RoundStart(
    val parent: String, val number: Int, val trigger: TimelineEvent,
    val memories: Map<String, String>, val looping: Boolean, val exitRule: String, val exited: Boolean = false,
)

@Serializable
internal data class CutPiece(val id: String, val events: List<TimelineEvent>, val references: List<String>)

internal fun Timeline.excluding(ids: Set<String>): Timeline {
    if (ids.isEmpty()) return this
    return copy(events = events.filterNot { it.id in ids }.map { e ->
        if (e.duration?.endEventId in ids) e.copy(duration = EventDuration()) else e
    }, dayOrders = dayOrders.mapNotNull { order ->
        val groups = order.groups.map { it - ids }.filter { it.isNotEmpty() }
        if (groups.isEmpty()) null else order.copy(groups = groups)
    }, dateRevisions = emptyList())
}

internal fun ProjectLines.line(id: String) = lines.single { it.id == id }
internal fun ProjectLines.byHistory(history: HistoryRef) = lines.single { it.history == history }
internal fun ProjectLines.latest() = lines.groupBy { it.history.trackId }.values.map { it.last() }
internal fun ProjectLines.at(id: String) = copy(selected = line(id).id)

internal fun ProjectLines.parallel(axis: Timeline, name: String): ProjectLines {
    require(axis.projectId == projectId && accepts(name))
    val root = main.history
    val start = TimeAnchor(root, Stamp(axis.eras.first().id, 1), before = true)
    val line = ProjectLine(root.copy(trackId = newId()), name.trim(),
        ForkBase(start, Timeline(projectId, axis.eras, updatedAt = 0), emptyMap()), independent = true)
    return copy(lines = lines + line, selected = line.id).checked(projectId)
}

/** A reset takes an immutable prefix, never the other lines' current clocks or future facts. */
internal fun ProjectLines.rewind(mainAxis: Timeline, start: TimelineEvent, trigger: TimelineEvent,
    before: Boolean, memories: Map<String, String>, repeat: Boolean, rule: String): ProjectLines {
    val axis = active.axis(mainAxis)
    val cut = requireNotNull(axis.cutAt(start, before))
    val ordered = axis.chronological()
    require(trigger in ordered && ordered.indexOf(start) <= ordered.indexOf(trigger))
    val prefix = requireNotNull(MainlineRead.Ready(axis, null, emptyList(), emptySet()).frozenPast(cut))
    require(trigger !in prefix.events && prefix.events.none { it.id == trigger.id })
    require(rule.length <= 300)
    val index = lines.count { it.history.trackId == active.history.trackId } + 1
    val history = active.history.copy(runId = newId())
    val next = ProjectLine(history, active.name, ForkBase(cut.copy(history = active.history),
        prefix.copy(pendingEvents = emptyList()), emptyMap()), start.title,
        round = RoundStart(selected, index, trigger, memories, repeat, rule.trim()))
    val now = studio.tick(selected)
    val updated = studio.beginRun(next, now)
    return copy(lines = lines + next, selected = next.id, studio = updated).checked(projectId)
}

internal fun ProjectLines.exitLoop(): ProjectLines {
    val state = requireNotNull(active.round)
    require(state.looping && !state.exited)
    return edit(active.copy(round = state.copy(exited = true)))
}
