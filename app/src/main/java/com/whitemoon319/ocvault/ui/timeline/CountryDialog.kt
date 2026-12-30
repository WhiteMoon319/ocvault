package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.roleplay.formDigest
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultViewModel
import kotlinx.coroutines.launch

@Serializable
private data class PeriodEdit(val revision: String, val row: ReignPeriod,
    val predecessor: ReignPeriod? = null)

@Composable
internal fun CountryButton(vm: VaultViewModel, country: WorldEntry, person: ((String, Stamp) -> Unit)? = null) {
    var show by rememberSaveable(country.id) { mutableStateOf(false) }
    TextButton(tr(R.string.reign_title), { show = true })
    if (show) CountryDialog(vm, country, { show = false }, person = person)
}

@Composable
internal fun CountryDialog(vm: VaultViewModel, country: WorldEntry, dismiss: () -> Unit,
    openEvent: ((TimelineEvent) -> Unit)? = null, person: ((String, Stamp) -> Unit)? = null) {
    val axis by vm.timeline.collectAsStateWithLifecycle()
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    val people by vm.ocs.collectAsStateWithLifecycle()
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val notes by vm.worldNotes.collectAsStateWithLifecycle()
    val pid = country.projectId
    if (pid != axis.projectId || worlds.none { it.projectId == pid && it.id == country.id }) return
    val saved = tables.singleOrNull { it.countryId == country.id && it.projectId == pid }
    val table = remember(saved, country.id, pid) { saved ?: CountryReigns(pid, country.id) }
    val index = remember(table, axis.eras) { ReignIndex(table, axis.eras) }
    val cast = remember(people, pid) { people.filter { it.projectId == pid }.associateBy { it.id } }
    val events = remember(axis) { axis.events.associateBy { it.id } }
    val links = remember(notes, axis, table) {
        buildSet<String> {
            for (note in notes) if (note.projectId == pid && note.ownerId == country.id && note.confirmed) {
                if (note.target == TargetKind.Event) note.targetId?.let(::add)
                note.eventId?.let(::add)
            }
            axis.events.filter { country.id in it.overrides }.forEach { add(it.id) }
            table.periods.filterNot { it.draft }.mapNotNullTo(this) { it.sourceId }
        }
    }
    val revision = remember(saved, axis.eras, country.id) {
        formDigest(country.id + Json.encodeToString(saved) + Json.encodeToString(axis.eras))
    }
    var edit by formValue<PeriodEdit?> { null }
    var selected by remember { mutableStateOf<String?>(null) }
    var chronicle by remember { mutableStateOf(false) }
    var event by remember { mutableStateOf<TimelineEvent?>(null) }
    val open = openEvent ?: { e: TimelineEvent -> event = e }
    val current = edit
    val target = event
    val row = table.periods.find { it.id == selected }
    if (current != null) {
        PeriodEditor(vm, country, current, cast, axis, saved, revision == current.revision) { edit = null }
    } else if (target != null) {
        var saving by remember { mutableStateOf(false) }
        val failed = com.whitemoon319.ocvault.ui.article.saveFailure()
        val relations by vm.relations.collectAsStateWithLifecycle()
        TimelineEditDialog(target, axis.eras, cast.values.toList(), axis.events, worlds, { event = null }, { next ->
            saving = true
            vm.timelineEditor.saveWorkEvent(axis, target, next, null, relations, tables) { ok ->
                saving = false
                if (ok) event = null else failed()
            }
        }, null, saving, tables, relations.filter { it.projectId == pid }, axis.pendingEvents, axis.dayOrders)
    } else if (chronicle) {
        ReignDialog(country.title + " · " + tr(R.string.reign_chronicle), { chronicle = false }) {
            val dates = buildList<Pair<Stamp, String>> {
                country.founded?.let { add(it to tr(R.string.reign_founded)) }
                country.ended?.let { add(it to tr(R.string.reign_ended)) }
                for (p in table.periods) if (index.range(p) != null) {
                    val kind = tr(if (p.office) R.string.reign_office else R.string.reign_name)
                    val name = listOfNotNull(kind, p.name, cast[p.rulerId]?.name).joinToString(" · ")
                    add(p.start to name + " · " + tr(R.string.reign_start))
                    p.until?.let { add(it to name + " · " + tr(R.string.reign_end)) }
                }
            }
            RangeBrowser(axis, null, links, dates, open)
        }
    } else if (row != null && index.range(row) != null) {
        ReignDialog(row.name, { selected = null }) {
            ReignHint(periodLabel(axis.eras, row))
            val span = requireNotNull(index.range(row))
            for (p in table.periods) {
                val period = index.range(p) ?: continue
                if (p.id != row.id && p.office != row.office && span.overlaps(period)) {
                    Text(listOfNotNull(p.name, cast[p.rulerId]?.name, periodLabel(axis.eras, p)).joinToString(" · "))
                }
                if (!p.office && !row.office && period.until == span.from) {
                    Text(tr(R.string.reign_before) + " · " + p.name + " → " + row.name)
                }
            }
            RangeBrowser(axis, span, links, open = open)
        }
    } else {
        ReignDialog(country.title + " · " + tr(R.string.reign_title), dismiss) {
            ReignLink(tr(R.string.reign_chronicle)) { chronicle = true }
            if (index.overlap) ReignHint(tr(R.string.reign_overlap), true)
            val sorted = table.periods.sortedBy { index.range(it)?.from }
            for (office in listOf(false, true)) {
                HorizontalDivider()
                Text(tr(if (office) R.string.reign_terms else R.string.reign_name), style = MaterialTheme.typography.titleMedium)
                ReignLink("+ " + tr(if (office) R.string.reign_term else R.string.reign_add)) {
                    edit = PeriodEdit(revision, ReignPeriod("", Stamp(), office = office))
                }
                for (p in sorted.filter { it.office == office }) {
                    val label = p.name + " · " + periodLabel(axis.eras, p)
                    if (index.range(p) != null) ReignLink(label) { selected = p.id } else Text(label)
                    if (p.draft) ReignHint(tr(R.string.reign_draft_label))
                    if (p in index.invalid) ReignHint(tr(R.string.reign_invalid), true)
                    if (p.note.isNotBlank()) Text(p.note)
                    p.rulerId?.let { id ->
                        val ruler = cast[id]
                        if (ruler == null) ReignHint(tr(R.string.reign_missing), true)
                        else if (person != null && index.range(p) != null) ReignLink(ruler.name) { person(id, p.start) }
                        else Text(ruler.name)
                    }
                    if (p.sourceChanged(events, axis.eras)) ReignHint(tr(R.string.reign_changed), true)
                    events[p.sourceId]?.let { ev ->
                        ReignLink(ev.title.ifBlank { stampText(axis.eras, ev.stamp) }) { open(ev) }
                    }
                    Actions {
                        TextButton(tr(R.string.reign_edit), { edit = PeriodEdit(revision, p) })
                        if (!office && index.range(p) != null) TextButton(tr(R.string.reign_replace), {
                            edit = PeriodEdit(revision, ReignPeriod("", Stamp(), until = p.until, rulerId = p.rulerId), p)
                        })
                    }
                }
            }
        }
    }
}

