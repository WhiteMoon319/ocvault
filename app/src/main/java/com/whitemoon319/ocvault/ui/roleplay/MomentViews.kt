package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun TimelineEvent.pointLabel() = title.ifBlank { action.take(32) } + " · #" + id.take(8)

@Composable
internal fun pointSide(before: Boolean) = tr(if (before) R.string.point_before else R.string.point_after)

@Composable
internal fun pointLabel(axis: Timeline, point: SliceAnchor): String {
    val day = stampText(axis.eras, point.stamp)
    val event = point.eventId ?: return day + " · " + tr(if (point.before) R.string.gp_before else R.string.gp_after)
    return day + " · " + (axis.events.singleOrNull { it.id == event }?.pointLabel() ?: "#$event") + " · " + pointSide(point.before)
}

@Composable
internal fun MomentPicker(axis: Timeline, initial: SliceAnchor?, dismiss: () -> Unit, pick: (SliceAnchor) -> Unit) = OpaqueTheme {
    var filter by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(false) }
    val index = remember(axis) { DayIndex(axis) }
    val dates = remember(axis) { BondIndex(axis) }
    val ordered = remember(index) { index.sorted() }
    val events = remember(ordered, filter) { ordered.filter {
        it.title.contains(filter.trim(), true) || it.id.contains(filter.trim(), true)
    } }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.point_pick)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextField(filter, { filter = it }, Modifier.fillMaxWidth(), label = tr(R.string.point_filter), singleLine = true)
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(events.size) { i ->
                    val event = events[i]
                    val day = event.stamp
                    val groups = index.groups(day)
                    Text(event.pointLabel(), style = MaterialTheme.typography.titleSmall)
                    ReignHint(stampText(axis.eras, day))
                    if (groups == null) ReignHint(tr(R.string.point_unknown))
                    else if (groups.any { event.id in it && it.size > 1 }) ReignHint(tr(R.string.point_together))
                    Actions {
                        for (before in listOf(true, false)) {
                            val label = if (groups != null) pointSide(before) else tr(if (before) R.string.gp_before else R.string.gp_after)
                            TextButton(label, { pick(SliceAnchor(day, before, event.id.takeIf { groups != null })) },
                                enabled = dates.key(day) != null)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.point_day), { date = true }) },
        dismissButton = { TextButton(tr(R.string.tl_cancel), dismiss) })
    if (date) StampDialog(initial?.stamp, axis.eras, { date = false }, { pick(SliceAnchor(it, initial?.before ?: false)) })
}

