package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.article.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun orderWarning(issue: OrderIssue) = tr(when (issue) {
    OrderIssue.NoGap -> R.string.plan_gap
    OrderIssue.Missing -> R.string.plan_missing
    OrderIssue.InvalidDate -> R.string.plan_date_bad
    OrderIssue.Outside -> R.string.plan_outside
})

@Composable
internal fun PendingDesk(vm: VaultViewModel, axis: Timeline, close: () -> Unit, use: ((String) -> Unit)? = null) = OpaqueTheme {
    val index = remember(axis) { SceneIndex(axis) }
    val articles by vm.articles.collectAsStateWithLifecycle()
    val labels = axis.eventOptions().toMap()
    val drafts = axis.pendingEvents.map { it.id to it.title }.distinctLabels().toMap()
    var editing by writingDialogs(axis.projectId).pendingEdit
    val links = remember(articles, axis.projectId) {
        articles.filter { it.projectId == axis.projectId }.flatMap { a ->
            a.scenes.mapNotNull { it.eventId }.distinct().map { it to a }
        }.groupBy({ it.first }, { it.second })
    }
    OcDialog(onDismissRequest = close, title = { Text(tr(R.string.plan_pending)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item {
                ReignHint(tr(R.string.plan_hint))
                ReignLink("+ " + tr(R.string.plan_add)) { editing = axis to null }
            }
            items(axis.pendingEvents) { draft ->
                val valid = index.draft(draft.id) != null
                WorkDivider()
                Text(drafts[draft.id].orEmpty(), style = MaterialTheme.typography.titleMedium)
                OrderLabels(draft.order, labels)
                val issue = if (valid) index.problem(draft.order) else OrderIssue.Missing
                if (issue != null) ReignHint(orderWarning(issue), true)
                if (valid) {
                    if (use != null) ReignLink(tr(R.string.plan_use)) { use(draft.id) }
                    ReignLink(tr(R.string.plan_edit) + " · " + tr(R.string.plan_date)) { editing = axis to draft }
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close) })
    editing?.let { (shown, old) ->
        PendingForm(vm, shown, axis, old, links[old?.id].orEmpty(), close = { editing = null },
            review = { editing = axis to it }) { id ->
            editing = null
            if (use != null && id != null) use(id)
        }
    }
}

@Composable
private fun OrderLabels(bounds: EventOrder, labels: Map<String, String>) {
    bounds.afterId?.let { ReignHint(tr(R.string.plan_after) + " · " + (labels[it] ?: tr(R.string.plan_missing))) }
    bounds.beforeId?.let { ReignHint(tr(R.string.plan_before) + " · " + (labels[it] ?: tr(R.string.plan_missing))) }
}

private data class PendingConfirmation(val promote: Boolean, val links: List<Pair<String, String>>)

@Composable
private fun PendingForm(vm: VaultViewModel, shown: Timeline, live: Timeline, old: PendingEvent?, links: List<Article>,
    close: () -> Unit, review: (PendingEvent?) -> Unit, done: (String?) -> Unit) = OpaqueTheme {
    val fresh by formValue { PendingEvent() }
    val seed = old ?: fresh
    var draft by formValue { seed }
    var date by formValue<Stamp?> { null }
    var confirm by remember { mutableStateOf<PendingConfirmation?>(null) }
    var saving by remember { mutableStateOf(false) }
    var rejected by remember { mutableStateOf(false) }
    val exit = guardedExit(draft != seed || date != null, saving, close = close)
    val stale = shown != live
    val index = remember(live) { SceneIndex(live) }
    val options = live.eventOptions().filter { index.event(it.first) != null }
    val labels = options.toMap()
    val latest = index.draft(seed.id)
    val dated = index.event(seed.id)
    val issue = index.problem(draft.order, if (draft == old) date else null)
    val changed = draft != old
    val references = links.map { it.id to it.title }
    LaunchedEffect(stale, references) {
        if (stale || confirm?.links?.let { it != references } == true) confirm = null
    }
    fun save(next: PendingEvent?, stamp: Stamp?) {
        if (saving || stale) return
        saving = true
        vm.timelineEditor.editPending(PendingEdit(shown, old, next, stamp)) { ok ->
            saving = false
            if (ok) done(next?.id) else { rejected = true; confirm = null }
        }
    }
    OcDialog(onDismissRequest = exit, title = { Text(tr(if (old == null) R.string.plan_add else R.string.plan_edit)) }, text = {
        Column(Modifier.fillMaxWidth().heightIn(max = 450.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (stale) {
                ReignHint(tr(R.string.plan_review), true)
                if (old != null) {
                    Text(old.title + " · #" + old.id.takeLast(8))
                    OrderLabels(old.order, shown.eventOptions().toMap())
                }
                when {
                    dated != null -> Text(tr(R.string.plan_already) + " · " + labels[dated.id])
                    old != null && latest == null || old == null && index.has(seed.id) -> ReignHint(tr(R.string.work_gone), true)
                    else -> {
                        if (latest != null) {
                            Text(tr(R.string.work_review_new) + " · " + latest.title)
                            OrderLabels(latest.order, labels)
                        }
                        TextButton(tr(R.string.work_keep_draft), {
                            if (old != null && latest != null) draft = latest.review(old, draft)
                            rejected = false
                            confirm = null
                            review(latest)
                        }, enabled = !saving)
                    }
                }
            } else if (rejected) ReignHint(tr(R.string.work_changed), true)
            TextField(draft.title, { draft = draft.copy(title = it) }, Modifier.fillMaxWidth(), enabled = !saving,
                label = tr(R.string.plan_title), singleLine = true)
            OrderFields(draft.order, options, !saving) {
                draft = draft.copy(order = it)
                date = null
            }
            if (old != null && !changed) {
                StampField(tr(R.string.plan_date), date, live.eras, enabled = !saving) { date = it }
                ReignHint(tr(R.string.plan_links, links.size))
                links.forEach { ReignHint(it.title.ifBlank { tr(R.string.art_untitled) }) }
            }
            if (issue != null) ReignHint(orderWarning(issue), true)
            if (old != null) TextButton(tr(R.string.tl_delete), { confirm = PendingConfirmation(false, references) },
                enabled = !saving && !stale)
        }
    }, confirmButton = {
        if (changed) TextButton(tr(R.string.tl_save), { save(draft.copy(title = draft.title.trim()), null) },
            enabled = !saving && !stale && draft.title.isNotBlank() && issue == null)
        else TextButton(tr(R.string.plan_preview), { confirm = PendingConfirmation(true, references) },
            enabled = !saving && !stale && date != null && issue == null)
    }, dismissButton = { TextButton(tr(R.string.cancel), exit, enabled = !saving) })
    confirm?.takeIf { !stale && it.links == references && old != null }?.let { request ->
        val saved = requireNotNull(old)
        val promote = request.promote
        val affectedDays = remember(shown, saved, promote, date) {
            if (!promote) emptyList() else PendingEdit(shown, saved, saved, date).apply(shown)
                ?.let { shown.invalidatedDays(it) }.orEmpty()
        }
        val cancel = { if (!saving) confirm = null }
        OcDialog(onDismissRequest = cancel, title = { Text(saved.title + " · #" + saved.id.takeLast(8)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (promote) Text(TimelineMath.timelineStampLabel(shown.eras, requireNotNull(date)))
                else {
                    Text(tr(R.string.plan_remove, links.size))
                    if (changed || date != null) ReignHint(tr(R.string.remove_draft), true)
                }
                OrderWarning(shown.eras, affectedDays)
                OrderLabels(saved.order, labels)
                if (promote) ReignHint(tr(R.string.plan_links, links.size))
                links.forEach { ReignHint(it.title.ifBlank { tr(R.string.art_untitled) }) }
            }
        }, confirmButton = { TextButton(tr(if (promote) R.string.plan_promote else R.string.tl_delete), {
            if (promote) save(saved, date) else save(null, null)
        }, enabled = !saving && affectedDays.isEmpty()) }, dismissButton = { TextButton(tr(R.string.cancel), cancel, enabled = !saving) })
    }
}

@Composable
internal fun OrderFields(bounds: EventOrder, options: List<Pair<String, String>>, enabled: Boolean,
    change: (EventOrder) -> Unit) {
    var picking by remember { mutableStateOf<Int?>(null) }
    val labels = options.toMap()
    listOf(R.string.plan_after to bounds.afterId, R.string.plan_before to bounds.beforeId).forEach { (label, id) ->
        ReignLink(tr(label) + " · " + (if (id == null) tr(R.string.work_not_set) else labels[id] ?: tr(R.string.plan_missing))) {
            if (enabled) picking = label
        }
    }
    picking?.let { key ->
        fun set(id: String?) {
            change(if (key == R.string.plan_after) bounds.copy(afterId = id) else bounds.copy(beforeId = id))
            picking = null
        }
        WorkPicker(key, options, { picking = null }, R.string.plan_clear, { set(null) }) { set(it) }
    }
}