private data class ChronicleEntry(val date: Stamp, val title: String, val event: TimelineEvent? = null)

@Composable
internal fun RangeBrowser(
    axis: Timeline, period: ReignRange?, links: Set<String>?,
    milestones: List<Pair<Stamp, String>> = emptyList(), open: (TimelineEvent) -> Unit,
) {
    var start by remember { mutableStateOf<Stamp?>(null) }
    var end by remember { mutableStateOf<Stamp?>(null) }
    StampField(tr(R.string.reign_from), start, axis.eras) { start = it }
    StampField(tr(R.string.reign_to), end, axis.eras) { end = it }
    val from = start?.reignRange(axis.eras)
    val to = end?.reignRange(axis.eras)
    val requested = when {
        from == null -> to
        to == null -> from
        else -> ReignRange(from.from, to.until)
    }
    val range = if (period != null && requested != null) period.intersect(requested) else requested ?: period
    if (start != null && from == null || end != null && to == null || requested != null &&
        (requested.from >= requested.until || range == null)) {
        ReignHint(tr(R.string.reign_invalid), true)
        return
    }
    val entries = remember(axis, milestones) {
        val events = axis.events.map { ChronicleEntry(it.stamp, it.title, it) }
        (events + milestones.map { (date, name) -> ChronicleEntry(date, name) }).sortedWith(
            compareBy({ TimelineMath.orderKey(axis.eras, it.date) ?: Long.MAX_VALUE }, { it.event?.id }))
    }
    val groups = remember(entries, range, links, axis.eras) {
        entries.filter { item ->
            if (range == null) links == null || item.event == null || item.event.id in links
            else item.date.reignRange(axis.eras)?.overlaps(range) == true
        }.groupBy { item ->
            val date = item.date.reignRange(axis.eras)
            when {
                date == null -> R.string.reign_invalid
                range != null && !range.covers(date) -> R.string.reign_possible
                links == null -> R.string.reign_lookup
                item.event == null || item.event.id in links -> R.string.reign_related
                else -> R.string.reign_same
            }
        }
    }
    if (groups.isEmpty()) ReignHint(tr(R.string.reign_none))
    for (label in listOf(R.string.reign_related, R.string.reign_lookup, R.string.reign_same,
        R.string.reign_possible, R.string.reign_invalid)) {
        val rows = groups[label] ?: continue
        var limit by remember(rows) { mutableIntStateOf(40) }
        ReignHint(tr(label))
        for (item in rows.take(limit)) {
            val value = stampText(axis.eras, item.date) + " · " + item.title
            if (item.event == null) Text(value) else ReignLink(value) { open(item.event) }
        }
        if (rows.size > limit) ReignLink(tr(R.string.reign_more_results, rows.size - limit)) { limit += 40 }
    }
}

