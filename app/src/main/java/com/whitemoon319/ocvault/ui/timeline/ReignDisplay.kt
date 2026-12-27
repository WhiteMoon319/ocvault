package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.whitemoon319.ocvault.data.roleplay.actorLabels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.edit
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.roleplay.pointLabel
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultViewModel

@Composable
internal fun ReignLink(label: String, click: () -> Unit) {
    Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click)
        .heightIn(min = 48.dp).padding(vertical = Spacing.snug), contentAlignment = Alignment.CenterStart) {
        Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ReignHint(message: String, error: Boolean = false) {
    Text(message, style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ReignDialog(title: String, dismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    OcDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = { Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.tight), content = body) },
        confirmButton = { TextButton(tr(R.string.reign_close), dismiss) })
}

@Composable
internal fun periodLabel(eras: List<Era>, row: ReignPeriod): String {
    val start = stampText(eras, row.start)
    return if (row.until == null) tr(R.string.reign_ongoing, start)
        else tr(R.string.reign_until_label, start, stampText(eras, row.until))
}

internal data class ReignDisplay(val countries: List<Pair<WorldEntry, ReignIndex>>, val open: (String) -> Unit)

@Composable
internal fun rememberReignDisplay(vm: VaultViewModel, axis: Timeline, worlds: List<WorldEntry>,
    choose: Boolean, dismiss: () -> Unit, event: (TimelineEvent) -> Unit): ReignDisplay {
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val prefs = LocalContext.current.getSharedPreferences("timeline_reigns", 0)
    val key = "${vm.reignDisplayOwner}/${session?.userId.orEmpty()}/${axis.projectId}"
    var selected by remember(key) { mutableStateOf(prefs.getStringSet(key, null).orEmpty().toSet()) }
    fun set(ids: Set<String>) {
        selected = ids
        prefs.edit { putStringSet(key, ids) }
    }
    val candidates = remember(worlds, tables, axis.projectId) {
        val existing = tables.map { it.countryId }.toSet()
        worlds.filter { it.projectId == axis.projectId }.sortedByDescending { it.id in existing }
    }
    val display = remember(candidates, selected, tables, axis.eras) {
        val available = tables.filter { it.projectId == axis.projectId }.associateBy { it.countryId }
        candidates.filter { it.id in selected }.mapNotNull { world ->
            available[world.id]?.let { world to ReignIndex(it, axis.eras) }
        }
    }
    var country by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var browse by remember(key) { mutableStateOf(false) }
    val current = candidates.firstOrNull { it.id == country }
    when {
        current != null -> CountryDialog(vm, current, { country = null }, {
            country = null
            dismiss()
            event(it)
        })
        browse -> ReignDialog(tr(R.string.reign_range), { browse = false }) {
            RangeBrowser(axis, null, null) { browse = false; dismiss(); event(it) }
        }
        choose -> ReignDialog(tr(R.string.reign_display), dismiss) {
            ReignLink(tr(R.string.reign_range)) { browse = true }
            if (selected.isNotEmpty()) ReignLink(tr(R.string.reign_clear)) { set(emptySet()) }
            ReignHint(tr(if (candidates.isEmpty()) R.string.reign_empty else R.string.reign_new))
            for (world in candidates) {
                HorizontalDivider()
                ReignLink(world.title.ifBlank { tr(R.string.ed_untitled) } + " · " + world.category) { country = world.id }
                if (tables.any { it.countryId == world.id && it.periods.any { p -> !p.office && !p.draft } }) {
                    val on = world.id in selected
                    OcFilterChip(on, { set(if (on) selected - world.id else selected + world.id) },
                        { Text(tr(R.string.reign_show)) })
                }
            }
        }
    }
    return ReignDisplay(display) { country = it }
}

@Composable
internal fun EventReigns(display: ReignDisplay, stamp: Stamp, readOnly: Boolean = false) {
    if (display.countries.isEmpty()) return
    val hits = display.countries.mapNotNull { (world, index) ->
        index.lookup(stamp).takeIf { it.isNotEmpty() }?.let { world to it }
    }
    var expanded by remember(stamp) { mutableStateOf(false) }
    for ((world, matches) in if (expanded) hits else hits.take(2)) {
        val names = matches.map { match ->
            if (match.number == 1L) tr(R.string.reign_first, match.period.name)
            else tr(R.string.reign_year, match.period.name, match.number)
        }
        val suffix = if (matches.all { it.certain }) "" else " · " + tr(R.string.reign_pending)
        val label = world.title.ifBlank { tr(R.string.ed_untitled) } + " · " + names.joinToString(" " + tr(R.string.reign_or) + " ") + suffix
        if (readOnly) ReignHint(label) else ReignLink(label) { display.open(world.id) }
    }
    if (!expanded && hits.size > 2) ReignLink(tr(R.string.reign_more, hits.size - 2)) { expanded = true }
}