@Composable
internal fun CompareMoments(archive: CharacterArchive, tables: List<CountryReigns>, focus: SliceAnchor?,
    close: () -> Unit, original: CharacterArchive? = null, inspectNote: ((KnowledgeNote) -> Unit)? = null) = OpaqueTheme {
    val axis = archive.timeline
    val initial = remember(axis, focus) {
        val index = DayIndex(axis)
        val dates = BondIndex(axis)
        focus ?: index.sorted().lastOrNull { dates.key(it.stamp) != null }?.let { e ->
            SliceAnchor(e.stamp, eventId = e.id.takeIf { index.groups(e.stamp) != null })
        }
    }
    var first by formValue { initial?.copy(before = true) }
    var last by formValue { initial?.copy(before = false) }
    var choosing by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var view by rememberSaveable { mutableIntStateOf(0) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    val events = remember(axis) { SceneIndex(axis) }
    val a = first
    val b = last
    val result = key(archive, tables, a, b) {
        produceState<Pair<Boolean, LifeTrace?>>(false to null) {
            val trace = if (a != null && b != null) withContext(Dispatchers.Default) { archive.compareMoments(a, b, tables) } else null
            value = true to trace
        }.value
    }
    val trace = result.second
    OcDialog(onDismissRequest = close, title = { Text(archive.subject.name + " · " + tr(R.string.point_compare)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item {
                    ReignHint(tr(R.string.point_author))
                    if (original != null) ReignHint(tr(R.string.point_order_hint))
                    for ((i, anchor) in listOf(a, b).withIndex()) {
                        val title = tr(if (i == 0) R.string.point_first else R.string.point_last)
                        ReignLink(title + " · " + (anchor?.let { pointLabel(axis, it) } ?: tr(R.string.point_pick))) { choosing = i + 1 }
                        if (anchor != null) Actions {
                            for (before in listOf(true, false)) OcFilterChip(anchor.before == before, {
                                if (i == 0) first = anchor.copy(before = before) else last = anchor.copy(before = before)
                            }, { Text(if (anchor.eventId == null) tr(if (before) R.string.gp_before else R.string.gp_after) else pointSide(before)) })
                        }
                        if (anchor != null) ReignLink(tr(R.string.point_view) + " · " + title) { view = i + 1 }
                    }
                    HorizontalDivider()
                    if (!result.first) ReignHint(tr(R.string.slice_loading))
                    else if (trace == null) ReignHint(tr(R.string.point_lost), true)
                    else {
                        if (trace.left.incomplete || trace.right.incomplete) ReignHint(tr(R.string.slice_partial), true)
                        if (trace.uncertain) ReignHint(tr(R.string.point_partial), true)
                        if (trace.rows.isEmpty()) ReignHint(tr(R.string.point_empty))
                    }
                }
                if (trace != null) {
                    items(trace.rows.size) { i ->
                        val row = trace.rows[i]
                        val label = when (row.kind) {
                            TraceKind.Pending -> tr(R.string.point_pending)
                            TraceKind.Name -> tr(R.string.ed_name)
                            TraceKind.Role -> tr(R.string.point_role)
                            TraceKind.Subtitle -> tr(R.string.ed_subtitle)
                            TraceKind.Bond -> tr(R.string.slice_relations)
                            TraceKind.Learned -> tr(R.string.point_learned)
                            TraceKind.Forgotten -> tr(R.string.point_forgot)
                            TraceKind.Office -> tr(R.string.point_office)
                            TraceKind.Experience -> tr(R.string.point_history)
                            TraceKind.Field -> row.label
                        }
                        Text(if (row.kind == TraceKind.Office) "$label · ${row.label}" else label,
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        if (row.kind == TraceKind.Pending) Text(row.label)
                        else Text((row.from?.ifBlank { "∅" } ?: "∅") + " → " + (row.to?.ifBlank { "∅" } ?: "∅"))
                        row.date?.let { ReignHint(stampText(axis.eras, it)) }
                        for (id in row.events) {
                            val source = events.event(id)
                            if (source == null) ReignHint(tr(R.string.point_check) + " #" + id.take(8), true)
                            else ReignLink(tr(R.string.point_detail) + " · " + source.pointLabel()) { detail = id }
                        }
                        row.noteId?.let { id ->
                            ReignLink(tr(R.string.slice_knowledge) + " · #" + id.take(8)) { note = id }
                        }
                        if (row.relationId != null || row.termId != null) {
                            ReignLink(tr(R.string.point_detail) + " · " + row.label) { source = row.sourceKey() }
                        }
                        HorizontalDivider()
                    }
                    items(trace.stale.size) { i ->
                        val stale = trace.stale[i]
                        ReignHint(tr(R.string.point_check), true)
                        ReignLink(stale.fact.text) { note = stale.id }
                    }
                }
            }
        }, confirmButton = { TextButton(tr(R.string.label_close), close) })
    if (choosing != 0) MomentPicker(axis, if (choosing == 1) a else b, { choosing = 0 }) {
        if (choosing == 1) first = it else last = it
        choosing = 0
    }
    val selected = if (view == 1) a else b
    if (view != 0 && selected != null) MomentProfile(archive, original, selected) { view = 0 }
    note?.let { id ->
        val item = archive.knowledge.singleOrNull { it.id == id && it.ocId == archive.subject.id && it.projectId == archive.project.id }
        ReignDialog(tr(R.string.slice_knowledge), { note = null }) {
            if (item == null) ReignHint(tr(R.string.point_lost), true) else {
                Entry(knowledgeLabel(item.fact.effectiveMode), item.fact.text)
                val until = item.fact.until?.let { stampText(axis.eras, it) } ?: tr(R.string.slice_ongoing)
                ReignHint(stampText(axis.eras, item.fact.from) + " → " + until)
                if (!item.fact.validFor(axis)) ReignHint(tr(R.string.slice_stale), true)
                item.fact.eventId?.let { id ->
                    val event = events.event(id)
                    if (event == null) ReignHint(tr(R.string.point_check) + " #" + id.take(8), true)
                    else ReignLink(event.pointLabel()) { detail = id }
                }
                if (inspectNote != null) TextButton(tr(R.string.slice_edit), { inspectNote(item) })
            }
        }
    }
    source?.let { key ->
        val row = trace?.rows?.singleOrNull { it.sourceKey() == key }
        ReignDialog(tr(R.string.point_detail), { source = null }) {
            if (row == null) ReignHint(tr(R.string.point_lost), true)
            else TraceSource(archive, tables, row) { detail = it }
        }
    }
    detail?.let { EventDetails(axis, archive.cast.values.toList(), it) { detail = null } }
}

private fun TraceRow.sourceKey() = if (relationId != null) "bond:$relationId" else "term:$countryId:$termId"

@Composable
private fun TraceSource(archive: CharacterArchive, tables: List<CountryReigns>, row: TraceRow, inspect: (String) -> Unit) {
    val axis = archive.timeline
    val events = remember(axis) { SceneIndex(axis) }
    Text(row.label, style = MaterialTheme.typography.titleSmall)
    @Composable fun boundary(day: Stamp?, id: String?) {
        if (id != null) {
            val event = events.event(id)
            if (event != null) ReignLink(event.pointLabel() + " · " + stampText(axis.eras, event.stamp)) { inspect(id) }
            else ReignHint(tr(R.string.point_check) + " #" + id.take(8), true)
        } else if (day != null) ReignHint(stampText(axis.eras, day))
    }
    val bond = archive.relations.singleOrNull { it.id == row.relationId }
    val term = tables.singleOrNull { it.projectId == archive.project.id && it.countryId == row.countryId }
        ?.periods?.singleOrNull { it.id == row.termId }
    when {
        bond != null -> {
            val history = remember(axis, bond) { BondIndex(axis).history(bond) }
            if (history.issue != null) ReignHint(tr(R.string.point_check), true)
            val from = bond.fromId == archive.subject.id
            Text((bond.typeList + if (from) bond.fromAddress else bond.toAddress).filter { it.isNotBlank() }.joinToString(" · "))
            boundary(bond.since, bond.startEventId)
            for (point in history.points) {
                val phase = point.phase
                Text(listOf(phase.name, if (from) phase.fromAddress else phase.toAddress,
                    if (from) phase.fromView else phase.toView).filter { it.isNotBlank() }.joinToString(" · "))
                boundary(phase.since, phase.eventId)
            }
            if (bond.until != null || bond.endEventId != null) {
                ReignHint(tr(R.string.point_last))
                boundary(bond.until, bond.endEventId)
            }
        }
        term != null -> {
            Text(term.name)
            ReignHint(periodLabel(axis.eras, term))
            if (term.note.isNotBlank()) Text(term.note)
            if (term.sourceChanged(axis.events.associateBy { it.id }, axis.eras)) ReignHint(tr(R.string.point_check), true)
            boundary(null, term.sourceId)
        }
        else -> ReignHint(tr(R.string.point_lost), true)
    }
}

@Composable
private fun MomentProfile(archive: CharacterArchive, original: CharacterArchive?, anchor: SliceAnchor,
    close: () -> Unit) {
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    val shown = if (showOriginal && original != null) original else archive
    val axis = shown.timeline
    // The original whole day is explicitly labelled when the trial created its first partition.
    val point = remember(axis, anchor, showOriginal) {
        if (showOriginal && anchor.eventId != null && DayIndex(axis).groups(anchor.stamp) == null)
            anchor.copy(eventId = null) else anchor
    }
    val result = key(shown, point) {
        produceState<SliceResult?>(null) { value = withContext(Dispatchers.Default) { shown.resolve(point) } }.value
    }
    OcDialog(onDismissRequest = close, title = { Text(shown.subject.name + " · " + tr(R.string.point_title)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item {
                if (original != null) {
                    ReignHint(tr(R.string.point_impact))
                    Actions {
                        OcFilterChip(showOriginal, { showOriginal = true }, { Text(tr(R.string.point_original)) })
                        OcFilterChip(!showOriginal, { showOriginal = false }, { Text(tr(R.string.point_proposed)) })
                    }
                }
                Text(pointLabel(axis, point), style = MaterialTheme.typography.titleSmall)
                if (anchor != point) ReignHint(tr(R.string.point_unknown), true)
                if (remember(axis, point) { SliceClock(axis, point).between }) ReignHint(tr(R.string.point_partial))
                when (result) {
                    null -> ReignHint(tr(R.string.slice_loading))
                    is SliceResult.Blocked -> ReignHint(tr(when (result.reason) {
                        SliceError.INVALID_TIME -> R.string.point_lost
                        SliceError.BEFORE_BIRTH -> R.string.slice_unborn
                        SliceError.DECEASED -> R.string.slice_dead
                    }), true)
                    is SliceResult.Ready -> {
                        val slice = result.value
                        if (slice.incomplete) ReignHint(tr(R.string.slice_partial), true)
                        Text(listOf(slice.name, slice.role, slice.subtitle).filter { it.isNotBlank() }.joinToString(" · "))
                        slice.age?.let { ReignHint(tr(R.string.slice_age, it)) }
                        SectionTitle(tr(R.string.point_known))
                        if (slice.known.isEmpty()) ReignHint(tr(R.string.slice_known_empty))
                    }
                }
            }
            if (result is SliceResult.Ready) {
                val slice = result.value
                items(slice.known.size) { i -> Entry(knowledgeLabel(slice.known[i].mode), slice.known[i].text) }
                profile(shown, slice, point.stamp) { detail = it }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close) })
    detail?.let { EventDetails(axis, shown.cast.values.toList(), it) { detail = null } }
}
