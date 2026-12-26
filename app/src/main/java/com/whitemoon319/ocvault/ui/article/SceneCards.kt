package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.FavoriteQuote
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.*
import kotlin.math.roundToInt

@Composable
internal fun sceneLabels(axis: Timeline): Map<String, String> {
    val index = remember(axis) { SceneIndex(axis) }
    val pending = tr(R.string.plan_pending)
    return (axis.eventOptions().filter { index.event(it.first) != null } + axis.pendingEvents
        .filter { index.draft(it.id) != null }.map { it.id to "$pending · ${it.title}" }).distinctLabels().toMap()
}

@Composable
internal fun SceneCards(vm: VaultViewModel, a: Article, axis: Timeline, people: List<Oc>,
    saving: Boolean, newer: Article?, rejected: Boolean, missing: Boolean, canReview: Boolean, review: (() -> Unit) -> Unit,
    recover: () -> Unit, close: () -> Unit, inspect: (String) -> Unit,
    save: (List<ChapterScene>, () -> Unit) -> Unit) = OpaqueTheme {
    val state = rememberLazyListState()
    val cards = a.scenes
    val labels = sceneLabels(axis)
    val names = people.ocOptions().toMap()
    val dialogs = writingDialogs(a.id)
    var edit by dialogs.sceneEdit
    val exit = { if (!saving) close() }
    val blocked = saving || newer != null || missing
    val changes: @Composable () -> Unit = {
        if (missing) {
            ReignHint(tr(R.string.work_chapter_gone), true)
            TextButton(tr(R.string.scene_keep_copy), recover, enabled = !saving)
        } else if (rejected && newer == null) ReignHint(tr(R.string.scene_rejected), true)
        if (newer != null) {
            val original = edit?.first
            val mine = edit?.second
            val latest = newer.scenes.singleOrNull { it.id == mine?.id }
            ReignHint(tr(R.string.scene_review), true)
            Text(tr(R.string.work_review_new) + " · " + newer.title.ifBlank { tr(R.string.art_untitled) })
            if (newer.body != a.body) {
                val diff = remember(a.body, newer.body) { changedText(a.body, newer.body) }
                Text(tr(R.string.body_now) + " · " + diff.first.ifEmpty { tr(R.string.body_empty) })
                Text(tr(R.string.work_review_new) + " · " + diff.second.ifEmpty { tr(R.string.body_empty) })
            }
            if (original != null && latest != original) {
                if (latest == null) ReignHint(tr(R.string.work_gone), true) else {
                    Text(listOfNotNull(latest.title, latest.place, names[latest.viewpointId], labels[latest.eventId],
                        latest.note).filter(String::isNotBlank).joinToString(" · "))
                    latest.quote?.let { SceneQuote(vm, axis.projectId, it) }
                }
            } else if (newer.scenes != a.scenes) Text(newer.scenes.joinToString(" › ") { it.title })
            if (canReview) {
                val newCard = mine != null && (original == null && latest != null ||
                    original != null && (latest == null || latest.conflictsWith(original, mine)))
                TextButton(tr(if (newCard) R.string.scene_review_new else R.string.work_keep_draft), {
                    review {
                        if (mine != null) edit = when {
                            newCard -> null to mine.copy(id = newId())
                            latest != null && original != null -> latest to latest.review(original, mine)
                            else -> null to mine
                        }
                    }
                }, enabled = !saving)
            } else {
                ReignHint(tr(R.string.scene_body_conflict), true)
                TextButton(tr(R.string.scene_keep_copy), recover, enabled = !saving)
            }
        }
    }
    OcDialog(onDismissRequest = exit, title = { Text(tr(R.string.scene_list)) }, text = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (edit == null && (rejected || newer != null)) {
                Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) { changes() }
            }
            ReignHint(tr(if (cards.isEmpty()) R.string.scene_hint else R.string.scene_pick) + if (cards.size > 1) " · " + tr(R.string.scene_hint) else "")
            if (a.eventId != null) ReignHint(tr(R.string.scene_main) + " · " + (labels[a.eventId] ?: tr(R.string.plan_missing)))
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp), state = state) {
                itemsIndexed(cards, key = { i, card -> "$i-${card.id}" }) { i, card ->
                    var offset by remember(cards) { mutableFloatStateOf(0f) }
                    fun move(target: Int) {
                        if (!blocked && i != target) save(cards.moveScene(card.id, target)) {}
                    }
                    val drag = if (cards.size < 2 || blocked) Modifier else Modifier.pointerInput(cards, state) {
                        fun centers() = state.layoutInfo.visibleItemsInfo.map { it.index to (it.offset + it.size / 2f) }
                        detectDragGesturesAfterLongPress(onDrag = { change, amount ->
                            change.consume()
                            val visible = centers()
                            visible.firstOrNull { it.first == i }?.let { (_, start) ->
                                offset = (offset + amount.y).coerceIn(visible.first().second - start, visible.last().second - start)
                            }
                        }, onDragEnd = { move(dropIndex(centers(), i, offset)); offset = 0f }, onDragCancel = { offset = 0f })
                    }
                    Row(Modifier.fillMaxWidth().zIndex(if (offset == 0f) 0f else 1f)
                        .offset { IntOffset(0, offset.roundToInt()) }
                        .background(if (offset == 0f) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.primaryContainer)
                        .then(drag).padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Column(Modifier.fillMaxWidth().clickable(enabled = !saving) { edit = card to card }.padding(vertical = Spacing.sm)) {
                                Text("${i + 1}   ${card.title}", style = MaterialTheme.typography.titleMedium)
                                val info = listOfNotNull(card.place.takeIf { it.isNotBlank() },
                                    card.viewpointId?.let { names[it] ?: tr(R.string.chapter_missing_cast) })
                                if (info.isNotEmpty()) ReignHint(info.joinToString(" · "))
                                card.eventId?.let { ReignHint(labels[it] ?: tr(R.string.plan_missing), it !in labels) }
                            }
                            TextButton(tr(R.string.scene_source), { inspect(card.id) }, enabled = !saving)
                        }
                        if (cards.size > 1) Column {
                            IconButton({ move(i - 1) }, enabled = !blocked && i > 0) {
                                Icon(Icons.Outlined.KeyboardArrowUp, tr(R.string.scene_up))
                            }
                            IconButton({ move(i + 1) }, enabled = !blocked && i < cards.lastIndex) {
                                Icon(Icons.Outlined.KeyboardArrowDown, tr(R.string.scene_down))
                            }
                        }
                    }
                    WorkDivider()
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.scene_add), { edit = null to ChapterScene() }, enabled = !saving) },
        dismissButton = { TextButton(tr(R.string.label_close), exit, enabled = !saving) })
    edit?.let { (original, draft) ->
        val adding = original == null
        val seed = original ?: ChapterScene(id = draft.id)
        val stale = if (adding) cards.any { it.id == draft.id } else cards.singleOrNull { it.id == draft.id } != original
        SceneForm(vm, axis, seed, draft, { edit = original to it }, adding, people, labels, saving, stale || newer != null || missing, changes, { edit = null }) { next ->
            val list = if (adding) cards + listOfNotNull(next) else cards.mapNotNull { if (it.id == seed.id) next else it }
            save(list) { edit = null }
        }
    }
}