@Composable
private fun PeriodEditor(vm: VaultViewModel, country: WorldEntry, edit: PeriodEdit, cast: Map<String, Oc>,
    axis: Timeline, saved: CountryReigns?, current: Boolean, close: () -> Unit) {
    val eras = axis.eras
    val base = saved ?: CountryReigns(axis.projectId, country.id)
    val prior = edit.predecessor
    val existing = base.periods.any { it.id == edit.row.id }
    var name by rememberSaveable { mutableStateOf(edit.row.name) }
    var start by formValue { edit.row.start.takeUnless { it.year == 0L } }
    var until by formValue { edit.row.until }
    var ruler by rememberSaveable { mutableStateOf(edit.row.rulerId) }
    var source by rememberSaveable { mutableStateOf(edit.row.sourceId) }
    var note by rememberSaveable { mutableStateOf(edit.row.note) }
    var draft by rememberSaveable { mutableStateOf(edit.row.draft) }
    var boundary by rememberSaveable(start, until) { mutableStateOf(existing && !edit.row.draft &&
        start == edit.row.start && until == edit.row.until) }
    var deleting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val events = remember(axis) { axis.events.associateBy { it.id } }
    val partial = start?.day == 0 || until?.day == 0
    val row = edit.row.copy(name = name.trim(), start = start ?: Stamp(), until = until,
        sourceId = source, rulerId = ruler, draft = draft, note = note)
    val next = if (deleting) base.copy(periods = base.periods.filterNot { it.id == row.id })
        else base.replace(row, prior?.id)
    val index = remember(next, eras) { ReignIndex(next, eras) }
    val invalid = index.invalid.any { it.id == row.id || it.id == prior?.id }
    val dirty = row != edit.row || name != edit.row.name
    val dismiss = guardedExit(dirty, saving, close = close)
    val previousEnd = prior?.until?.reignRange(eras)?.from
    val newStart = start?.reignRange(eras)?.from
    val extendsGap = previousEnd != null && newStart != null && previousEnd < newStart
    var extend by rememberSaveable(start) { mutableStateOf(false) }
    val valid = current && index.canSaveOver(saved) && (deleting || (!extendsGap || extend) && row.name.isNotBlank() && start != null &&
        start?.reignRange(eras) != null && (until == null || until?.reignRange(eras) != null) &&
        (draft || !invalid && (!partial || boundary)))
    fun save() {
        if (saving || !valid) return
        saving = true
        scope.launch {
            val ok = runCatching { vm.saveReigns(saved, next, axis) }.getOrDefault(false)
            saving = false
            if (ok) close() else failed = true
        }
    }
    OcDialog(onDismissRequest = { if (deleting) deleting = false else dismiss() },
        title = { Text(tr(when { deleting -> R.string.tl_delete; prior != null -> R.string.reign_replace
            row.office -> R.string.reign_office; else -> R.string.reign_name })) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (deleting) {
                    Text(edit.row.name + " · " + periodLabel(eras, edit.row))
                    Text(tr(R.string.reign_remove))
                } else {
                    TextField(name, { name = it }, Modifier.fillMaxWidth(),
                        label = tr(if (row.office) R.string.reign_office else R.string.reign_name), singleLine = true)
                    if (prior != null) {
                        ReignHint(tr(R.string.reign_change_hint))
                        if (start != null) Text(stampText(eras, row.start) + " · " + tr(R.string.reign_preview, prior.name))
                    }
                    StampField(tr(R.string.reign_start), start, eras) { start = it; source = null }
                    if (events.isNotEmpty() || source != null) {
                        ReignPicker(tr(R.string.reign_source), source, events.mapValues { (_, e) ->
                            stampText(eras, e.stamp) + " · " + e.title
                        }) { id -> source = id; if (id != null) start = events[id]?.stamp?.pinEra(eras) }
                    }
                    if (row.sourceChanged(events, eras)) ReignHint(tr(R.string.reign_changed), true)
                    if (extendsGap) {
                        ReignHint(tr(R.string.reign_gap), true)
                        OcFilterChip(extend, { extend = !extend }, { Text(tr(R.string.reign_gap_confirm)) })
                    }
                    StampField(tr(R.string.reign_end), until, eras) { until = it }
                    ReignHint(tr(R.string.reign_until))
                    if (partial && !draft) {
                        OcFilterChip(boundary, { boundary = !boundary }, { Text(tr(R.string.reign_partial)) })
                    }
                    val span = index.range(row)
                    val founded = country.founded?.reignRange(eras)
                    val ended = country.ended?.reignRange(eras)
                    if (span != null && (founded != null && span.from < founded.from ||
                        ended != null && (span.from >= ended.until || until != null && span.until > ended.until)))
                        ReignHint(tr(R.string.reign_outside), true)
                    ReignPicker(tr(R.string.reign_ruler), ruler, cast.mapValues { it.value.name }) { ruler = it }
                    TextField(note, { note = it }, Modifier.fillMaxWidth(), label = tr(R.string.reign_memo))
                    if (prior == null) OcFilterChip(draft, { draft = !draft }, { Text(tr(R.string.reign_draft)) })
                    if (existing) TextButton(tr(R.string.tl_delete), { deleting = true }, enabled = !saving)
                }
                if (invalid && start != null) ReignHint(tr(R.string.reign_invalid), true)
                if (index.overlap) ReignHint(tr(R.string.reign_overlap), true)
                if (!current || failed) ReignHint(tr(R.string.reign_failed), true)
            }
        },
        confirmButton = { TextButton(tr(if (deleting) R.string.tl_delete else R.string.tl_save), ::save,
            enabled = !saving && valid) },
        dismissButton = { TextButton(tr(R.string.tl_cancel), { if (deleting) deleting = false else dismiss() }, enabled = !saving) })
}

@Composable
private fun ReignPicker(label: String, selected: String?, options: Map<String, String>, pick: (String?) -> Unit) {
    var show by remember { mutableStateOf(false) }
    val name = if (selected == null) tr(R.string.reign_pick) else options[selected] ?: tr(R.string.reign_missing)
    ReignLink("$label · $name") { show = true }
    if (show) ReignDialog(label, { show = false }) {
        if (selected != null) ReignLink(tr(R.string.reign_unlink)) { pick(null); show = false }
        if (options.isEmpty()) ReignHint(tr(R.string.reign_none))
        for ((id, text) in options) ReignLink(text.ifBlank { tr(R.string.ed_untitled) }) { pick(id); show = false }
    }
}