@Composable
internal fun ReignLookup(eras: List<Era>, tables: List<CountryReigns>, worlds: List<WorldEntry>,
    ocs: List<Oc>, onPick: (Stamp) -> Unit) {
    var show by remember { mutableStateOf(false) }
    if (tables.none { t -> t.periods.any { !it.draft && !it.office } }) return
    TextButton(tr(R.string.reign_reverse), { show = true })
    if (!show) return
    ReignDialog(tr(R.string.reign_reverse), { show = false }) {
        var selected by remember { mutableStateOf<Pair<String, String>?>(null) }
        var year by remember { mutableStateOf("1") }
        var month by remember { mutableStateOf("") }
        var day by remember { mutableStateOf("") }
        for (table in tables) {
            val country = worlds.find { it.id == table.countryId && it.projectId == table.projectId } ?: continue
            val index = remember(table, eras) { ReignIndex(table, eras) }
            for (row in table.periods.filterNot { it.draft || it.office }) {
                val key = table.id to row.id
                if (selected != null && selected != key) continue
                val ruler = ocs.find { it.id == row.rulerId }?.name
                ReignLink(listOfNotNull(country.title, row.name, ruler).joinToString(" · ") + "\n" + periodLabel(eras, row)) {
                    selected = if (selected == key) null else key
                }
                if (selected != key) continue
                TextField(year, { year = it.filter(Char::isDigit) }, label = tr(R.string.tl_year), singleLine = true)
                TextField(month, { month = it.filter(Char::isDigit).take(2) }, label = tr(R.string.tl_month), singleLine = true)
                TextField(day, { day = it.filter(Char::isDigit).take(2) }, label = tr(R.string.tl_day), singleLine = true)
                val range = index.reverse(row, year.toLongOrNull() ?: 0L)
                val era = TimelineMath.eraOf(eras, row.start.eraId)
                val from = era?.let { range?.from?.inEra(it) }
                val until = era?.let { range?.until?.inEra(it) }
                val date = from?.copy(month = month.toIntOrNull() ?: 0, day = day.toIntOrNull() ?: 0)
                val span = date?.reignRange(eras)
                if (from != null && until != null) ReignHint(tr(R.string.reign_until_label,
                    stampText(eras, from), stampText(eras, until)))
                if (date != null && span != null && range?.covers(span) == true) {
                    ReignLink(tr(R.string.reign_insert) + " · " + stampText(eras, date)) { onPick(date); show = false }
                } else if (span != null && range?.overlaps(span) == true) {
                    ReignHint(tr(R.string.reign_precise))
                } else ReignHint(tr(R.string.reign_out), true)
                TextButton(tr(R.string.reign_back), { selected = null })
            }
        }
    }
}

/** Author-only reference. Neither reading an event nor opening this dialog changes casting. */
@Composable
internal fun EventDetails(axis: Timeline, people: List<Oc>, id: String, edit: ((TimelineEvent) -> Unit)? = null,
    dismiss: () -> Unit) = com.whitemoon319.ocvault.ui.theme.OpaqueTheme {
    var target by rememberSaveable(id) { mutableStateOf(id) }
    val index = remember(axis) { SceneIndex(axis) }
    val event = index.event(target)
    key(target) {
        ReignDialog(tr(R.string.point_detail), dismiss) {
            if (event == null) ReignHint(tr(R.string.red_span_stale_hint), true) else {
                Text(event.title.ifBlank { tr(R.string.ed_untitled) }, style = MaterialTheme.typography.titleSmall)
                ReignHint(stampText(axis.eras, event.stamp))
                val actors = remember(people, axis, event) {
                    val days = DayIndex(axis)
                    days.actorLabels(event, people.associateBy { it.id }, days.sorted()).joinToString("、")
                }
                if (actors.isNotBlank()) Text(actors)
                if (event.action.isNotBlank()) Text(event.action)
                if (event.note.isNotBlank()) Text(event.note)
                val causes = event.causeIds.distinct()
                val effects = remember(axis, event) { axis.chronological().filter { event.id in it.causeIds } }
                if (causes.isNotEmpty()) Text(tr(R.string.tl_event_cause))
                for (cause in causes) {
                    val origin = index.event(cause)
                    if (origin == null) ReignHint(tr(R.string.point_check) + " #" + cause.take(8), true)
                    else ReignLink(origin.pointLabel()) { target = origin.id }
                }
                if (effects.isNotEmpty()) Text(tr(R.string.point_effect))
                for (effect in effects) ReignLink(effect.pointLabel()) { target = effect.id }
                if (target != id) TextButton(tr(R.string.label_back), { target = id })
                if (edit != null) TextButton(tr(R.string.point_record), { edit(event) })
                remember(axis, event) { DurationIndex(axis).period(event) }?.let { PeriodSummary(axis.eras, it) }
            }
        }
    }
}
