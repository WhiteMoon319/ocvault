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
    source: DateReviewSource, axis: Timeline, id: String, people: List<Oc>, worlds: List<WorldEntry>, close: () -> Unit,
) = OpaqueTheme {
    val read by remember(source, axis.projectId) {
        source.observe(axis.projectId).map { Checked(it) }.catch { emit(Checked(null)) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val digest = remember(axis) { formDigest(revisionJson.encodeToString(Timeline.serializer(), axis)) }
    val opened = rememberSaveable { digest }
    val sources = read?.result
    val event = remember(axis, id) { SceneIndex(axis).event(id) }
    when {
        read == null -> ReignDialog(tr(R.string.rev_try), close) { ReignHint(tr(R.string.rev_reading)) }
        opened != digest || event == null || sources == null || sources.axis != axis ->
            ReignDialog(tr(R.string.rev_try), close) { ReignHint(tr(R.string.rev_stale), true) }
        BondIndex(axis.eras, emptyList()).resolvedStamp(event.stamp)?.reignRange(axis.eras) == null ->
            ReignDialog(tr(R.string.rev_try), close) { ReignHint(tr(R.string.point_invalid_date), true) }
        else -> DateTrial(sources, event, people, worlds, close)
    }
}

@Composable
internal fun DateTrial(
    sources: DateSources, event: TimelineEvent, people: List<Oc>, worlds: List<WorldEntry>, close: () -> Unit,
) {
    val axis = sources.axis
    val names = remember(axis.projectId, people, worlds) {
        people.filter { it.projectId == axis.projectId }.associate { it.id to it.name } +
            worlds.filter { it.projectId == axis.projectId }.associate { it.id to it.title }
    }
    var proposed by formValue<Stamp> { event.stamp }
    var inspecting by rememberSaveable { mutableStateOf<String?>(null) }
    val target = proposed.trialTarget(axis.eras, event.stamp)
    val checked = if (target != null) key(sources, event.id, target) {
        produceState<Checked<DateReview>?>(null) {
            value = withContext(Dispatchers.Default) { Checked(sources.previewDate(event.id, target)) }
        }.value
    } else null
    val detailed = checked?.result
    OcDialog(onDismissRequest = close, title = { Text(tr(R.string.rev_try)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 470.dp).testTag("review-list"), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item("date") {
                Text(event.pointLabel(), style = MaterialTheme.typography.titleSmall)
                ReignHint(stampText(axis.eras, event.stamp))
                StampField(tr(R.string.rev_choose), proposed, axis.eras, trialFrom = event.stamp) { if (it != null) proposed = it }
                ReignHint(tr(R.string.rev_explain))
                if (sources.incomplete) ReignHint(tr(R.string.rev_partial), true)
                if (target != null) {
                    if (checked == null) ReignHint(tr(R.string.rev_reading))
                    else if (detailed == null) ReignHint(tr(R.string.rev_stale), true)
                    else if (detailed.impacts.isEmpty() && !detailed.incomplete) ReignHint(tr(R.string.rev_empty))
                }
            }
            for ((effect, entries) in detailed?.impacts.orEmpty().groupBy { it.effect }) {
                item(effect.name) {
                    val label = tr(when (effect) {
                        DateEffect.Blocked -> R.string.rev_blocked
                        DateEffect.Review -> R.string.rev_review
                        DateEffect.Follows -> R.string.rev_follows
                        DateEffect.Fixed -> R.string.rev_fixed
                    })
                    Text("$label · ${entries.size}", Modifier.testTag("review-${effect.name}"), style = MaterialTheme.typography.titleSmall,
                        color = if (effect == DateEffect.Blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                items(entries) { row ->
                    val who = row.people.joinToString(" ↔ ") { names[it]?.ifBlank { null } ?: "#${it.take(8)}" }
                    val line = listOf(linkName(row.type), who, row.title, "#${row.id.take(8)}")
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    if (row.sourceEvent == null) Text(line, style = MaterialTheme.typography.bodyMedium)
                    else ReignLink(line) { inspecting = row.sourceEvent }
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close, Modifier.testTag("review-close")) })
    inspecting?.let { id -> EventDetails(axis, people.filter { it.projectId == axis.projectId }, id) { inspecting = null } }
}

@Composable
private fun linkName(kind: LinkType) = tr(when (kind) {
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
