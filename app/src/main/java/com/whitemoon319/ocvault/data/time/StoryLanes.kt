package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*

internal fun String.validLaneName() = length in 1..32 && trim() == this && validStoryText() && none(Char::isISOControl)
internal fun ProjectLines.lanesHere() = studio.lanes.filter { it.history == active.history }
internal fun ProjectLines.canNameLane(label: String) = label.trim().validLaneName() &&
    lanesHere().none { it.label.equals(label.trim(), ignoreCase = true) }

internal fun ProjectLines.addLane(label: String): ProjectLines {
    require(canNameLane(label))
    val lane = StoryLane(newId(), active.history, emptyList(), label.trim())
    return copy(studio = studio.copy(lanes = studio.lanes + lane)).checked(projectId)
}

internal fun ProjectLines.removeLane(lane: StoryLane): ProjectLines {
    require(lane in lanesHere())
    return copy(studio = studio.copy(lanes = studio.lanes - lane)).checked(projectId)
}

/** A stale/missing link can be detached, but only a visible event can be attached. */
internal fun ProjectLines.linkLane(mainAxis: Timeline, lane: StoryLane, id: String, attach: Boolean): ProjectLines {
    require(lane in lanesHere() && mainAxis.projectId == projectId)
    val old = lane.occurrenceIds
    if (attach) require(id !in old && active.axis(mainAxis).events.any { it.id == id }) else require(id in old)
    val next = lane.copy(occurrenceIds = if (attach) old + id else old - id)
    return copy(studio = studio.copy(lanes = studio.lanes.map { if (it == lane) next else it })).checked(projectId)
}

/** Apply filters to the ordered display list only. State, clock and references use the full axis. */
internal fun ProjectLines.laneEvents(mainAxis: Timeline, visible: Set<String>): List<TimelineEvent> {
    val events = active.axis(mainAxis).chronological()
    if (visible.isEmpty()) return events
    val lanes = lanesHere().filter { it.id in visible }
    require(lanes.size == visible.size)
    val ids = lanes.flatMapTo(hashSetOf()) { it.occurrenceIds }
    return events.filter { it.id in ids }
}
