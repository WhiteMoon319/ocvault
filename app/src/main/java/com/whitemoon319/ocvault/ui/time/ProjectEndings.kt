package com.whitemoon319.ocvault.ui.time

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import kotlinx.coroutines.*

@Composable
private fun effects(value: Outcome): String {
    val flags = mutableListOf<String>()
    if (value.death) flags.add(tr(R.string.trial_death))
    if (value.allianceEnds) flags.add(tr(R.string.trial_break))
    if (value.fall) flags.add(tr(R.string.trial_fall))
    return flags.joinToString(" · ")
}

@Composable
internal fun EndingEffects(value: Outcome) {
    val flags = effects(value)
    if (flags.isNotEmpty()) Text(flags, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun LineEditor(controller: ProjectLineController, book: ProjectLines, revision: String?,
    busy: Boolean, writable: Boolean, close: () -> Unit) {
    val line = book.active
    val seed = line.versions.find { it.id == revision }?.value ?: line.ending ?: Outcome("", false, false, false)
    var text by rememberSaveable { mutableStateOf(seed.text) }
    var death by rememberSaveable { mutableStateOf(seed.death) }
    var ended by rememberSaveable { mutableStateOf(seed.allianceEnds) }
    var fall by rememberSaveable { mutableStateOf(seed.fall) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val value = Outcome(text, death, ended, fall)
    val leave = { if (!busy) { if (value == seed) close() else discard = true } }
    LineDialog(line.label(), leave, confirm = {
        TextButton(tr(R.string.trial_save, line.label()), {
            controller.run(book, close) { it.write(book, value) }
        }, Modifier.testTag("lines-save"), writable && value != line.ending && text.validStoryText() && text.length <= 12000)
    }) {
        TextField(text, { text = it }, Modifier.fillMaxWidth().testTag("lines-text"),
            label = tr(R.string.trial_field), minLines = 4, maxLines = 10, enabled = writable)
        Text("${text.length} / 12000", style = MaterialTheme.typography.labelSmall,
            color = if (text.length > 12000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        if (book.projectId == Treaty.project) Actions {
            OcFilterChip(death, { death = !death }, { Text(tr(R.string.trial_death)) }, enabled = !busy)
            if (line.base == null || "bond" in line.base.people["a"]?.bonds.orEmpty() || ended) {
                OcFilterChip(ended, { ended = !ended }, { Text(tr(R.string.trial_break)) }, enabled = !busy)
            }
            OcFilterChip(fall, { fall = !fall }, { Text(tr(R.string.trial_fall)) }, enabled = !busy)
        }
        Text(tr(R.string.lines_limit), style = MaterialTheme.typography.bodySmall)
    }
    if (discard) OpaqueTheme {
        OcDialog(onDismissRequest = { discard = false }, title = { Text(tr(R.string.trial_discard)) },
            confirmButton = { TextButton(tr(R.string.trial_leave), close) },
            dismissButton = { TextButton(tr(R.string.trial_stay), { discard = false }) })
    }
}

@Composable
internal fun DraftsDialog(line: ProjectLine, close: () -> Unit, writable: Boolean, choose: (String) -> Unit) {
    LineDialog(line.label() + " · " + tr(R.string.trial_history), close) {
        for (i in line.versions.indices.reversed()) {
            val draft = line.versions[i]
            Text(tr(R.string.trial_revision, i + 1), style = MaterialTheme.typography.titleSmall)
            Text(draft.value.text, style = MaterialTheme.typography.bodyMedium)
            EndingEffects(draft.value)
            if (writable && i != line.versions.lastIndex) TextButton(tr(R.string.trial_use_old), { choose(draft.id) },
                Modifier.testTag("draft-$i"))
            HorizontalDivider()
        }
    }
}

@Composable
private fun Summary(book: ProjectLines, line: ProjectLine, main: Timeline, modifier: Modifier = Modifier, current: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(14.dp),
        color = if (current) colors.surfaceContainerHighest else colors.surfaceContainerHigh) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(line.kindLabel(), style = MaterialTheme.typography.labelSmall, color = colors.primary)
                Text(line.label(), style = MaterialTheme.typography.titleMedium, color = colors.primary)
            }
            if (line.base != null) Text(line.origin(book), style = MaterialTheme.typography.bodySmall)
            val axis = line.axis(main)
            for (event in axis.chronological()) {
                val stamp = TimelineMath.timelineStampLabel(axis.eras, event.stamp)
                val title = event.title.ifBlank { stamp }
                Text(if (title == stamp) "· $stamp" else "· $stamp · $title", style = MaterialTheme.typography.bodySmall)
            }
            if (line.clips.isNotEmpty()) Text(
                "· " + tr(R.string.lines_clipped_count, line.clips.sumOf { it.events.size }),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            HorizontalDivider()
            Text(line.ending?.text ?: tr(R.string.trial_empty), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("compared-${line.id}"))
            line.ending?.let { EndingEffects(it) }
        }
    }
}

@Composable
internal fun CompareDialog(book: ProjectLines, main: Timeline, close: () -> Unit) {
    LineDialog(tr(R.string.folio_compare), close) {
        Text(tr(R.string.lines_overview_count, book.lines.size),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            book.lines.forEach { line ->
                Summary(book, line, main, Modifier.fillMaxWidth(), current = line.id == book.selected)
            }
        }
        ExportLines(book, main)
    }
}

@Composable
private fun ExportLines(book: ProjectLines, main: Timeline) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val names = book.lines.map { it.label() }
    val origins = book.lines.map { it.origin(book) }
    val flags = book.lines.map { line -> line.versions.map { effects(it.value) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
                        for ((i, line) in book.lines.withIndex()) {
                            out.appendLine("● " + names[i]).appendLine(origins[i])
                            val axis = line.axis(main)
                            for (e in axis.chronological()) {
                                out.appendLine(TimelineMath.timelineStampLabel(axis.eras, e.stamp) + " · " + e.title)
                                if (e.action.isNotBlank()) out.appendLine(e.action)
                                if (e.note.isNotBlank()) out.appendLine(e.note)
                            }
                            for ((j, draft) in line.versions.withIndex()) {
                                out.appendLine().appendLine("#${j + 1}  " + flags[i][j]).appendLine(draft.value.text)
                            }
                            out.appendLine()
                        }
                    }
                }
                R.string.lines_exported
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { R.string.trial_failed }
            Toast.makeText(context, result, Toast.LENGTH_LONG).show()
        }
    }
    Text(tr(R.string.lines_text_file), style = MaterialTheme.typography.bodySmall)
    TextButton(tr(R.string.lines_export), { picker.launch("timelines.txt") })
}
