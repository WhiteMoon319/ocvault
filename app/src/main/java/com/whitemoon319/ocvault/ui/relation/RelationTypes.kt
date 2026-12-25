package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.ReignHint
import com.whitemoon319.ocvault.ui.timeline.ReignLink
import com.whitemoon319.ocvault.ui.timeline.stampText

/** Only the graph may migrate stored relationships. The draft editor can safely add a name. */
@Composable
internal fun AddRelationType(vm: VaultViewModel, catalog: TypeCatalog, close: () -> Unit, pick: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val name = input.trim()
    val plan = remember(catalog, name) { catalog.plan(TypeEdit.Add(name)) }
    val cancel = guardedExit(input.isNotEmpty(), busy, close = close)
    OpaqueTheme {
        OcDialog(onDismissRequest = cancel, title = { Text(tr(R.string.rel_type_add)) },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TextField(input, { input = it; failed = false }, Modifier.fillMaxWidth(), tr(R.string.rel_type_name), enabled = !busy, singleLine = true)
                    if (name in catalog.archived) ReignHint(tr(R.string.rt_reserved), true)
                    if (name in catalog.active) ReignHint(tr(R.string.rt_duplicate))
                    if (failed) ReignHint(tr(R.string.rt_changed), true)
                    ReignHint(tr(R.string.rt_scope))
                }
            },
            confirmButton = { TextButton(tr(R.string.rt_add), {
                if (!busy && plan != null) {
                    busy = true
                    vm.applyTypes(plan) { ok ->
                        busy = false; failed = !ok
                        if (ok) { pick(name); close() }
                    }
                }
            }, enabled = !busy && plan != null) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), cancel, enabled = !busy) })
    }

}

