package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

internal val NoteKind.word get() = when (this) {
    NoteKind.Identity -> R.string.hub_identity
    NoteKind.Link -> R.string.hub_link
    NoteKind.Fact -> R.string.hub_fact
    NoteKind.Rule -> R.string.hub_rule
    NoteKind.Alias -> R.string.hub_alias
    NoteKind.Summary -> R.string.hub_summary
    NoteKind.Template -> R.string.hub_template
}

internal val TargetKind.word get() = when (this) {
    TargetKind.World -> R.string.hub_world
    TargetKind.Oc -> R.string.hub_person
    TargetKind.Article -> R.string.hub_doc
    TargetKind.Event -> R.string.hub_time
}

internal val WorldIssue.word get() = when (this) {
    WorldIssue.Missing -> R.string.hub_missing
    WorldIssue.Source -> R.string.hub_source_changed
    WorldIssue.Interval -> R.string.hub_interval
    WorldIssue.Pending -> R.string.hub_pending
    WorldIssue.Duplicate -> R.string.hub_duplicate
    WorldIssue.Empty -> R.string.hub_incomplete
    WorldIssue.Overlap -> R.string.hub_overlap
    WorldIssue.Collision -> R.string.hub_collision
    WorldIssue.Causality -> R.string.hub_causality
    WorldIssue.Section -> R.string.hub_section_missing
    WorldIssue.Era -> R.string.hub_era
}

internal fun WorldIndex.names(type: TargetKind): Map<String,String> = when (type) {
    TargetKind.World -> entries.mapValues { it.value.title }
    TargetKind.Oc -> cast.mapValues { it.value.name }
    TargetKind.Event -> events.filterValues { !foreign(it) }.mapValues { it.value.title.ifBlank { it.value.action } }
    TargetKind.Article -> articles.mapValues { it.value.title }
}

@Composable
internal fun HubPicker(label: String, options: Map<String,String>, value: String?, clear: Boolean = false,
    pick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val caption = if (value == null) tr(R.string.hub_choose) else options[value]?.ifBlank { value.take(8) }
        ?: tr(R.string.hub_missing)
    TextButton("$label · $caption", { open = true })
    if (!open) return
    var query by remember { mutableStateOf("") }
    val rows = remember(options, query) {
        options.entries.filter { it.value.contains(query, true) || it.key.contains(query,true) }.sortedBy { it.value }
    }
    OpaqueTheme {
        OcDialog(onDismissRequest = { open = false }, title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TextField(query, { query = it }, Modifier.fillMaxWidth(), label = tr(R.string.hub_search), singleLine = true)
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(rows, key = { it.key }) { row ->
                            Text(row.value.ifBlank { tr(R.string.ed_untitled) } + " · " + row.key.take(8),
                                Modifier.fillMaxWidth().clickable { pick(row.key); open = false }.padding(14.dp))
                        }
                        if (rows.isEmpty()) item { Text(tr(R.string.hub_empty)) }
                    }
                }
            },
            confirmButton = { TextButton(tr(R.string.label_cancel), { open = false }) },
            dismissButton = { if (clear) TextButton(tr(R.string.hub_clear), { pick(null); open = false }) })
    }
}

