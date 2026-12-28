package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.Serializable

/** A narrative edge with an author-supplied message. Resolving a state never follows this edge. */
@Serializable internal data class StoryCause(val id: String, val from: Focus, val to: Focus, val text: String) {
    fun current(book: ProjectLines, main: Timeline): Boolean {
        if (!from.current(book, main) || !to.current(book, main)) return false
        if (from.line != to.line) return true
        return book.line(from.line).axis(main).laterThan(from.event, to.event)
    }
}

private fun Timeline.laterThan(source: TimelineEvent, target: TimelineEvent): Boolean {
    val sent = source.stamp.reignRange(eras) ?: return false
    val received = target.stamp.reignRange(eras) ?: return false
    if (!sent.overlaps(received)) return sent.from >= received.until
    if (source.stamp.day == 0 || target.stamp.day == 0) return false
    val order = DayIndex(this)
    return (order.rank(source.id) ?: return false) > (order.rank(target.id) ?: return false)
}

internal fun ProjectLines.connectCause(mainAxis: Timeline, from: Focus, to: Focus, text: String): ProjectLines {
    val cause = StoryCause(newId(), from, to, text)
    require(from.line == selected && cause.current(this, mainAxis))
    return copy(studio = studio.copy(causes = studio.causes + cause)).checked(projectId)
}

internal fun ProjectLines.removeCause(cause: StoryCause): ProjectLines {
    require(cause in studio.causes && (cause.from.line == selected || cause.to.line == selected))
    return copy(studio = studio.copy(causes = studio.causes - cause)).checked(projectId)
}

/** The original archive can only use the two IDs of a verified, local link. Never copy its text. */
internal fun ProjectLines.mainCauses(axis: Timeline): Set<StoryEdge> {
    if (axis.projectId != projectId || active != main || main.clips.isNotEmpty()) return emptySet()
    val local = studio.causes.filter { it.from.line == selected && it.to.line == selected }
    if (local.isEmpty()) return emptySet()
    val events = axis.events.associateBy { it.id }
    return local.mapNotNullTo(linkedSetOf()) { edge ->
        val sent = edge.from.event
        val received = edge.to.event
        if (events[sent.id] == sent && events[received.id] == received && axis.laterThan(sent, received))
            StoryEdge(sent.id, received.id) else null
    }
}
