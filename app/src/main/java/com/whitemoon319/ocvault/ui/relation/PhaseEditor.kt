package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.*

@Composable
internal fun issueText(issue: BondIssue) = tr(when (issue) {
    BondIssue.Missing -> R.string.red_span_stale_hint
    BondIssue.Reversed -> R.string.bond_reverse
    BondIssue.Outside -> R.string.bond_outside
    BondIssue.Collision -> R.string.bond_duplicate
    BondIssue.Invalid -> R.string.bond_invalid
})

@Composable
internal fun PhaseList(r: Relation, axis: Timeline, from: String, to: String, catalog: TypeCatalog, update: (Relation) -> Unit) {
    val index = remember(axis) { BondIndex(axis) }
    val history = remember(r, index) { index.history(r) }
    var editing by formValue<RelationPhase?> { null }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(tr(R.string.bond_stage), style = MaterialTheme.typography.titleMedium)
        ReignHint(tr(R.string.bond_rule))
        history.issue?.let { ReignHint(issueText(it) + " " + tr(R.string.bond_check), true) }
        for ((p, date) in history.points) {
            val start = date?.let { stampText(axis.eras, it) } ?: tr(R.string.red_span_stale)
            val source = index.source(p.eventId)?.title.orEmpty()
            ReignLink(listOf(start, source, p.name).filter(String::isNotBlank).joinToString(" · ")) { editing = p }
        }
        TextButton(tr(R.string.bond_change), { editing = RelationPhase() })
    }
    editing?.let { original -> key(original.id) {
        val existing = r.phases.any { it.id == original.id }
        var p by formValue { original }
        var choose by rememberSaveable { mutableStateOf(false) }
        var drop by remember { mutableStateOf(false) }
        val close = guardedExit(p != original, false) { editing = null }
        val others = r.phases.filterNot { it.id == p.id }
        val label = catalog.stageName(p.name, original.name.takeIf { existing })
        val candidate = r.copy(phases = others + p.copy(name = label ?: p.name))
        val next = index.history(candidate)
        val issue = if (p.eventId == null && p.since == null) BondIssue.Invalid else next.issue
        val bound = index.source(p.eventId)
        OpaqueTheme {
            OcDialog(onDismissRequest = close, title = { Text(tr(R.string.bond_stage)) },
                text = {
                    Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(p.name, { p = p.copy(name = it) }, Modifier.fillMaxWidth(), tr(R.string.bond_stage_name), singleLine = true)
                        if (label == null) ReignHint(tr(R.string.rt_reserved), true)
                        StampField(tr(R.string.bond_start), index.date(p.eventId, p.since), axis.eras) {
                            p = p.copy(since = it, eventId = null)
                        }
                        TextButton(when {
                            p.eventId == null -> tr(R.string.red_since_event)
                            bound == null -> tr(R.string.red_span_stale)
                            else -> tr(R.string.red_span_event_bound, bound.title.ifBlank { tr(R.string.ed_untitled) })
                        }, { choose = true })
                        if (issue != null) ReignHint(issueText(issue), issue != BondIssue.Invalid)
                        ReignHint(tr(R.string.bond_rule))
                        TextField(p.fromAddress, { p = p.copy(fromAddress = it) }, Modifier.fillMaxWidth(), tr(R.string.bond_address, from, to), singleLine = true)
                        TextField(p.fromView, { p = p.copy(fromView = it) }, Modifier.fillMaxWidth(), tr(R.string.red_view_how, from, to), minLines = 2)
                        TextField(p.toAddress, { p = p.copy(toAddress = it) }, Modifier.fillMaxWidth(), tr(R.string.bond_address, to, from), singleLine = true)
                        TextField(p.toView, { p = p.copy(toView = it) }, Modifier.fillMaxWidth(), tr(R.string.red_view_how, to, from), minLines = 2)
                        if (existing) OcTextButtonEx(tr(R.string.tl_delete), { drop = true }, contentColor = MaterialTheme.colorScheme.error)
                    }
                },
                confirmButton = { TextButton(tr(R.string.tl_save), { update(candidate); editing = null }, enabled = issue == null && label != null) },
                dismissButton = { TextButton(tr(R.string.tl_cancel), close) })
            if (choose) SpanEventPicker(axis.events, axis.eras, { choose = false }) { id ->
                if (id != p.eventId) p = p.copy(since = null, eventId = id)
                choose = false
            }
            if (drop) OcDialog(onDismissRequest = { drop = false }, title = { Text(tr(R.string.tl_delete)) },
                text = {
                    val date = index.date(original.eventId, original.since)?.let { stampText(axis.eras, it) }
                        ?: tr(R.string.red_span_stale)
                    val count = r.dialogueLinks.count { it.slot == ChangeSlot(ChangeKind.Phase, original.id) }
                    val stage = original.name.ifBlank { tr(R.string.ed_untitled) }
                    val label = tr(R.string.bond_pair, from, to) + " · $stage · #${original.id.take(8)}"
                    Text(tr(R.string.bond_drop, label, date, count),
                        Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
                },
                confirmButton = { TextButton(tr(R.string.tl_delete), { update(r.copy(phases = others)); editing = null }) },
                dismissButton = { TextButton(tr(R.string.tl_cancel), { drop = false }) })
        }
    } }
}