@Composable
internal fun WorldNoteEditor(vm: VaultViewModel, index: WorldIndex, initial: WorldNote, old: WorldNote?,
    close: () -> Unit, save: (suspend (WorldNote) -> Boolean)? = null) {
    var n by remember(initial.id) { mutableStateOf(initial) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val names = remember(index) { TargetKind.entries.associateWith(index::names) }
    val issue = index.issue(n)
    fun submit() {
        if (busy) return
        busy = true
        val snapshot = n
        scope.launch {
            val ok = runCatching {
                if (deleting) vm.changeWorldNote(old, null)
                else save?.invoke(snapshot) ?: vm.changeWorldNote(old, snapshot)
            }.getOrDefault(false)
            busy = false
            failed = !ok
            if (ok) close()
        }
    }
    OpaqueTheme {
        OcDialog(onDismissRequest = { if (!busy) close() },
            title = { Text(tr(when {
                deleting -> R.string.hub_delete
                old == null && n.kind == NoteKind.Link -> R.string.hub_add_link
                else -> R.string.hub_manage
            })) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (failed) Text(tr(R.string.hub_changed), color = MaterialTheme.colorScheme.error)
                    if (deleting) { Text(n.label); return@Column }
                    if (old == null && initial.image == null) Actions {
                        NoteKind.entries.filter { save == null || it != NoteKind.Template }.forEach { type ->
                            OcFilterChip(type == n.kind, {
                                if (type != n.kind) n = initial.copy(kind = type, label = n.label, text = n.text,
                                    ownerId = n.ownerId, target = if (type == NoteKind.Identity) TargetKind.Oc else TargetKind.World.takeIf { type == NoteKind.Link }, targetId = null)
                            }, { Text(tr(type.word)) })
                        }
                    } else Text(tr(n.kind.word))
                    if (save == null) HubPicker(tr(R.string.hub_owners), names.getValue(TargetKind.World), n.ownerId) {
                        val owner = requireNotNull(it)
                        n = n.copy(ownerId = owner, cover = n.cover && owner == index.root.id,
                            targetId = n.targetId.takeUnless { n.target == TargetKind.World && it == owner })
                    }
                    TextField(n.label, { n = n.copy(label = it) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = tr(if (n.kind == NoteKind.Link) R.string.hub_label_hint else R.string.hub_heading))
                    if (n.kind == NoteKind.Identity) {
                        Text(tr(R.string.hub_identity_hint))
                        HubPicker(tr(R.string.hub_target), names.getValue(TargetKind.Oc), n.targetId) {
                            n = n.copy(targetId = it, confirmed = false)
                        }
                    }
                    if (n.kind == NoteKind.Link) {
                        Actions {
                            TargetKind.entries.forEach { t ->
                                OcFilterChip(n.target == t, { if (n.target != t) n = n.copy(target = t, targetId = null) },
                                    { Text(tr(t.word)) })
                            }
                        }
                        val t = n.target ?: TargetKind.World
                        HubPicker(tr(R.string.hub_target), if (t == TargetKind.World) names.getValue(t) - n.ownerId
                            else names.getValue(t), n.targetId) { n = n.copy(target = t, targetId = it) }
                        Actions {
                            listOf(R.string.hub_forward, R.string.hub_reverse, R.string.hub_mutual).forEachIndexed { i, res ->
                                OcFilterChip(i == (if (n.reverse) 1 else if (n.mutual) 2 else 0),
                                    { n = n.copy(reverse = i == 1, mutual = i == 2) }, { Text(tr(res)) })
                            }
                        }
                    }
                    n.image?.let { WorldPicture(it, n.label) }
                    if (save == null && n.image == null && n.kind !in setOf(NoteKind.Link, NoteKind.Alias, NoteKind.Template))
                        ImportNoteText { text -> n = n.copy(text = (n.text + "\n" + text).trim()) }
                    TextField(n.text, { n = n.copy(text = it) }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 10,
                        label = tr(if (n.kind == NoteKind.Template) R.string.hub_template_fields else R.string.hub_body))
                    if (n.image != null && n.ownerId == index.root.id) {
                        OcFilterChip(n.cover, { n = n.copy(cover = !n.cover) }, { Text(tr(R.string.hub_cover)) })
                    }
                    if (n.kind != NoteKind.Template) {
                        if (save == null) {
                            HubPicker(tr(R.string.hub_source), names.getValue(TargetKind.Article), n.sourceId, true) {
                                n = n.copy(sourceId = it, sourceHash = it?.let(index.articles::get)?.evidenceHash(), confirmed = false)
                            }
                            HubPicker(tr(R.string.hub_event), names.getValue(TargetKind.Event), n.eventId, true) {
                                n = n.copy(eventId = it, since = null)
                            }
                            if (n.eventId == null) StampField(tr(R.string.hub_since), n.since, index.timeline.eras) {
                                n = n.copy(since = it)
                            }
                            StampField(tr(R.string.hub_until), n.until, index.timeline.eras) { n = n.copy(until = it) }
                        }
                        OcFilterChip(n.confirmed, { n = n.copy(confirmed = !n.confirmed) }, { Text(tr(R.string.hub_confirm)) })
                    }
                    val blankDraft = old == null && save == null && n == initial && n.label.isBlank()
                    if (issue != null && !blankDraft) Text(tr(if (n.validShape()) issue.word else R.string.hub_invalid),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (old != null) TextButton(tr(R.string.ed_delete), { deleting = true }, enabled = !busy)
                }
            },
            confirmButton = {
                TextButton(tr(if (deleting) R.string.hub_delete else R.string.hub_save), ::submit,
                    enabled = !busy && (deleting || issue == null && (save == null || n.confirmed)))
            }, dismissButton = {
                TextButton(tr(R.string.label_cancel), { if (deleting) deleting = false else close() }, enabled = !busy)
            })
    }
}
