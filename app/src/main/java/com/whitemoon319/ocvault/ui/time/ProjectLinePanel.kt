package com.whitemoon319.ocvault.ui.time

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable
internal fun LoadingLines(controller: ProjectLineController, state: LineState) {
    Box(Modifier.fillMaxSize().padding(Spacing.lg), contentAlignment = Alignment.Center) {
        if (state.problem == 0) androidx.compose.material3.CircularProgressIndicator()
        else Column {
            Text(tr(state.problem))
            TextButton(tr(R.string.trial_retry), controller::retry)
        }
    }
}

@Composable
internal fun LineNotices(controller: ProjectLineController, state: LineState) {
    val context = LocalContext.current
    if (state.problem != 0) LaunchedEffect(state.problem) {
        Toast.makeText(context, state.problem, Toast.LENGTH_LONG).show()
        if (state.problem != R.string.lines_changed) controller.dismiss()
    }
}

@Composable
internal fun ProjectLine.label(): String {
    val title = name.ifBlank { tr(R.string.trial_main) }
    return if (round == null) title else title + " · " + tr(R.string.mt_round, round.number)
}

@Composable
internal fun ProjectLine.kindLabel(): String = tr(when {
    round != null -> R.string.lines_kind_round
    independent -> R.string.lines_kind_independent
    base != null -> R.string.lines_kind_branch
    else -> R.string.lines_kind_main
})

@Composable
internal fun ProjectLine.origin(book: ProjectLines): String {
    if (independent) return tr(R.string.mt_parallel_hint)
    val fork = base ?: return ""
    val date = stampText(fork.past.eras, fork.cut.stamp)
    val moment = tr(if (fork.cut.before) R.string.lines_origin_before else R.string.lines_origin_after,
        originTitle.ifBlank { date })
    val parent = book.byHistory(fork.cut.history).label()
    return if (originTitle.isBlank()) "$parent · $moment" else "$parent · $date · $moment"
}

@Composable
internal fun ShelfEndings(vm: VaultViewModel, main: Timeline) {
    val state by vm.projectLines.state.collectAsStateWithLifecycle()
    val book = state.book?.takeIf { it.projectId == main.projectId } ?: return
    LineNotices(vm.projectLines, state)
    key(book.selected) { LineHeader(vm, state, book, main, shelf = true) }
}

@Composable
internal fun CurrentLineActions(line: ProjectLine, writable: Boolean, edit: () -> Unit, studio: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(line.label(), Modifier.testTag("current-line").align(Alignment.CenterVertically),
            style = MaterialTheme.typography.titleMedium)
        TextButton(tr(if (line.ending == null) R.string.trial_write else R.string.trial_edit),
            edit, Modifier.testTag("lines-edit"), writable)
        TextButton(tr(R.string.mt_home), studio, Modifier.testTag("desk-entry-Home"))
    }
}

