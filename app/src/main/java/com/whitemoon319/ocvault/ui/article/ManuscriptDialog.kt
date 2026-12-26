package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.ReignHint
import com.whitemoon319.ocvault.ui.timeline.ReignLink

@Composable
internal fun ManuscriptDialog(vm: VaultViewModel, work: StoryWork?, manuscript: List<Article>, axis: Timeline,
    names: Map<String, String>, close: () -> Unit, open: (String) -> Unit, clue: (WorkClue) -> Unit) = OpaqueTheme {
    val relations by vm.relations.collectAsStateWithLifecycle()
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val pid = axis.projectId
    val hasQuotes = remember(manuscript) { manuscript.any { a -> a.scenes.any { it.quote != null } } }
    val sources = if (!hasQuotes) emptySet() else {
        val quotes by remember(vm, pid) { vm.writingQuotes(pid) }.collectAsStateWithLifecycle(initialValue = null)
        quotes?.mapTo(mutableSetOf()) { it.source }
    }
    val notices = remember(work, manuscript, axis, names, worlds, relations, sources) {
        manuscriptCheck(work, manuscript, axis, names.keys, worlds.filter { it.projectId == pid }.mapTo(mutableSetOf()) { it.id },
            relations, sources)
    }
    OcDialog(onDismissRequest = close, title = { Text(tr(R.string.proof_menu)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 470.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item { ReignHint(tr(R.string.proof_hint)) }
            if (sources == null) item { ReignHint(tr(R.string.ed_loading)) }
            else if (notices.isEmpty()) item { Text(tr(R.string.proof_ok)) }
            items(notices) { note ->
                WorkDivider()
                ReignHint(tr(when (note.issue) {
                    ManuscriptIssue.Empty -> R.string.proof_blank
                    ManuscriptIssue.Untitled -> R.string.proof_missing_title
                    ManuscriptIssue.Unresolved -> R.string.work_pending
                    ManuscriptIssue.Early -> R.string.proof_early
                    ManuscriptIssue.MissingChapter -> R.string.work_chapter_gone
                    ManuscriptIssue.MissingEvent -> R.string.proof_missing_event
                    ManuscriptIssue.MissingPerson -> R.string.chapter_missing_cast
                    ManuscriptIssue.MissingWorld -> R.string.proof_missing_world
                    ManuscriptIssue.Pending -> R.string.plan_pending
                    ManuscriptIssue.InvalidOrder -> R.string.proof_invalid_order
                    ManuscriptIssue.MissingQuote -> R.string.scene_unavailable
                    ManuscriptIssue.Address -> R.string.proof_address
                }))
                val title = note.subject.ifBlank { tr(R.string.art_untitled) }
                val target = work?.clues?.firstOrNull { it.id == note.clue }
                when {
                    note.chapter != null -> ReignLink(title) { close(); open(note.chapter) }
                    target != null -> ReignLink(title) { close(); clue(target) }
                    else -> Text(title)
                }
                note.pair?.let { (from, to) -> ReignHint("${names[from]} → ${names[to]}") }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close) })
}

@Composable
internal fun ProofToggle(label: String, checked: Boolean, enabled: Boolean = true, toggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = toggle)
        .padding(vertical = Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(if (checked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ExportPreview(snapshot: ExportSelection, update: (ExportSelection) -> Unit,
    dismiss: () -> Unit, busy: Boolean = false, send: (String) -> Boolean) = OpaqueTheme {
    val selected = snapshot.selected
    val labels = snapshot.directory.chapterOptions().toMap()
    val count = tr(R.string.work_export_scope, selected.size, snapshot.directory.size)
    val ids = snapshot.chapters.mapTo(mutableSetOf()) { it.id }
    OcDialog(onDismissRequest = dismiss, title = { Text(tr(R.string.proof_preview)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            item {
                Text(count, style = MaterialTheme.typography.titleMedium)
                if (busy) ReignHint(tr(R.string.export_previous))
                ReignHint(tr(R.string.proof_skipped, snapshot.directory.size - selected.size, selected.count { it.body.isBlank() }))
                ReignLink(tr(if (snapshot.excluded.isEmpty()) R.string.proof_none else R.string.proof_all)) {
                    update(snapshot.copy(excluded = if (snapshot.excluded.isEmpty()) ids else emptySet()))
                }
            }
            items(snapshot.chapters, key = { it.id }) { a ->
                WorkDivider()
                val suffix = if (a.body.isBlank()) tr(R.string.proof_blank) else tr(R.string.art_words_n, a.wordCount)
                ProofToggle(labels[a.id].orEmpty() + " · " + suffix, a.id !in snapshot.excluded) { include ->
                    update(snapshot.copy(excluded = if (include) snapshot.excluded - a.id else snapshot.excluded + a.id))
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.proof_choose), { update(snapshot.copy(format = true)) }, enabled = !busy && selected.isNotEmpty()) },
        dismissButton = { TextButton(tr(R.string.cancel), dismiss) })
    if (snapshot.format && selected.isNotEmpty()) ExportDialog(count, busy,
        { if (send(it)) dismiss() }, { update(snapshot.copy(format = false)) })
}
