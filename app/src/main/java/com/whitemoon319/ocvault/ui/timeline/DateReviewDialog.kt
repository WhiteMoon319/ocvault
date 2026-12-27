package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.DateReviewSource
import com.whitemoon319.ocvault.ui.TimelineEditor
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.formDigest
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.roleplay.pointLabel
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private val revisionJson = Json { encodeDefaults = true }

// No result yet means loading. A completed check with no value means the input is stale.
private data class Checked<out T>(val result: T?)

@Composable
internal fun DateReviewDialog(
    source: DateReviewSource, axis: Timeline, id: String, people: List<Oc>, worlds: List<WorldEntry>,
    editor: TimelineEditor? = null, undoId: String? = null, close: () -> Unit,
) = OpaqueTheme {
    val read by remember(source, axis.projectId) {
        source.observe(axis.projectId).map { Checked(it) }.catch { emit(Checked(null)) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val digest = remember(axis) { formDigest(revisionJson.encodeToString(Timeline.serializer(), axis)) }
    var opened by rememberSaveable { mutableStateOf(digest) }
    val draft = formValue<Stamp?> { null }
    val title = tr(if (undoId == null) R.string.rev_try else R.string.rev_undo)
    val sources = read?.result
    val event = remember(axis, id) { SceneIndex(axis).event(id) }
    when {
        read == null -> ReignDialog(title, close) { ReignHint(tr(R.string.rev_reading)) }
        opened != digest || event == null || sources == null || sources.axis != axis -> ReignDialog(title, close) {
            ReignHint(tr(R.string.rev_stale), true)
            if (sources != null) {
                val latest = SceneIndex(sources.axis).event(id)
                if (latest != null) {
                    ReignHint(tr(R.string.rev_now, stampText(sources.axis.eras, latest.stamp)))
                    draft.value?.let { DatePair(sources.axis, latest.stamp, it) }
                    if (editor != null) TextButton(tr(R.string.rev_recheck), {
                        opened = formDigest(revisionJson.encodeToString(Timeline.serializer(), sources.axis))
                        if (sources.axis != axis) editor.refreshDate(axis)
                    }, Modifier.testTag("review-recheck"))
                }
            }
        }
        BondIndex(axis.eras, emptyList()).resolvedStamp(event.stamp)?.reignRange(axis.eras) == null ->
            ReignDialog(title, close) { ReignHint(tr(R.string.point_invalid_date), true) }
        else -> DateTrial(sources, event, people, worlds, editor, undoId, draft, close)
    }
}

@Composable
internal fun DateTrial(
    sources: DateSources, event: TimelineEvent, people: List<Oc>, worlds: List<WorldEntry>,
    editor: TimelineEditor? = null, undoId: String? = null, draft: MutableState<Stamp?> = formValue { null }, close: () -> Unit,
) {
    val axis = sources.axis
    var confirming by remember { mutableStateOf<DateChange?>(null) }
    val pending = confirming
    if (pending != null && editor != null) {
        DateConfirmation(editor, pending, sources, { confirming = null }, close)
        return
    }
    val names = remember(axis.projectId, people, worlds) {
        people.filter { it.projectId == axis.projectId }.associate { it.id to it.name } +
            worlds.filter { it.projectId == axis.projectId }.associate { it.id to it.title }
    }
    val proposed = draft.value ?: event.stamp
    var inspecting by rememberSaveable { mutableStateOf<String?>(null) }
    val target = proposed.trialTarget(axis.eras, event.stamp)
    val undo = undoId != null
    val checked = if (target != null || undoId != null) key(sources, event.id, target, undoId) {
        produceState<Checked<DateReview>?>(null) {
            value = withContext(Dispatchers.Default) {
                Checked(if (undoId != null) sources.previewUndo(undoId)?.takeIf { it.original.id == event.id }
                    else target?.let { sources.previewDate(event.id, it) })
            }
        }
    } else null
    // The MIUI X overlay is hosted in a separate composition. Observe the result in
    // both slots, even if the computation completes while the overlay is attaching.
    OcDialog(onDismissRequest = close, title = { Text(tr(if (undo) R.string.rev_undo else R.string.rev_try)) }, text = {
        val current = checked?.value
        val detailed = current?.result
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 470.dp).testTag("review-list"), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item("date") {
                Text(event.pointLabel(), style = MaterialTheme.typography.titleSmall,
                    modifier = if (detailed != null) Modifier.testTag("review-ready") else Modifier)
                if (detailed?.impacts?.any { it.effect == DateEffect.Blocked } == true) {
                    ReignHint(tr(R.string.rev_blocked), true)
                }
                if (undo) {
                    if (detailed != null) DatePair(axis, event.stamp, detailed.proposed)
                    else ReignHint(tr(R.string.rev_now, stampText(axis.eras, event.stamp)))
                    ReignHint(tr(R.string.rev_undo_body))
                } else {
                    ReignHint(tr(R.string.rev_now, stampText(axis.eras, event.stamp)))
                    StampField(tr(R.string.rev_choose), proposed, axis.eras, trialFrom = event.stamp) {
                        if (it != null) draft.value = it
                    }
                    ReignHint(tr(R.string.rev_explain))
                }
                if (sources.incomplete || detailed?.incomplete == true) ReignHint(tr(R.string.rev_partial), true)
                if (target != null || undo) {
                    if (current == null) ReignHint(tr(R.string.rev_reading))
                    else if (detailed == null) ReignHint(tr(if (undo) R.string.rev_replaced else R.string.rev_stale), true)
                    else if (detailed.impacts.isEmpty() && !detailed.incomplete) ReignHint(tr(R.string.rev_empty))
                }
            }
            for ((effect, entries) in detailed?.impacts.orEmpty().groupBy { it.effect }) {
                item(effect.name) {
                    val label = effectName(effect)
                    Text("$label · ${entries.size}", Modifier.testTag("review-${effect.name}"), style = MaterialTheme.typography.titleSmall,
                        color = if (effect == DateEffect.Blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                items(entries) { row ->
                    val who = row.people.joinToString(" ↔ ") { names[it]?.ifBlank { null } ?: "#${it.take(8)}" }
                    val type = if (row.type == LinkType.DayGroups && effect == DateEffect.Blocked)
                        tr(R.string.rev_orders_block) else linkName(row.type)
                    val line = listOf(type, who, row.title, "#${row.id.take(8)}")
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    if (row.sourceEvent == null) Text(line, style = MaterialTheme.typography.bodyMedium)
                    else ReignLink(line) { inspecting = row.sourceEvent }
                }
            }
        }
    }, dismissButton = { TextButton(tr(R.string.label_close), close, Modifier.testTag("review-close")) },
        confirmButton = {
            val detailed = checked?.value?.result
            if (editor != null && detailed?.allowed == true) {
                TextButton(tr(if (undo) R.string.rev_undo else R.string.rev_next), {
                    confirming = DateChange(sources, detailed)
                }, Modifier.testTag("review-next"))
            }
        })
    inspecting?.let { id -> EventDetails(axis, people.filter { it.projectId == axis.projectId }, id) { inspecting = null } }
}

@Composable
internal fun effectName(effect: DateEffect) = tr(when (effect) {
    DateEffect.Blocked -> R.string.rev_blocked
    DateEffect.Review -> R.string.rev_review
    DateEffect.Follows -> R.string.rev_follows
    DateEffect.Fixed -> R.string.rev_fixed
})

@Composable
internal fun linkName(kind: LinkType) = tr(when (kind) {
    LinkType.Order -> R.string.rev_bounds
    LinkType.Cause -> R.string.rev_cause
    LinkType.DayGroups -> R.string.rev_groups
    LinkType.Duration -> R.string.rev_duration
    LinkType.Relation -> R.string.rev_relation
    LinkType.Start -> R.string.rev_start
    LinkType.End -> R.string.rev_end
    LinkType.Phase -> R.string.rev_phase
    LinkType.Dialogue -> R.string.rev_dialogue
    LinkType.Chapter -> R.string.rev_chapter
    LinkType.Scene -> R.string.rev_scene
    LinkType.Work -> R.string.rev_work
    LinkType.Plan -> R.string.rev_plan
    LinkType.Override -> R.string.rev_override
    LinkType.Disputed -> R.string.rev_disputed
    LinkType.Knowledge -> R.string.rev_knowledge
    LinkType.Office -> R.string.rev_office
    LinkType.Reign -> R.string.rev_reign
    LinkType.WorldRule -> R.string.rev_world
    LinkType.Opening -> R.string.rev_chat
    LinkType.SameDay -> R.string.rev_same
})
