package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.relation.SpanEventPicker
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun PeriodSummary(eras: List<Era>, period: EventPeriod) {
    val issue = period.issue
    if (issue != null) {
        ReignHint(tr(when (issue) {
            DurationIssue.Missing -> R.string.red_span_stale_hint
            DurationIssue.SameDay -> R.string.period_same
            DurationIssue.Reversed -> R.string.bond_reverse
            DurationIssue.Invalid -> R.string.period_invalid
        }), true)
        return
    }
    val end = period.end
    val label = when {
        end == null -> tr(R.string.period_ongoing)
        end.day == 0 -> tr(R.string.period_end) + " · " + stampText(eras, end) + " · " + tr(R.string.period_review)
        else -> tr(R.string.period_closed, stampText(eras, end))
    }
    Text(label,
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    if (period.partial) ReignHint(tr(R.string.period_partial))
}

@Composable
internal fun DurationControls(
    initial: TimelineEvent, eras: List<Era>, events: List<TimelineEvent>, duration: EventDuration?,
    period: EventPeriod?, update: (EventDuration?) -> Unit,
) {
    var pick by rememberSaveable(initial.id) { mutableStateOf(false) }
    OcFilterChip(duration != null, { update(if (duration == null) EventDuration() else null) },
        { Text(tr(R.string.period_title)) })
    if (duration == null || period == null) return
    ReignHint(tr(R.string.period_hint))
    StampField(tr(R.string.period_end), period.end, eras) { update(EventDuration(until = it)) }
    val label = when {
        duration.endEventId == null -> tr(R.string.red_until_event)
        period.source == null -> tr(R.string.red_span_stale)
        else -> tr(R.string.red_span_event_bound, period.source.title.ifBlank { tr(R.string.ed_untitled) })
    }
    TextButton(label, { pick = true })
    PeriodSummary(eras, period)
    if (pick) SpanEventPicker(events.filterNot { it.id == initial.id }, eras, { pick = false }) { id ->
        update(if (id == null && duration.endEventId == null) duration else EventDuration(endEventId = id))
        pick = false
    }
}

internal data class EventReferences(
    val endings: List<TimelineEvent>, val reigns: List<ReignPeriod>, val bonds: List<Relation>,
) {
    val total get() = endings.size + reigns.size + bonds.size
}

internal fun eventReferences(
    id: String, events: List<TimelineEvent>, tables: List<CountryReigns>, relations: List<Relation>,
) = EventReferences(
    events.filter { it.duration?.endEventId == id },
    tables.flatMap { it.periods }.filter { it.sourceId == id },
    relations.filter { it.hasBoundary(id) },
)

@Composable
internal fun EventDependents(id: String, refs: EventReferences, people: List<Oc>, issues: Map<String, BondIssue>) {
    if (refs.total == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(tr(R.string.period_links), style = MaterialTheme.typography.titleSmall)
        ReignHint(tr(R.string.period_links_hint))
        refs.endings.forEach { ReignHint(tr(R.string.period_end_link, it.title.ifBlank { tr(R.string.ed_untitled) })) }
        refs.reigns.forEach { ReignHint(tr(if (it.office) R.string.reign_office else R.string.reign_name) + " · " + it.name) }
        val names = remember(people) { people.associate { it.id to it.name } }
        refs.bonds.forEach { r ->
            val pair = tr(R.string.bond_pair, names[r.fromId].orEmpty(), names[r.toId].orEmpty())
            issues[r.id]?.let { ReignHint(pair + " · " + com.whitemoon319.ocvault.ui.relation.issueText(it), true) }
            if (r.startEventId == id) ReignHint(pair + " · " + tr(R.string.bond_started, r.type))
            if (r.endEventId == id) ReignHint(pair + " · " + tr(R.string.bond_stopped, r.type))
            r.phases.filter { it.eventId == id }.forEach { ReignHint(pair + " · " + tr(R.string.bond_shift, it.name)) }
        }
    }
}
