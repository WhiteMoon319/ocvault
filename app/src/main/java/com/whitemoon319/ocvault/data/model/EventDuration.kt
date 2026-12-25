package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** An empty duration is ongoing; no duration means the old single-moment event. */
@Serializable
data class EventDuration(val until: Stamp? = null, val endEventId: String? = null)

internal enum class DurationIssue { Missing, Reversed, SameDay, Invalid }
internal enum class Progress { Active, Uncertain, Outside, Review }

// The project calendar permits 31 days in every month, just like Stamp.reignRange.
private fun ReignRange.lastDay(): ReignDay = when {
    until.day > 1 -> until.copy(day = until.day - 1)
    until.month > 1 -> ReignDay(until.year, until.month - 1, 31)
    else -> ReignDay(until.year - 1, 12, 31)
}

internal class EventPeriod(
    val start: Stamp, val end: Stamp?, val source: TimelineEvent?, val issue: DurationIssue?,
    private val eras: List<Era>,
) {
    val partial = start.day == 0 || end?.day == 0

    /** Partial dates denote sets of possible days. Never turn an unknown end into Jan 1. */
    fun progress(on: Stamp): Progress {
        if (issue != null) return Progress.Review
        val query = on.reignRange(eras) ?: return Progress.Review
        val from = start.reignRange(eras) ?: return Progress.Review
        val until = end?.reignRange(eras)
        if (query.until <= from.from || end != null && until != null && query.from >= until.lastDay())
            return Progress.Outside
        if (query.from >= from.lastDay() && (until == null || query.until <= until.from)) return Progress.Active
        return Progress.Uncertain
    }
}

internal class DurationIndex(private val eras: List<Era>, events: List<TimelineEvent>) {
    constructor(axis: Timeline) : this(axis.eras, axis.events)
    private val sources = events.groupBy { it.id }.mapValues { it.value.singleOrNull() }
    fun period(event: TimelineEvent): EventPeriod? {
        val d = event.duration ?: return null
        val source = sources[d.endEventId]
        val end = if (d.endEventId == null) d.until else source?.stamp
        val from = event.stamp.reignRange(eras)
        val until = end?.reignRange(eras)
        val issue = when {
            d.endEventId != null && (d.until != null || d.endEventId == event.id) -> DurationIssue.Invalid
            d.endEventId != null && source == null -> DurationIssue.Missing
            from == null || end != null && until == null -> DurationIssue.Invalid
            until == null -> null
            end.day != 0 && event.stamp.day != 0 && from.from == until.from -> DurationIssue.SameDay
            until.lastDay() <= from.from -> DurationIssue.Reversed
            else -> null
        }
        return EventPeriod(event.stamp, end, source, issue, eras)
    }
}
