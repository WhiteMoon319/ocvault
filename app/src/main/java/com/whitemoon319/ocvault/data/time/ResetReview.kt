package com.whitemoon319.ocvault.data.time

/** Compare the current and proposed sides separately. The author must resolve any crossing before
 * choosing a new run. Wounds, witnessed events and unfinished exchanges are never carried implicitly. */
internal data class ResetReview(
    val history: HistoryRef, val now: Long, val rewindTo: Long,
    val current: Map<BodyRef, BodyState>, val earlier: Map<BodyRef, BodyState>,
    val presentCrossings: List<Crossing>, val earlierCrossings: List<Crossing>,
    val affectedActions: List<Participation>, val pendingSwaps: List<String>,
)

/** The origin may already have died, or be occupied by someone else. */
internal data class Crossing(val mind: MindRef, val host: BodyRef, val originState: BodyState?, val aligned: Boolean) {
    val homeAvailable get() = aligned && originState != null && originState.alive &&
        originState.controller == null && originState.observers.isEmpty()
}

internal fun Map<BodyRef, BodyState>.crossings(
    history: HistoryRef, clock: ParallelClock, checkpoint: Long,
): List<Crossing> = buildList {
    for ((host, state) in this@crossings) {
        for (mind in state.observers + listOfNotNull(state.controller)) {
            if ((host.history == history) != (mind.origin.history == history)) {
                val origin = this@crossings[mind.origin]?.takeIf { clock.at(mind.origin.history, checkpoint) != null }
                add(Crossing(mind, host, origin, origin != null && clock.at(host.history, checkpoint) != null))
            }
        }
    }
}