@Composable
internal fun RelationTypeManager(
    catalog: TypeCatalog, people: List<Oc>, axis: Timeline,
    applyChange: (TypePlan, (Boolean) -> Unit) -> Unit, close: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    var others by formValue { emptySet<String>() }
    // Never restore a previously approved plan. Rebuild it from the current catalog.
    var switchTo by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<TypePlan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val source = selected
    val shown = preview
    val target = if (input in catalog.active || input in catalog.archived) input else input.trim()
    val plan = remember(catalog, source, target, others) {
        if (source == null) catalog.plan(TypeEdit.Add(target))
        else catalog.plan(TypeEdit.Rename(setOf(source) + others, target))
    }
    fun reset(name: String? = null) {
        selected = name; input = ""; others = emptySet(); preview = null; failed = false
    }
    fun save(change: TypePlan?, stay: Boolean = false) {
        if (busy || change == null) return
        busy = true
        applyChange(change) { ok ->
            busy = false; failed = !ok
            if (ok && !stay) reset()
        }
    }
    val dirty = input.isNotEmpty() || others.isNotEmpty()
    val leave = guardedExit(dirty, busy) {
        val next = switchTo
        if (next != null || source != null) reset(next) else close()
        switchTo = null
    }
    fun back() {
        if (busy) return
        when {
            shown != null -> { preview = null; failed = false }
            else -> { switchTo = null; leave() }
        }
    }
    val stale = shown != null && shown != plan
    OpaqueTheme {
        OcDialog(onDismissRequest = ::back,
            title = { Text(when {
                shown != null -> tr(R.string.rt_preview)
                source != null -> tr(R.string.rt_edit_title, source)
                else -> tr(R.string.rt_manage)
            }) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    if (failed || stale && !busy) ReignHint(tr(R.string.rt_changed), true)
                    key(source, shown != null) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            when {
                                shown != null -> TypeImpact(shown, people, axis)
                                source == null -> {
                                    ReignHint(tr(R.string.rt_policy))
                                    TextField(input, { input = it; failed = false }, Modifier.fillMaxWidth(),
                                        tr(R.string.rel_type_name), enabled = !busy, singleLine = true)
                                    if (target in catalog.archived) ReignHint(tr(R.string.rt_reserved), true)
                                    if (target in catalog.active) ReignHint(tr(R.string.rt_duplicate))
                                    TextButton(tr(R.string.rt_add), { save(plan) }, enabled = plan != null && !busy)
                                    for (name in catalog.active) {
                                        ReignLink(tr(R.string.rt_used, name, catalog.uses[name] ?: 0)) { if (!busy) { switchTo = name; leave() } }
                                    }
                                    for (name in catalog.archived) {
                                        Text(tr(R.string.rt_archived, name))
                                        TextButton(tr(R.string.trash_restore), {
                                            save(catalog.plan(TypeEdit.Archive(name, false)), stay = true)
                                        }, enabled = !busy)
                                    }
                                }
                                else -> {
                                    val pos = catalog.active.indexOf(source)
                                    Text("${pos + 1} / ${catalog.active.size} · " + tr(R.string.rt_used, source, catalog.uses[source] ?: 0))
                                    Actions {
                                        TextButton(tr(R.string.ed_move_up), { save(catalog.plan(TypeEdit.Move(source, -1)), true) }, enabled = !busy && pos > 0)
                                        TextButton(tr(R.string.ed_move_down), { save(catalog.plan(TypeEdit.Move(source, 1)), true) }, enabled = !busy && pos in 0 until catalog.active.lastIndex)
                                        TextButton(tr(R.string.rt_archive), { save(catalog.plan(TypeEdit.Archive(source, true))) }, enabled = !busy && !dirty && pos >= 0)
                                    }
                                    Text(tr(R.string.rt_rename), style = MaterialTheme.typography.titleSmall)
                                    ReignHint(tr(R.string.rt_choose))
                                    TextField(input, { input = it; others = emptySet(); failed = false }, Modifier.fillMaxWidth(),
                                        tr(R.string.rt_target), enabled = !busy, singleLine = true)
                                    if (target in catalog.archived) ReignHint(tr(R.string.rt_reserved), true)
                                    if (others.isNotEmpty() && target !in catalog.active) ReignHint(tr(R.string.rt_multi))
                                    Actions {
                                        for (t in catalog.active) if (t != source) {
                                            OcFilterChip(selected = t == target, label = { Text(t) }, enabled = !busy,
                                                onClick = { input = t; others = others - t; failed = false })
                                        }
                                    }
                                    if (target in catalog.active && target != source) {
                                        ReignHint(tr(R.string.rt_extra))
                                        Actions {
                                            for (t in catalog.active) if (t != source && t != target) {
                                                OcFilterChip(selected = t in others, label = { Text(t) }, enabled = !busy,
                                                    onClick = { others = if (t in others) others - t else others + t })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when {
                    shown != null -> TextButton(tr(if (shown.merge) R.string.rt_merge else R.string.rt_confirm),
                        { save(shown) }, enabled = !busy && !stale && !failed)
                    source != null -> TextButton(tr(R.string.rt_preview), { preview = plan; failed = false }, enabled = !busy && plan != null)
                    else -> TextButton(tr(R.string.label_close), ::back, enabled = !busy)
                }
            },
            dismissButton = {
                if (source != null) TextButton(tr(if (shown != null) R.string.rt_previous else R.string.tl_cancel), ::back, enabled = !busy)
            })
    }

}

@Composable
private fun TypeImpact(plan: TypePlan, people: List<Oc>, axis: Timeline) {
    val edit = plan.edit as TypeEdit.Rename
    val names = remember(people, plan.projectId) { people.filter { it.projectId == plan.projectId }.associate { it.id to it.name } }
    val index = remember(axis) { BondIndex(axis) }
    Text(edit.sources.joinToString("、") + " → " + edit.target, style = MaterialTheme.typography.titleMedium)
    ReignHint(tr(if (plan.merge) R.string.rt_merge_rule else R.string.rt_rename_rule))
    Text(tr(R.string.rt_summary, plan.relations.size, plan.phaseCount, plan.viewCount))
    for (r in plan.relations) {
        Text(listOf(r.fromId, r.toId).joinToString(" → ") { names[it].orEmpty().ifBlank { it } } + " · #" + r.id.take(8))
        if (r.typeList.any { it in edit.sources }) {
            ReignHint(tr(R.string.bond_baseline) + " · " + r.typeList.joinToString("、") + " → " + plan.change(r).type)
        }
        for (p in r.phases) if (p.name in edit.sources) {
            val source = index.source(p.eventId)?.title.orEmpty()
            val date = index.date(p.eventId, p.since)?.let { stampText(axis.eras, it) }.orEmpty()
            val label = listOf(date, source, "#" + p.id.take(8)).filter { it.isNotBlank() }.joinToString(" · ")
            ReignHint(tr(R.string.rt_phase, label, p.name + " → " + edit.target))
        }
    }
    if (plan.viewCount > 0) Text(tr(R.string.rel_view), style = MaterialTheme.typography.titleSmall)
    for (v in plan.embedded) {
        val title = if (v.id == DEFAULT_RELATION_GRAPH_VIEW_ID) tr(R.string.rel_view_default) else v.name.ifBlank { v.id }
        ReignHint(title + " · " + v.typeFilter.joinToString("、") + " → " + plan.change(v).typeFilter.joinToString("、"))
    }
    for (v in plan.views) ReignHint(v.name.ifBlank { v.id } + " · " + v.typeFilter.joinToString("、") + " → " + plan.change(v).typeFilter.joinToString("、"))
}
