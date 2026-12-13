package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun KnowledgePanel(vm: VaultViewModel, archive: CharacterArchive, at: Stamp?, known: List<KnownFact>?) {
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<KnowledgeNote?>(null) }
    var adding by remember { mutableStateOf(false) }
    val timeline = archive.timeline
    val notes = remember(archive) {
        archive.knowledge.sortedBy { TimelineMath.orderKey(timeline.eras, it.fact.from) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(tr(R.string.slice_known), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Hint(tr(if (at == null) R.string.slice_known_base else R.string.slice_known_hint))
        if (at != null && known != null) {
            if (known.isEmpty()) Hint(tr(R.string.slice_known_empty))
            known.forEach { Text(kind(it.belief) + " · " + it.text) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            OcTextButtonEx(tr(R.string.slice_add), onClick = { adding = true })
            if (notes.isNotEmpty()) OcTextButtonEx(
                if (managing) tr(R.string.slice_close_notes) else tr(R.string.slice_manage, notes.size),
                onClick = { managing = !managing },
            )
        }
        if (managing) notes.forEach { note ->
            val fact = note.fact
            Column(Modifier.fillMaxWidth().clickable { editing = note }.padding(vertical = Spacing.sm)) {
                val end = fact.until?.let { stampText(timeline.eras, it) } ?: tr(R.string.slice_ongoing)
                Hint(kind(fact.belief) + " · " + stampText(timeline.eras, fact.from) + " → " + end)
                Text(fact.text)
                if (!remember(fact, timeline) { fact.validFor(timeline) })
                    Text(tr(R.string.slice_stale), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (adding || editing != null) {
        KnowledgeEditor(vm, archive, editing, at) { adding = false; editing = null }
    }
}

@Composable
private fun kind(belief: Boolean) = tr(if (belief) R.string.slice_belief else R.string.slice_fact)

@Composable
private fun KnowledgeEditor(
    vm: VaultViewModel, archive: CharacterArchive, old: KnowledgeNote?, at: Stamp?, close: () -> Unit,
) {
    val timeline = archive.timeline
    val eras = timeline.eras
    val initial = old?.fact
    val id = remember { old?.id ?: newId() }
    var text by remember { mutableStateOf(initial?.text.orEmpty()) }
    var belief by remember { mutableStateOf(initial?.belief ?: false) }
    var from by remember { mutableStateOf(initial?.from ?: at) }
    var until by remember { mutableStateOf(initial?.until) }
    var eventId by remember { mutableStateOf(initial?.eventId) }
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val events = remember(timeline) { TimelineMath.sorted(eras, timeline.events) }
    val source = events.firstOrNull { it.id == eventId }
    val digest = remember(source) { source?.digest() }
    val fact = from?.let { Perspective(text.trim(), it, until, belief, eventId, digest) }
    val rangeValid = remember(from, until, source, timeline, eventId) {
        val clock = from?.let { SliceClock(eras, SliceAnchor(it)) }
        clock != null && clock.valid(from, until) &&
            (eventId == null || (source != null && clock.includes(source.stamp)))
    }
    val valid = text.isNotBlank() && rangeValid

    fun submit(next: KnowledgeNote?) {
        if (busy) return
        busy = true
        scope.launch {
            val saved = try {
                vm.changeKnowledge(old, next)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            busy = false
            if (saved) close() else failed = true
        }
    }

    OcDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(tr(if (old == null) R.string.slice_add else R.string.slice_edit)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OcFilterChip(!belief, { belief = false }, { Text(kind(false)) })
                    OcFilterChip(belief, { belief = true }, { Text(kind(true)) })
                }
                TextField(text, { text = it }, Modifier.fillMaxWidth(), label = tr(R.string.slice_perspective), minLines = 2)
                Box {
                    OcTextButtonEx(source?.let { stampText(eras, it.stamp) + " " + it.title }
                        ?: tr(R.string.slice_source), onClick = { expanded = true })
                    OcDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        OcDropdownMenuItem(text = { Text(tr(R.string.slice_none)) },
                            onClick = { eventId = null; expanded = false })
                        events.forEach { event ->
                            OcDropdownMenuItem(text = { Text(stampText(eras, event.stamp) + " " + event.title) },
                                onClick = {
                                    eventId = event.id
                                    if (from == null) from = event.stamp
                                    expanded = false
                                })
                        }
                    }
                }
                if (source != null) Hint(listOf(source.action, source.note).filter(String::isNotBlank).joinToString("\n"))
                if (initial != null && !remember(timeline, initial) { initial.validFor(timeline) })
                    Text(tr(R.string.slice_stale), color = MaterialTheme.colorScheme.error)
                StampField(tr(R.string.slice_from), from, eras) { from = it }
                StampField(tr(R.string.slice_until), until, eras) { until = it }
                Hint(tr(R.string.slice_range_hint))
                if (failed) Text(tr(R.string.slice_failed), color = MaterialTheme.colorScheme.error)
                if (old != null) OcTextButtonEx(tr(R.string.label_delete), { confirmDelete = true },
                    enabled = !busy, contentColor = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.tl_save), {
                if (fact != null) submit(KnowledgeNote(id, archive.project.id, archive.subject.id, fact))
            }, enabled = valid && !busy)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), close, enabled = !busy) },
    )
    if (confirmDelete) OcDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr(R.string.slice_remove)) },
        confirmButton = { OcTextButtonEx(tr(R.string.label_delete), { confirmDelete = false; submit(null) }) },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirmDelete = false }) },
    )
}
