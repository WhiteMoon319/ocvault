package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun LazyListScope.knowledge(
    archive: CharacterArchive, at: Stamp?, known: List<KnownFact>?, managing: Boolean,
    toggle: () -> Unit, edit: (KnowledgeNote?) -> Unit,
) {
    val timeline = archive.timeline
    val notes = archive.knowledge
    item("knowledge-actions") {
        Actions {
            Button(onClick = { edit(null) }) { Text(tr(R.string.slice_add)) }
            if (notes.isNotEmpty()) OcTextButtonEx(
                if (managing) tr(R.string.slice_close_notes) else tr(R.string.slice_manage, notes.size), toggle)
        }
    }
    if (!managing || notes.isEmpty()) {
        item("known") {
            SectionTitle(tr(R.string.slice_known))
            Hint(tr(if (at == null) R.string.slice_known_base else R.string.slice_known_hint))
            if (at != null && known?.isEmpty() == true) Hint(tr(R.string.slice_known_empty))
        }
        if (at != null && known != null) items(known) { Entry(knowledgeLabel(it.mode), it.text) }
        return
    }
    item("all") {
        SectionTitle(tr(R.string.slice_knowledge))
        Hint(tr(R.string.slice_all_hint))
    }
    items(notes.sortedBy { TimelineMath.orderKey(timeline.eras, it.fact.from) }, key = { it.id }) { note ->
        val fact = note.fact
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr(R.string.slice_edit)) { edit(note) }
            .padding(vertical = Spacing.xs)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                val end = fact.until?.let { stampText(timeline.eras, it) } ?: tr(R.string.slice_ongoing)
                Hint(stampText(timeline.eras, fact.from) + " → " + end)
                Entry(knowledgeLabel(fact.effectiveMode), fact.text)
                fact.eventId?.let { id ->
                    timeline.events.firstOrNull { it.id == id }?.let {
                        Hint(tr(R.string.slice_event, it.title.ifBlank { stampText(timeline.eras, it.stamp) }))
                    }
                }
                if (!remember(fact, timeline) { fact.validFor(timeline) })
                    Text(tr(R.string.slice_stale), color = MaterialTheme.colorScheme.error)
            }
            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.padding(Spacing.sm))
        }
    }
}

@Composable
internal fun knowledgeLabel(mode: KnowledgeMode) = tr(when (mode) {
    KnowledgeMode.Known -> R.string.slice_fact
    KnowledgeMode.Belief -> R.string.slice_belief
    KnowledgeMode.Rumor -> R.string.slice_rumor
    KnowledgeMode.Secret -> R.string.slice_secret
})