@Composable
internal fun LineHeader(vm: VaultViewModel, state: LineState, book: ProjectLines,
    main: Timeline, shelf: Boolean = false, inline: Boolean = false) {
    val controller = vm.projectLines
    val line = book.active
    var dialog by rememberSaveable { mutableStateOf("") }
    var revision by rememberSaveable { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val dismiss = { dialog = "" }
    if (state.editingPaused) {
        Small(tr(R.string.mt_protected))
        StudioEntry(vm, Desk.File)
    } else if (state.storage == LineStorage.Conflict) Small(tr(R.string.mt_stop_legacy))
    if (inline) {
        Column(Modifier.fillMaxWidth().testTag("lines-panel")) {
            CurrentLineActions(line, state.canWrite,
                edit = { revision = null; dialog = "edit" }, studio = { dialog = "studio" })
            if (line.base != null && !main.projectId.startsWith("folio-demo-")) Small(line.origin(book))
            LineExtras(book, main)
            line.ending?.let { ending ->
                Text(ending.text, Modifier.fillMaxWidth().testTag("ending-preview").clickable { dialog = "drafts" }
                    .padding(vertical = 8.dp), style = type.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                EndingEffects(ending)
            }
            if (line.versions.isNotEmpty() || !line.base?.people.isNullOrEmpty()) Actions {
                if (line.versions.isNotEmpty()) TextButton(tr(R.string.trial_history), { dialog = "drafts" }, Modifier.testTag("lines-history"))
                if (!line.base?.people.isNullOrEmpty()) TextButton(tr(R.string.lines_base), { dialog = "people" })
            }
            if (state.problem == R.string.lines_changed) TextButton(tr(R.string.trial_retry), controller::retry)
            if (state.busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    } else Surface(Modifier.fillMaxWidth().testTag("lines-panel"), shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(if (shelf) R.string.lines_endings else R.string.trial_title), Modifier.weight(1f),
                    style = type.titleMedium, color = colors.primary)
                if (book.lines.size > 1) TextButton(tr(R.string.trial_compare), { dialog = "compare" },
                    Modifier.testTag("lines-compare"), !state.busy)
            }
            val visible = book.lines.filter { !it.local.archived || it.id == book.selected }
            if (visible.size > 1) {
                val row = rememberLazyListState()
                LaunchedEffect(line.id, visible.size) {
                    val position = visible.indexOf(line)
                    if (position >= 0) row.scrollToItem(position)
                }
                LazyRow(Modifier.fillMaxWidth().testTag("lines-switch"), state = row,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visible, key = { it.id }) { choice ->
                        OcFilterChip(selected = line == choice, onClick = {
                            if (line != choice) controller.run(book) { it.select(book, choice.id) }
                        }, label = { Text(choice.label(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.widthIn(max = 204.dp).testTag("select-${choice.id}"), enabled = !state.busy)
                    }
                }
            }
            if (line.base != null) {
                Text(line.origin(book), style = type.bodySmall, color = colors.onSurfaceVariant)
                if (!shelf && !line.independent) Text(tr(R.string.lines_fixed), style = type.bodySmall, color = colors.onSurfaceVariant)
            } else if (!shelf) {
                Text(tr(if (main.events.isEmpty()) R.string.lines_first else R.string.lines_start),
                    style = type.bodySmall, color = colors.onSurfaceVariant)
            }
            LineExtras(book, main)
            line.ending?.let { ending ->
                Text(ending.text, Modifier.fillMaxWidth().testTag("ending-preview").clickable { dialog = "drafts" },
                    style = type.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                EndingEffects(ending)
            }
            Actions {
                Button(onClick = { revision = null; dialog = "edit" }, modifier = Modifier.testTag("lines-edit"),
                    enabled = state.canWrite) {
                    Text(tr(if (line.ending == null) R.string.trial_write else R.string.trial_edit))
                }
                TextButton(tr(if (shelf) R.string.mt_scene else R.string.mt_home), { dialog = "studio" },
                    Modifier.testTag(if (shelf) "desk-shelf" else "desk-entry-Home"))
                if (line.versions.isNotEmpty()) TextButton(tr(R.string.trial_history), { dialog = "drafts" },
                    Modifier.testTag("lines-history"))
                if (!shelf && !line.base?.people.isNullOrEmpty()) TextButton(tr(R.string.lines_base), { dialog = "people" })
            }
            if (shelf) Text(tr(R.string.lines_share), style = type.labelSmall, color = colors.onSurfaceVariant)
            if (state.problem == R.string.lines_changed) {
                Text(tr(state.problem), color = colors.error, style = type.bodySmall)
                TextButton(tr(R.string.trial_retry), controller::retry)
            }
            if (state.busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    when (dialog) {
        "studio" -> StudioDialog(vm, book, main, if (shelf) Desk.Scene else Desk.Home, dismiss = dismiss)
        "edit" -> LineEditor(controller, book, revision, state.busy, state.canWrite, dismiss)
        "drafts" -> DraftsDialog(line, dismiss, state.canWrite) { revision = it; dialog = "edit" }
        "compare" -> CompareDialog(book, main, dismiss)
        "people" -> LineDialog(tr(R.string.lines_base), dismiss) {
            Text(line.origin(book), style = type.bodySmall)
            for (person in line.base?.people.orEmpty().values) {
                Text(listOf(person.name, person.role).filter(String::isNotBlank).joinToString(" · "), style = type.titleMedium)
                for (detail in listOf(person.countries.values, person.knowledge, person.chapters)) {
                    if (detail.isNotEmpty()) Text(detail.joinToString(" · "), style = type.bodyMedium)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
internal fun LineDialog(title: String, dismiss: () -> Unit, confirm: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    OpaqueTheme {
        OcDialog(onDismissRequest = dismiss, title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm), content = content)
            },
            dismissButton = if (confirm == null) null else ({ TextButton(tr(R.string.trial_cancel), dismiss) }),
            confirmButton = confirm ?: { TextButton(tr(R.string.label_close), dismiss, Modifier.testTag("lines-close")) })
    }
}

@Composable
internal fun ForkDialog(controller: ProjectLineController, book: ProjectLines, main: Timeline,
    event: TimelineEvent, busy: Boolean, dismiss: () -> Unit) {
    val axis = remember(book.active, main) { book.active.axis(main) }
    var name by rememberSaveable(event.id) { mutableStateOf("") }
    var before by rememberSaveable(event.id) { mutableStateOf(true) }
    val cut = remember(axis, event, before) { axis.cutAt(event, before) }
    val count = remember(axis, cut) { cut?.let(axis::inheritedCount) }
    val valid = book.accepts(name)
    LineDialog(tr(R.string.leaf_fork) + " · " + book.active.label(), { if (!busy) dismiss() }, confirm = {
        TextButton(tr(R.string.trial_fork_ok), {
            controller.run(book, dismiss) { it.fork(book, main, event, before, name) }
        }, Modifier.testTag("lines-create"), !busy && valid && cut != null)
    }) {
        Text(event.title.ifBlank { tr(R.string.ed_untitled) }, style = MaterialTheme.typography.titleMedium)
        Text(stampText(axis.eras, event.stamp), style = MaterialTheme.typography.bodySmall)
        Actions {
            for (value in listOf(true, false)) OcFilterChip(before == value, { before = value },
                { Text(tr(if (value) R.string.lines_before else R.string.lines_after)) },
                Modifier.testTag(if (value) "lines-before" else "lines-after"), enabled = !busy)
        }
        if (count == null) Text(tr(R.string.lines_order), color = MaterialTheme.colorScheme.error)
        else Text(tr(R.string.lines_summary, count, axis.events.size - count), style = MaterialTheme.typography.bodyMedium)
        TextField(name, { name = it }, Modifier.fillMaxWidth().testTag("lines-name"),
            label = tr(R.string.trial_fork_name), singleLine = true, enabled = !busy)
        if (!valid && name.isNotEmpty()) Text(tr(R.string.trial_name_bad), color = MaterialTheme.colorScheme.error)
        Text(tr(R.string.lines_limit), style = MaterialTheme.typography.bodySmall)
    }
}
