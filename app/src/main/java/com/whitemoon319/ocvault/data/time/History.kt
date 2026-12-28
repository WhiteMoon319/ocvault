package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor

/** Always qualify a run with its project and track. The two legacy names are local to each project. */
@kotlinx.serialization.Serializable
internal data class HistoryRef(val projectId: String, val trackId: String, val runId: String) {
    init { require(projectId.isNotBlank() && trackId.isNotBlank() && runId.isNotBlank()) }

    companion object {
        fun main(projectId: String) = HistoryRef(projectId, "mainline", "initial_run")
    }
}

/** The calendar's precision is independent of any relative clock used for parallel scenes. */
@kotlinx.serialization.Serializable
internal data class TimeAnchor(
    val history: HistoryRef, val stamp: Stamp, val before: Boolean = false, val occurrenceId: String? = null,
) {
    companion object {
        fun legacy(projectId: String, anchor: SliceAnchor) =
            TimeAnchor(HistoryRef.main(projectId), anchor.stamp, anchor.before, anchor.eventId)
    }
}

internal data class OccurrenceRef(val history: HistoryRef, val id: String) {
    init { require(id.isNotBlank()) }
}

/** A lane is an index into existing occurrences. Several lanes can refer to the same event. */
@kotlinx.serialization.Serializable
internal data class StoryLane(val id: String, val history: HistoryRef, val occurrenceIds: List<String>, val label: String = id)

internal fun Iterable<StoryLane>.occurrences(projectId: String): Set<OccurrenceRef> = buildSet {
    for (lane in this@occurrences) {
        require(lane.history.projectId == projectId)
        for (id in lane.occurrenceIds) add(OccurrenceRef(lane.history, id))
    }
}
