package com.whitemoon319.ocvault.ui.relation

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.timeline.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun SourceHeader(q: FavoriteQuote) {
    Text(tr(if (q.source.group) R.string.dq_group else R.string.dq_solo, q.title, q.sequence),
        style = MaterialTheme.typography.titleSmall)
    if (q.anchor.eventId != null) ReignHint(com.whitemoon319.ocvault.ui.roleplay.frozenMoment(q.era, q.anchor))
    else ReignHint(tr(R.string.dq_source_time, stampText(listOf(q.era), q.anchor.stamp),
        tr(if (q.anchor.before) R.string.gp_before else R.string.gp_after)))
    ReignHint(tr(R.string.dq_heard, q.audience.joinToString()))
}

@Composable
private fun Original(q: FavoriteQuote) {
    SourceHeader(q)
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (q.input != null) Text("${q.partner}：${q.input}")
            Text("${q.speaker}：${q.text}")
        }
    }
}

@Composable
internal fun changeTitle(kind: ChangeKind, name: String) = tr(when (kind) {
    ChangeKind.Start -> R.string.bond_started
    ChangeKind.Phase -> R.string.bond_shift
    ChangeKind.End -> R.string.bond_stopped
}, name)

/** Keep only keys in the selection. Re-resolve the original on every emission, including unstars. */
@Composable
internal fun QuoteDialog(vm: VaultViewModel, request: QuoteRequest, names: Map<String, String>, close: () -> Unit) = key(request.relation.projectId, request.relation.id, request.slot) {
    val shelf by remember(request) { vm.observeQuotes(request) }.collectAsStateWithLifecycle(null)
    val r = request.relation
    val target = request.target
    val quotes = shelf?.favorites
    val bySource = remember(quotes) { quotes.orEmpty().associateBy { it.source } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val linked = tr(R.string.dq_saved)
    val unlinked = tr(R.string.dq_removed)
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // Save source identifiers only. Permission, side, quote text and the date check never survive recreation.
    var selected by formValue<DialogueSource?> { null }
    var removing by remember { mutableStateOf<DialogueLink?>(null) }
    val chosen = bySource[selected]
    val remove = removing
    val preview = selected != null || remove != null
    var side by remember(selected, chosen, names) { mutableStateOf<String?>(null) }
    var confirmed by remember(selected, chosen, names) { mutableStateOf(false) }
    val duplicate = chosen != null && request.links.any { it.sideId == side && it.source.lineId == chosen.source.lineId }
    val eras = request.axis.eras
    val sides = listOf(r.fromId, r.toId)
    val unknown = tr(R.string.red_span_stale)
    fun display(id: String): String {
        val name = names[id] ?: return unknown
        if (names[r.fromId] != names[r.toId]) return name
        return "$name · ${sides.indexOf(id) + 1}"
    }
    fun save(message: String, block: suspend () -> Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val ok = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            busy = false
            failed = !ok
            if (ok) {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                close()
            }
        }
    }
    val back = guardedExit(side != null || confirmed, busy) {
        if (preview) {
            selected = null; removing = null; failed = false
        } else close()
    }
    OpaqueTheme {
        OcDialog(onDismissRequest = back, title = {
            Text(tr(when {
                remove != null -> R.string.dq_remove
                selected != null -> R.string.dq_preview
                target == null -> R.string.dq_existing
                else -> R.string.dq_link
            }))
        }, text = {
            key(selected, remove) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    item {
                        Text(listOf(display(r.fromId), r.type, display(r.toId)).joinToString(" · "),
                            style = MaterialTheme.typography.titleMedium)
                        if (target != null) {
                            val event = request.axis.events.singleOrNull { it.id == target.eventId }
                            Text(listOfNotNull(changeTitle(target.slot.kind, target.name), event?.title,
                                stampText(eras, target.date)).filter(String::isNotBlank).joinToString(" · "))
                        }
                        if (failed || (shelf != null && quotes == null)) ReignHint(tr(R.string.rt_changed), true)
                        if (shelf == null) ReignHint(tr(R.string.ed_loading))
                    }
                    when {
                        remove != null -> item {
                            ReignHint(tr(R.string.dq_affected, display(remove.sideId)))
                            ReignHint(tr(R.string.dq_when, stampText(eras, remove.date)))
                            bySource[remove.source]?.let { Original(it) } ?: ReignHint(tr(R.string.dq_unavailable), true)
                            Text(tr(R.string.dq_remove_hint))
                        }
                        selected != null -> item {
                            if (shelf == null) return@item
                            if (chosen == null || target == null) ReignHint(tr(R.string.dq_unavailable), true)
                            else Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                Original(chosen)
                                ReignHint(tr(R.string.dq_rule))
                                Text(tr(R.string.dq_side))
                                Actions {
                                    for (person in sides) OcFilterChip(side == person, { side = person },
                                        { Text(display(person)) }, enabled = !busy)
                                }
                                if (duplicate) ReignHint(tr(R.string.dq_used), true)
                                Row(Modifier.fillMaxWidth().toggleable(confirmed, enabled = !busy, role = Role.Checkbox,
                                    onValueChange = { confirmed = it }).padding(vertical = Spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(confirmed, null, Modifier.padding(end = Spacing.sm), enabled = !busy)
                                    Text(tr(R.string.dq_confirm_date, stampText(eras, target.date)), Modifier.weight(1f))
                                }
                            }
                        }
                        else -> {
                            if (request.links.isNotEmpty()) item { Text(tr(R.string.dq_existing)) }
                            items(request.links) { link ->
                                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                    HorizontalDivider()
                                    val label = if (link.slot.kind == ChangeKind.Phase)
                                        r.phases.singleOrNull { it.id == link.slot.phaseId }?.name ?: tr(R.string.red_span_stale)
                                    else r.type
                                    Text(changeTitle(link.slot.kind, label) + " · " + tr(R.string.dq_affected, display(link.sideId)))
                                    ReignHint(tr(R.string.dq_when, stampText(eras, link.date)))
                                    if (!request.current(link)) ReignHint(tr(R.string.dq_stale), true)
                                    val original = bySource[link.source]
                                    if (original != null) Original(original)
                                    else if (shelf != null) ReignHint(tr(R.string.dq_unavailable), true)
                                    TextButton(tr(R.string.dq_remove), { removing = link; failed = false },
                                        enabled = shelf?.editable == true && !busy)
                                }
                            }
                            if (target != null && quotes != null) {
                                item {
                                    HorizontalDivider()
                                    Text(tr(R.string.dq_link), style = MaterialTheme.typography.titleMedium)
                                    ReignHint(tr(R.string.dq_scope))
                                    if (quotes.isEmpty()) ReignHint(tr(R.string.dq_missing))
                                }
                                items(quotes) { q ->
                                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                        SourceHeader(q)
                                        Text("${q.speaker}：${q.text}", maxLines = 2,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        TextButton(tr(R.string.dq_preview), { selected = q.source; failed = false })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }, confirmButton = {
            when {
                remove != null -> TextButton(tr(R.string.dq_remove), {
                    save(unlinked) { vm.unlinkQuote(r, remove) }
                }, enabled = !busy && shelf?.editable == true)
                selected != null -> TextButton(tr(R.string.dq_save), {
                    val who = side
                    if (chosen != null && who != null && confirmed && !duplicate) save(linked) { vm.linkQuote(request, chosen, who) }
                }, enabled = !busy && chosen != null && side != null && confirmed && !duplicate)
                else -> TextButton(tr(R.string.label_close), back, enabled = !busy)
            }
        }, dismissButton = {
            if (preview) TextButton(tr(R.string.label_cancel), back, enabled = !busy)
        })
    }

}
