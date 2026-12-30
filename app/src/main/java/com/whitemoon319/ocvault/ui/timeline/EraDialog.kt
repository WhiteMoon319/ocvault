package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.time.ProjectLines
import com.whitemoon319.ocvault.data.time.impact
import com.whitemoon319.ocvault.ui.time.label
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.repo.EraChange
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun EraDialog(
    worlds: List<WorldEntry>,
    tables: List<CountryReigns>,
    timeline: Timeline,
    relations: List<Relation>,
    people: List<Oc>,
    book: ProjectLines? = null,
    articles: List<Article> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (EraChange, (Boolean) -> Unit) -> Unit,
) {
    val eras = timeline.eras
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Era?>(null) }
    var editing by remember { mutableStateOf<Era?>(null) }
    // A stale editor must never recreate a deleted era or overwrite a concurrent edit.
    val base = remember(editing, pending) { timeline }
    val stale = (editing != null || pending != null) && base != timeline
    fun save(change: EraChange) {
        if (saving || stale) return
        saving = true
        onSave(change) { ok ->
            saving = false
            failed = !ok
            if (ok) { pending = null; editing = null }
        }
    }
    @Composable fun preview(change: EraChange?) {
        if (change == null) return
        OrderWarning(change.shown.eras, change.affectedDays)
        val impacts = remember(change, book, articles, relations, tables) { change.impact(book, articles, relations, tables) }
        if (impacts.isEmpty()) return
        var limit by remember(change) { mutableStateOf(10) }
        ReignHint(tr(R.string.mt_era_impact, impacts.size), true)
        for (item in impacts.take(limit)) {
            Text(item.event.title + " · " + stampText(change.shown.eras, item.event.stamp) + " → " +
                stampText(change.next.eras, item.next))
            Text(tr(R.string.mt_era_order, item.previousYear?.toString() ?: "?", item.nextYear?.toString() ?: "?",
                item.previousOrder, item.nextOrder))
            if (item.references.isNotEmpty()) Text(item.references.joinToString(" · "))
            if (book != null && item.frozen.isNotEmpty()) {
                Text(tr(R.string.mt_era_fixed))
                for (line in book.lines) if (line.id in item.frozen) Text("· " + line.label())
            }
        }
        if (limit < impacts.size) TextButton("+ ${minOf(impacts.size - limit, 10)}", { limit += 10 })
    }
    @Composable fun showProblems(problems: EraChange.Problems?) {
        if (problems == null || problems.empty) return
        ReignHint(tr(R.string.period_era_blocked), true)
        for (event in problems.events) Text(event.title.ifBlank { stampText(eras, event.stamp) })
        val names = remember(people) { people.associate { it.id to it.name } }
        for (r in problems.relations) {
            Text(tr(R.string.bond_pair, names[r.fromId].orEmpty(), names[r.toId].orEmpty()) + " · " + r.type)
        }
    }
    fun affected(era: Era) = tables.flatMap { table ->
        val country = worlds.find { it.id == table.countryId && it.projectId == table.projectId }
        table.periods.filter { row ->
            listOfNotNull(row.start, row.until).any { TimelineMath.eraOf(eras, it.eraId)?.id == era.id }
        }.map { country?.title.orEmpty() to it }
    }
    @Composable fun affectedRows(rows: List<Pair<String, com.whitemoon319.ocvault.data.model.ReignPeriod>>) {
        for ((country, row) in rows) {
            val kind = tr(if (row.office) R.string.reign_office else R.string.reign_name)
            Text(listOf(country.ifBlank { tr(R.string.ed_untitled) }, kind, row.name,
                periodLabel(eras, row)).joinToString(" · "))
        }
    }
    pending?.let { era ->
        val rows = affected(era)
        val change = remember(base, era) { EraChange.remove(base, era.id) }
        val problems = remember(change, relations) { change?.problems(relations) }
        OcDialog(onDismissRequest = { if (!saving) pending = null }, title = { Text(era.name) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr(R.string.tl_era_move))
                if (rows.isNotEmpty()) Text(tr(R.string.reign_review, rows.size))
                if (rows.isNotEmpty()) ReignHint(tr(R.string.reign_era_loss), true)
                affectedRows(rows)
                if (failed || stale) ReignHint(tr(R.string.tl_era_failed), true)
                preview(change)
                showProblems(problems)
            } },
            confirmButton = { TextButton(tr(R.string.tl_delete), { save(requireNotNull(change)) },
                enabled = !saving && !stale && problems?.empty == true && change?.affectedDays?.isEmpty() == true) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { pending = null }, enabled = !saving) })
        return
    }

    OcDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(tr(R.string.tl_eras)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (eras.size > 1) Text(tr(R.string.tl_era_move))
                if (failed || stale) Text(tr(R.string.tl_era_failed), color = MaterialTheme.colorScheme.error)
                eras.forEach { era ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.tight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(era.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${tr(R.string.tl_era_start)}: ${era.startAbsolute}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(enabled = !saving && editing == null, onClick = { failed = false; editing = era }) {
                            Icon(Icons.Outlined.Edit, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                failed = false; pending = era
                            },
                            /* 只剩一个时按钮不出现 —— 而不是点了弹个「不能删」。能点却没用最烦人 */
                            enabled = eras.size > 1 && !saving && editing == null,
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = tr(R.string.tl_delete))
                        }
                    }
                }
                if (editing == null) {
                    TextButton("+ " + tr(R.string.tl_eras), onClick = { failed = false; editing = Era(id = newId()) })
                } else {
                    val draft = editing!!
                    var name by remember(draft.id) { mutableStateOf(draft.name) }
                    var start by remember(draft.id) { mutableStateOf(draft.startAbsolute.toString()) }
                    Column(Modifier.fillMaxWidth()) {
                        TextField(
                            value = name, enabled = !saving,
                            onValueChange = { name = it },
                            label = tr(R.string.tl_era_name),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        TextField(
                            value = start, enabled = !saving,
                            onValueChange = { start = it.filter { c -> c.isDigit() || c == '-' } },
                            label = tr(R.string.tl_era_start),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            tr(R.string.tl_era_start_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val impacted = affected(draft)
                        if (impacted.isNotEmpty() && draft.startAbsolute.toString() != start) {
                            ReignHint(tr(R.string.reign_review, impacted.size), true)
                            affectedRows(impacted)
                        }
                        val change = remember(base, draft, name, start) {
                            start.toLongOrNull()?.let { year ->
                                EraChange.edit(base, draft.copy(name = name.trim().ifBlank { "…" }, startAbsolute = year))
                            }
                        }
                        val problems = remember(change, relations) { change?.problems(relations) }
                        preview(change)
                        showProblems(problems)
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            TextButton(tr(R.string.tl_cancel), { editing = null }, enabled = !saving)
                            TextButton(tr(R.string.tl_save), { save(requireNotNull(change)) },
                                enabled = !saving && !stale && problems?.empty == true && change?.affectedDays?.isEmpty() == true)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(tr(R.string.label_close), enabled = !saving, onClick = onDismiss) },
    )
}
