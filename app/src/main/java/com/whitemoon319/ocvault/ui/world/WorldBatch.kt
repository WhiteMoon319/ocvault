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

import com.whitemoon319.ocvault.ui.roleplay.Hint
import kotlinx.coroutines.CancellationException

@Composable
internal fun WorldBatch(vm: VaultViewModel, index: WorldIndex, packet: WorldPacket, owner: String,
    suggestions: List<WorldSuggestion>, close: () -> Unit, done: (Set<Int>) -> Unit) {
    val scope = rememberCoroutineScope()
    var drafts by remember { mutableStateOf(suggestions.map { WorldDraft(it,owner) }) }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val chosen = selected.sorted().map(drafts::get)
    fun created(type: ApprovalKind) = chosen.filter { it.type == type }.associate { it.id to it.label }
    val names = remember(index) { TargetKind.entries.associateWith(index::names) }
    val batch = remember(index,chosen) { runCatching { packet.approve(index, chosen) }.getOrNull() }
    val affectedDays = remember(batch) {
        batch?.let { it.axis.invalidatedDays(it.axis.copy(events = it.axis.events + it.events)) }.orEmpty()
    }
    OpaqueTheme {
        OcDialog(onDismissRequest = { if (!busy) close() }, title = { Text(tr(R.string.hub_batch)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Hint(tr(R.string.hub_batch_hint))
                    if (!busy) drafts.forEachIndexed { i, d ->
                        fun update(next: WorldDraft) {
                            drafts = drafts.toMutableList().also { it[i] = next }
                            error = false
                        }
                        HubCard(d.suggestion.label, tr(R.string.hub_evidence) + " " + d.suggestion.evidence.joinToString()) {
                            Text(d.suggestion.text)
                            OcFilterChip(i in selected, { selected = if (i in selected) selected - i else selected + i },
                                { Text(tr(R.string.hub_confirm)) })
                            if (i in selected) {
                                Actions {
                                    listOf(ApprovalKind.Entry to R.string.hub_new_entry, ApprovalKind.Person to R.string.hub_new_oc,
                                        ApprovalKind.Event to R.string.hub_new_event, ApprovalKind.Link to R.string.hub_link,
                                        ApprovalKind.Fact to R.string.hub_fact).forEach { (type, res) ->
                                        OcFilterChip(type == d.type, { update(d.copy(type=type, owner=owner, targetId=null)) },
                                            { Text(tr(res)) })
                                    }
                                }
                                TextField(d.label, { update(d.copy(label=it.take(120))) }, Modifier.fillMaxWidth(),
                                    singleLine=true, label=tr(R.string.hub_heading))
                                TextField(d.text, { update(d.copy(text=it.take(1200))) }, Modifier.fillMaxWidth(),
                                    minLines=2, label=tr(R.string.hub_body))
                                if (d.type == ApprovalKind.Entry)
                                    TextField(d.category, { update(d.copy(category=it.take(80))) }, Modifier.fillMaxWidth(),
                                        singleLine=true,label=tr(R.string.hub_category))
                                if (d.type == ApprovalKind.Event)
                                    StampField(tr(R.string.hub_now), d.stamp, index.timeline.eras) { update(d.copy(stamp=it)) }
                                if (d.type == ApprovalKind.Link) {
                                    HubPicker(tr(R.string.hub_owners),names.getValue(TargetKind.World) + created(ApprovalKind.Entry),d.owner) {
                                        val next = requireNotNull(it)
                                        update(d.copy(owner = next, targetId = d.targetId.takeUnless {
                                            d.target == TargetKind.World && it == next
                                        }))
                                    }
                                    Actions {
                                        TargetKind.entries.forEach { kind ->
                                            OcFilterChip(kind==d.target,{ update(d.copy(target=kind,targetId=null)) },{ Text(tr(kind.word)) })
                                        }
                                    }
                                    val extra = when (d.target) {
                                        TargetKind.World -> created(ApprovalKind.Entry)
                                        TargetKind.Oc -> created(ApprovalKind.Person)
                                        TargetKind.Event -> created(ApprovalKind.Event)
                                        TargetKind.Article -> emptyMap()
                                    }
                                    HubPicker(tr(R.string.hub_target),(names.getValue(d.target) + extra) - d.owner,d.targetId) {
                                        update(d.copy(targetId=it))
                                    }
                                }
                            }
                        }
                    }
                    if (batch != null) com.whitemoon319.ocvault.ui.timeline.OrderWarning(batch.axis.eras, affectedDays)
                    if (error) Text(tr(R.string.hub_changed),color=MaterialTheme.colorScheme.error)
                    if (selected.isNotEmpty() && batch == null) Hint(tr(R.string.hub_batch_invalid))
                    if (busy) Hint(tr(R.string.slice_loading))
                }
            },
            confirmButton = { TextButton(tr(R.string.hub_batch_save) + " · " + selected.size, {
                if (batch == null || busy) return@TextButton
                busy = true
                scope.launch {
                    try {
                        if (vm.currentProjectId.value == batch.axis.projectId && vm.timelineEditor.approveWorld(batch))
                            done(selected) else error = true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            },enabled = batch != null && affectedDays.isEmpty() && !busy) },
            dismissButton = { TextButton(tr(R.string.label_cancel),close,enabled = !busy) })
    }
}