@Composable
private fun SceneForm(vm: VaultViewModel, axis: Timeline, seed: ChapterScene, draft: ChapterScene, edit: (ChapterScene) -> Unit,
    adding: Boolean, people: List<Oc>, labels: Map<String, String>, saving: Boolean, stale: Boolean,
    changes: @Composable () -> Unit, close: () -> Unit, save: (ChapterScene?) -> Unit) = OpaqueTheme {
    var pick by rememberSaveable(seed.id) { mutableStateOf<Int?>(null) }
    val exit = guardedExit(draft != seed, saving, close = close)
    val options = people.ocOptions()
    OcDialog(onDismissRequest = exit, title = { Text(tr(if (adding) R.string.scene_add else R.string.scene_list)) }, text = {
        Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            changes()
            TextField(draft.title, { edit(draft.copy(title = it)) }, Modifier.fillMaxWidth(),
                label = tr(R.string.scene_name), singleLine = true, enabled = !saving)
            TextField(draft.place, { edit(draft.copy(place = it)) }, Modifier.fillMaxWidth(),
                label = tr(R.string.scene_place), singleLine = true, enabled = !saving)
            val pov = draft.viewpointId?.let { options.toMap()[it] ?: tr(R.string.chapter_missing_cast) }
            ReignLink(tr(R.string.scene_pov) + " · " + (pov ?: tr(R.string.work_not_set))) { if (!saving) pick = R.string.scene_pov }
            val link = draft.eventId?.let { labels[it] ?: tr(R.string.plan_missing) }
            ReignLink(tr(R.string.plan_pick) + " · " + (link ?: tr(R.string.work_not_set))) { if (!saving) pick = R.string.plan_pick }
            ReignLink(tr(R.string.plan_pending)) { if (!saving) pick = R.string.plan_pending }
            ReignLink(tr(R.string.scene_quote)) { if (!saving) pick = R.string.scene_quote }
            draft.quote?.let { SceneQuote(vm, axis.projectId, it) }
            TextField(draft.note, { edit(draft.copy(note = it)) }, Modifier.fillMaxWidth(),
                label = tr(R.string.scene_note), minLines = 2, maxLines = 6, enabled = !saving)
            if (!adding && !stale) TextButton(tr(R.string.tl_delete), { pick = R.string.scene_delete }, enabled = !saving)
        }
    }, confirmButton = { TextButton(tr(R.string.tl_save), { save(draft.copy(title = draft.title.trim())) },
        enabled = !saving && !stale && draft.title.isNotBlank()) }, dismissButton = { TextButton(tr(R.string.cancel), exit, enabled = !saving) })
    LaunchedEffect(stale) { if (stale && pick == R.string.scene_delete) pick = null }
    val dismiss = { pick = null }
    when (pick) {
        R.string.scene_pov -> WorkPicker(R.string.scene_pov, options, dismiss, R.string.plan_clear,
            { edit(draft.copy(viewpointId = null)); dismiss() }) { edit(draft.copy(viewpointId = it)); dismiss() }
        R.string.plan_pick -> WorkPicker(R.string.plan_pick, labels.toList(), dismiss, R.string.plan_clear,
            { edit(draft.copy(eventId = null)); dismiss() }) { edit(draft.copy(eventId = it)); dismiss() }
        R.string.plan_pending -> PendingDesk(vm, axis, dismiss) { edit(draft.copy(eventId = it)); dismiss() }
        R.string.scene_quote -> SceneQuotePicker(vm, axis.projectId, dismiss) { edit(draft.copy(quote = it)); dismiss() }
        R.string.scene_delete -> if (!stale) OcDialog(onDismissRequest = dismiss,
            title = { Text(seed.title + " · #" + seed.id.takeLast(8)) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(tr(R.string.scene_delete))
                    if (draft != seed) ReignHint(tr(R.string.remove_draft), true)
                }
            },
            confirmButton = { TextButton(tr(R.string.tl_delete), { dismiss(); save(null) }) },
            dismissButton = { TextButton(tr(R.string.cancel), dismiss) })
    }
}

