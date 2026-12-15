package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.TimelineEditDialog

@Composable
internal fun WorkConnections(
    vm: VaultViewModel, plot: Boolean, work: StoryWork?, chapters: List<Article>,
    people: List<Oc>, timeline: Timeline, sources: WorkSources,
    actor: String?, selectActor: (String?) -> Unit, adding: Boolean, close: () -> Unit,
    update: ((StoryWork) -> StoryWork) -> Unit, open: (String) -> Unit, onOc: (String) -> Unit,
    write: (Article) -> Unit, edit: (Article) -> Unit,
) {
    val byOc = remember(people) { people.associateBy { it.id } }
    val events = remember(timeline) { timeline.events.associateBy { it.id } }
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val chronological = remember(chapters, links) { links.chronology(chapters) }
    var timeView by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var eventDraft by remember { mutableStateOf<TimelineEvent?>(null) }
    var connect by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Pair<Article, Article>?>(null) }
    var pick by remember { mutableStateOf(false) }
    val castChapters = remember(chronological) {
        chronological.flatMap { a -> a.linkedOcIds.map { it to a } }.groupBy({ it.first }, { it.second })
    }
    val castEvents = remember(sources) {
        sources.events.flatMap { e -> e.actorIds.map { it to e } }.groupBy({ it.first }, { it.second })
    }
    val selected = if (plot) expanded else actor
    val pinned = if (plot) work?.eventIds.orEmpty() else work?.ocIds.orEmpty()
    val ids = remember(plot, sources, people) {
        if (plot) sources.events.map { it.id } + (sources.eventIds - events.keys)
        else people.filter { it.id in sources.ocIds }.map { it.id } + (sources.ocIds - byOc.keys)
    }
    fun include(id: String, add: Boolean) {
        update { it.withSource(plot, id, add) }
    }
    fun begin(id: String) {
        val chapter = Article(projectId = timeline.projectId, workId = work?.id)
        write(if (plot) chapter.atEvent(events[id]) else chapter.copy(linkedOcIds = listOf(id)))
    }
    val choose = { pick = true }
    if (plot) WorkFilters(listOf(R.string.work_events, R.string.work_story_time), if (timeView) 1 else 0) {
        timeView = it == 1
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        if (plot && timeView) {
            item { WorkCaption(tr(R.string.chapter_chronology_hint)) }
            items(chronological, key = { it.id }) { a -> RelatedChapter(a, timeline, links, open, edit) }
            if (chapters.isEmpty()) item {
                WorkEmpty(R.string.work_no_time, R.string.chapter_new) {
                    write(Article(projectId = timeline.projectId, workId = work?.id))
                }
            }
            return@LazyColumn
        }
        if (ids.isEmpty()) item {
            WorkEmpty(if (plot) R.string.work_no_plot else R.string.work_no_cast,
                if (plot) R.string.work_add_event else R.string.work_add_oc, choose)
        }
        ids.forEach { id ->
            val oc = if (plot) null else byOc[id]
            val event = if (plot) events[id] else null
            val related = if (plot) sources.chaptersAt(id) else castChapters[id].orEmpty()
            val involved = if (plot) emptyList() else castEvents[id].orEmpty()
            val active = id == selected
            item(key = "source-$id") {
                val label = when {
                    oc != null -> oc.name.ifBlank { tr(R.string.ed_untitled) }
                    event != null -> event.title.ifBlank { tr(R.string.art_moment_untitled) }
                    plot -> tr(R.string.work_event_gone)
                    else -> tr(R.string.chapter_missing_cast)
                }
                Row(Modifier.fillMaxWidth().clickable {
                    val next = id.takeUnless { active }
                    if (plot) expanded = next else selectActor(next)
                }.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (oc != null) OcAvatar(oc, 40.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (event != null) Text(TimelineMath.timelineStampLabel(timeline.eras, event.stamp),
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        val detail = if (plot) event?.actorIds.orEmpty().mapNotNull { byOc[it]?.name }.joinToString("、")
                            else oc?.subtitle.orEmpty()
                        val stats = if (plot) tr(R.string.work_chapter_count, related.size)
                            else tr(R.string.work_role_stats, related.size, involved.size)
                        Text(listOf(stats, detail).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(if (active) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
                WorkDivider()
            }
            if (active) {
                item(key = "actions-$id") {
                    if (event != null) {
                        val description = listOf(event.action, event.note).filter { it.isNotBlank() }.joinToString("\n")
                        if (description.isNotBlank()) WorkCaption(description)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp)) {
                            event.actorIds.mapNotNull { byOc[it] }.forEach { person ->
                                TextButton(person.name.ifBlank { tr(R.string.ed_untitled) }, onClick = { onOc(person.id) })
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 8.dp)) {
                        if (oc != null) TextButton(tr(R.string.work_profile), onClick = { onOc(id) })
                        if (event != null) TextButton(tr(R.string.work_modify_event), onClick = { eventDraft = event })
                        if (oc != null || event != null) {
                            TextButton(tr(R.string.chapter_new), onClick = { begin(id) })
                            if (chapters.isNotEmpty()) TextButton(tr(R.string.work_attach), onClick = { connect = id })
                        }
                        if (id in pinned) TextButton(tr(R.string.work_unpin), onClick = { include(id, false) })
                    }
                }
                if (!plot && related.isNotEmpty()) item { WorkCaption(tr(R.string.chapter_chronology_hint)) }
                items(related, key = { "linked-$id-" + it.id }) { a -> RelatedChapter(a, timeline, links, open, edit) }
                items(involved, key = { "event-" + it.id }) { e ->
                    Text(TimelineMath.timelineStampLabel(timeline.eras, e.stamp) + " · " +
                        e.title.ifBlank { tr(R.string.art_moment_untitled) },
                        Modifier.fillMaxWidth().clickable { eventDraft = e }.padding(horizontal = 36.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (plot && sources.unplaced.isNotEmpty()) {
            item { WorkCaption(tr(R.string.work_unplaced)) }
            items(sources.unplaced, key = { "loose-" + it.id }) { a -> RelatedChapter(a, timeline, links, open, edit) }
        }
    }

    if (adding || pick) {
        val choices = if (plot) timeline.eventOptions() else people.ocOptions()
        val allowCreate = work != null
        WorkPicker(if (plot) R.string.work_add_event else R.string.work_add_oc,
            choices.filter { work == null || it.first !in ids }, { pick = false; close() },
            extra = if (!allowCreate) null else if (plot) R.string.work_create_event else R.string.work_create_oc,
            create = {
                pick = false
                close()
                if (plot) eventDraft = TimelineEvent(stamp = Stamp(eraId = timeline.eras.firstOrNull()?.id.orEmpty(), year = 1))
                else vm.createOc { id -> include(id, true); onOc(id) }
            }) { id ->
            pick = false
            close()
            if (work == null) begin(id) else {
                timeView = false
                include(id, true)
            }
        }
    }
    connect?.let { id ->
        val available = chapters.filter { if (plot) it.eventId != id else id !in it.linkedOcIds }
        WorkPicker(R.string.work_attach, available.chapterOptions(), { connect = null }) { chapterId ->
            connect = null
            val a = chapters.firstOrNull { it.id == chapterId } ?: return@WorkPicker
            val next = if (plot) a.atEvent(events[id] ?: return@WorkPicker)
                else a.copy(linkedOcIds = (a.linkedOcIds + id).distinct())
            if (next != a) pending = a to next
        }
    }
    pending?.let { (a, next) ->
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val stale = tr(R.string.chapter_stale)
        OcDialog(onDismissRequest = { pending = null },
            title = { Text(tr(R.string.work_attach)) },
            text = {
                Column {
                    Text(chapters.chapterOptions().toMap()[a.id] ?: tr(R.string.work_gone))
                    if (plot && (a.stamp != null || a.eventId != null)) {
                        Text(tr(R.string.work_replace, chapterTime(a, timeline, links)), color = MaterialTheme.colorScheme.error)
                    }
                    ChapterLinks(next, timeline, links, people.ocOptions().toMap())
                }
            },
            confirmButton = { TextButton(tr(R.string.action_save), onClick = {
                vm.updateChapter(a, next) { ok ->
                    if (ok) pending = null
                    else android.widget.Toast.makeText(ctx, stale, android.widget.Toast.LENGTH_LONG).show()
                }
            }) },
            dismissButton = { TextButton(tr(R.string.cancel), onClick = { pending = null }) })
    }
    eventDraft?.let { initial ->
        val worlds by vm.worlds.collectAsStateWithLifecycle()
        TimelineEditDialog(initial, timeline.eras, people, timeline.events, worlds.filter { it.projectId == timeline.projectId },
            onDismiss = { eventDraft = null }, onSave = { event ->
                if (vm.timeline.value.projectId == timeline.projectId) {
                    vm.timelineEditor.upsertTimelineEvent(event)
                    if (initial.id !in events) {
                        timeView = false
                        update { it.withSource(true, event.id, true) }
                    }
                }
                eventDraft = null
            }, onDelete = null)
    }
}

@Composable
internal fun WorkCaption(label: String) {
    Text(label, Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RelatedChapter(
    a: Article, timeline: Timeline, links: ChapterTimeline, open: (String) -> Unit, edit: (Article) -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable { open(a.id) }.padding(start = 36.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(a.title.ifBlank { tr(R.string.art_untitled) }, style = MaterialTheme.typography.titleSmall)
            Text(listOf(a.book, chapterTime(a, timeline, links)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton({ edit(a) }) { Icon(Icons.Outlined.Link, tr(R.string.chapter_links), Modifier.size(19.dp)) }
    }
    WorkDivider()
}