@Composable
internal fun KnowledgeEditor(
    archive: CharacterArchive, old: KnowledgeNote?, at: Stamp?,
    onSubmit: suspend (KnowledgeNote?, KnowledgeNote?) -> Boolean, close: () -> Unit,
) {
    val timeline = archive.timeline
    val eras = timeline.eras
    val initial = old?.fact
    val id = rememberSaveable { old?.id ?: newId() }
    var text by rememberSaveable { mutableStateOf(initial?.text.orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(initial?.effectiveMode ?: KnowledgeMode.Known) }
    val start = initial?.from ?: at
    var fromValue by rememberSaveable { mutableStateOf(encodeStamp(start)) }
    var untilValue by rememberSaveable { mutableStateOf(encodeStamp(initial?.until)) }
    val from = remember(fromValue) { decodeStamp(fromValue) }
    val until = remember(untilValue) { decodeStamp(untilValue) }
    var discard by remember { mutableStateOf(false) }
    var eventId by rememberSaveable { mutableStateOf(initial?.eventId) }
    var reviewedDigest by rememberSaveable { mutableStateOf(initial?.eventDigest) }
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val events = remember(timeline) { TimelineMath.sorted(eras, timeline.events) }
    val source = events.firstOrNull { it.id == eventId }
    val sourceChanged = eventId != null && reviewedDigest != remember(source) { source?.digest() }
    val fact = from?.let {
        Perspective(text.trim(), it, until, mode == KnowledgeMode.Belief, eventId, reviewedDigest, mode)
    }
    val clock = remember(from, eras) { from?.let { SliceClock(eras, SliceAnchor(it)) } }
    val problem = when {
        clock == null -> R.string.slice_need_time
        !clock.valid(from, null) -> R.string.slice_invalid
        !clock.valid(from, until) -> R.string.slice_bad_range
        eventId != null && (source == null || !clock.includes(source.stamp)) -> R.string.slice_bad_event
        sourceChanged -> R.string.slice_stale
        else -> null
    }
    val valid = text.isNotBlank() && problem == null
    fun dismiss() {
        if (busy) return
        if (text != initial?.text.orEmpty() || mode != (initial?.effectiveMode ?: KnowledgeMode.Known) ||
            from != start || until != initial?.until || eventId != initial?.eventId ||
            reviewedDigest != initial?.eventDigest) discard = true
        else close()
    }

    fun submit(next: KnowledgeNote?) {
        if (busy) return
        busy = true
        scope.launch {
            val saved = try {
                onSubmit(old, next)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            busy = false
            if (saved) close() else failed = true
        }
    }

    OcDialog(
        onDismissRequest = ::dismiss,
        title = { Text(tr(if (old == null) R.string.slice_add else R.string.slice_edit)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Actions {
                    KnowledgeMode.entries.forEach { choice ->
                        OcFilterChip(mode == choice, { mode = choice }, { Text(knowledgeLabel(choice)) }, enabled = !busy)
                    }
                }
                if (mode == KnowledgeMode.Secret) Hint(tr(R.string.slice_secret_hint))
                TextField(text, { if (!busy) text = it }, Modifier.fillMaxWidth(), enabled = !busy, label = tr(R.string.slice_perspective), minLines = 2)
                Box {
                    OcTextButtonEx(source?.let { stampText(eras, it.stamp) + " " + it.title }
                        ?: tr(R.string.slice_source), onClick = { expanded = true }, enabled = !busy)
                    OcDropdownMenu(expanded = expanded && !busy, onDismissRequest = { expanded = false }) {
                        OcDropdownMenuItem(text = { Text(tr(R.string.slice_none)) },
                            onClick = { eventId = null; reviewedDigest = null; expanded = false })
                        events.forEach { event ->
                            OcDropdownMenuItem(text = { Text(stampText(eras, event.stamp) + " " + event.title) },
                                onClick = {
                                    eventId = event.id
                                    reviewedDigest = event.digest()
                                    if (from == null) fromValue = encodeStamp(event.stamp)
                                    expanded = false
                                })
                        }
                    }
                }
                if (source != null) Hint(listOf(source.action, source.note).filter(String::isNotBlank).joinToString("\n"))
                StampField(tr(R.string.slice_from), from, eras, enabled = !busy) { fromValue = encodeStamp(it) }
                StampField(tr(R.string.slice_until), until, eras, enabled = !busy) { untilValue = encodeStamp(it) }
                Hint(tr(R.string.slice_range_hint))
                if (problem != null && (from != null || text.isNotBlank()))
                    Text(tr(problem), color = MaterialTheme.colorScheme.error)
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
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), ::dismiss, enabled = !busy) },
    )
    if (discard) OcDialog(
        onDismissRequest = { discard = false },
        title = { Text(tr(R.string.slice_discard_question)) },
        confirmButton = { OcTextButtonEx(tr(R.string.slice_discard), close, contentColor = MaterialTheme.colorScheme.error) },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { discard = false }) },
    )
    if (confirmDelete) OcDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr(R.string.slice_remove)) },
        confirmButton = { OcTextButtonEx(tr(R.string.label_delete), { confirmDelete = false; submit(null) }) },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirmDelete = false }) },
    )
}