@Composable
private fun QuoteText(q: FavoriteQuote) {
    ReignHint(q.title + " · " + com.whitemoon319.ocvault.ui.roleplay.frozenMoment(q.era, q.anchor, q.source.group) + " · #" + q.sequence)
    q.input?.let { Text((q.partner ?: tr(R.string.scene_user)) + " · " + it) }
    Text(q.speaker + " · " + q.text)
}

@Composable
internal fun SceneQuote(vm: VaultViewModel, pid: String, source: DialogueSource) {
    val quotes by remember(vm, pid, source) { vm.writingQuotes(pid, source) }.collectAsStateWithLifecycle(initialValue = null)
    val match = quotes?.singleOrNull { it.source == source }
    if (match != null) QuoteText(match) else if (quotes != null) ReignHint(tr(R.string.scene_unavailable), true)
}

@Composable
private fun SceneQuotePicker(vm: VaultViewModel, pid: String, close: () -> Unit, select: (DialogueSource?) -> Unit) = OpaqueTheme {
    val quotes by remember(vm, pid) { vm.writingQuotes(pid) }.collectAsStateWithLifecycle(initialValue = emptyList())
    var choice by remember { mutableStateOf<DialogueSource?>(null) }
    val lookup = quotes.associateBy { it.source.digest }
    val options = lookup.map { (id, q) -> id to (q.title + " · " + q.speaker + " · #" + q.sequence) }
    WorkPicker(R.string.scene_quote, options, close, R.string.plan_clear, { select(null) },
        details = lookup.mapValues { it.value.text.take(96) }) { choice = lookup[it]?.source }
    choice?.let { source ->
        val q = quotes.singleOrNull { it.source == source }
        OcDialog(onDismissRequest = { choice = null }, title = { Text(tr(R.string.scene_check)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (q == null) ReignHint(tr(R.string.scene_unavailable), true) else QuoteText(q)
                ReignHint(tr(R.string.scene_excerpt))
            }
        }, confirmButton = { TextButton(tr(R.string.scene_adopt), { select(source) }, enabled = q != null) },
            dismissButton = { TextButton(tr(R.string.cancel), { choice = null }) })
    }
}
