package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun chapterTime(a: Article, timeline: Timeline, links: ChapterTimeline): String {
    val event = links.event(a)
    if (a.eventId != null && event == null) return tr(R.string.chapter_missing_event)
    val at = links.moment(a) ?: return tr(R.string.art_moment_none)
    return listOfNotNull(TimelineMath.timelineStampLabel(timeline.eras, at),
        event?.title?.takeIf { it.isNotBlank() }).joinToString(" · ")
}

@Composable
internal fun ChapterLinks(
    article: Article,
    timeline: Timeline,
    links: ChapterTimeline,
    names: Map<String, String>,
    onClick: (() -> Unit)? = null,
) {
    val cast = article.linkedOcIds.mapNotNull { names[it]?.ifBlank { null } }
    val who = when {
        article.linkedOcIds.isEmpty() -> tr(R.string.chapter_cast_none)
        cast.size != article.linkedOcIds.size -> tr(R.string.art_linked_n, article.linkedOcIds.size)
        else -> cast.joinToString("、")
    }
    Text(
        listOf(who, chapterTime(article, timeline, links)).joinToString("  ·  "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().then(
            if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
        ).padding(vertical = if (onClick == null) Spacing.xs else Spacing.sm),
    )
}

@Composable
internal fun NewChapterDialog(
    vm: VaultViewModel,
    seed: Article,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val articles by vm.articles.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val owner = project?.takeIf { it.id == seed.projectId } ?: return
    ChapterDialog(seed, owner, articles, timeline, ocs, true, onDismiss) { chapter ->
        onDismiss()
        vm.createArticle(chapter, onOpen)
    }
}

/** 始终编辑副本。只在确认时处理 @，取消不会改变角色、事件或正文。 */
@Composable
internal fun ChapterDialog(
    article: Article,
    project: Project,
    articles: List<Article>,
    timeline: Timeline,
    ocs: List<Oc>,
    creating: Boolean,
    onDismiss: () -> Unit,
    onSave: (Article) -> Unit,
) {
    var draft by remember(article.id) { mutableStateOf(article) }
    var pick by remember { mutableStateOf("") }
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val base = remember(ocs, project.id) { ocs.filter { it.projectId == project.id } }
    val moment = links.moment(draft)
    val cast = remember(base, timeline, moment) {
        TimelineMath.castAt(base, timeline, moment).associateBy { it.id }
    }
    val volumes = remember(project, articles, draft.workId) { project.directory(draft.workId, articles) }
    val work = project.work(draft.workId)
    val sources = remember(work, articles, timeline) {
        work?.let { WorkSources(it, articles, timeline) }
    }
    val missingWork = draft.workId != null && project.work(draft.workId) == null
    val fixedWork = creating && article.workId != null
    val selected = links.event(draft)
    val ready = timeline.projectId == project.id
    val suggested = selected?.actorIds.orEmpty().filter { it in cast && it !in draft.linkedOcIds }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(when {
            fixedWork -> R.string.chapter_new
            creating -> R.string.chapter_start
            else -> R.string.chapter_links
        })) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (fixedWork) Text(draft.pathIn(project), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                if (creating) TextField(draft.title, { draft = draft.copy(title = it) },
                    Modifier.fillMaxWidth(), label = tr(R.string.chapter_title), singleLine = true)
                Text(tr(R.string.art_moment), style = MaterialTheme.typography.labelLarge)
                if (draft.eventId == null && draft.stamp != null &&
                    timeline.events.count { it.stamp == draft.stamp } > 1) {
                    Text(tr(R.string.chapter_same_day), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(chapterTime(draft, timeline, links), color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).clickable(enabled = ready) { pick = "event" }
                            .padding(vertical = Spacing.sm))
                    if (draft.stamp != null || draft.eventId != null) {
                        TextButton(tr(R.string.stamp_clear), onClick = { draft = draft.atEvent(null) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.art_linked_n, draft.linkedOcIds.size), modifier = Modifier.weight(1f))
                    TextButton(tr(R.string.chapter_add_cast), onClick = { pick = "cast" })
                }
                if (suggested.isNotEmpty()) {
                    OcAssistChip(onClick = { draft = draft.copy(linkedOcIds = (draft.linkedOcIds + suggested).distinct()) },
                        label = { Text(tr(R.string.chapter_from_event, suggested.size)) })
                }
                if (draft.linkedOcIds.isNotEmpty()) {
                    draft.linkedOcIds.forEach { id ->
                        val oc = cast[id]
                        val label = listOfNotNull(oc?.name, oc?.subtitle).filter { it.isNotBlank() }
                            .joinToString(" · ").ifEmpty { tr(R.string.chapter_missing_cast) }
                        Text("$label  ×", color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clickable {
                                draft = draft.copy(linkedOcIds = draft.linkedOcIds - id)
                            }.padding(vertical = Spacing.sm))
                    }
                    if ('@' in article.body) Text(tr(R.string.art_unlink_hint), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                if (!fixedWork) {
                    Text(listOfNotNull(tr(R.string.art_book), project.work(draft.workId)?.title).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        OcFilterChip(selected = draft.workId == null, onClick = {
                            if (draft.workId != null) draft = draft.copy(workId = null, book = "")
                        }, label = { Text(tr(R.string.chapter_independent)) })
                        project.works.forEach { w ->
                            OcFilterChip(selected = draft.workId == w.id, onClick = {
                                if (draft.workId != w.id) draft = draft.copy(workId = w.id, book = "")
                            }, label = { Text(w.title) })
                        }
                    }
                }
                if (missingWork) Text(tr(R.string.chapter_missing_work), color = MaterialTheme.colorScheme.error)
                TextField(draft.book, { draft = draft.copy(book = it) }, Modifier.fillMaxWidth(),
                    label = tr(R.string.chapter_volume), singleLine = true)
                if (volumes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    volumes.forEach { v ->
                        val on = draft.book.trim() == v.name
                        OcFilterChip(selected = on, onClick = { draft = draft.copy(book = if (on) "" else v.name) },
                            label = { Text(v.name) })
                    }
                }
                if (!fixedWork) TextField(draft.chapterOutline, { draft = draft.copy(chapterOutline = it) },
                    Modifier.fillMaxWidth(), label = tr(R.string.chapter_plan), minLines = 2, maxLines = 6)
            }
        },
        confirmButton = {
            TextButton(tr(R.string.ans_save), enabled = !creating || (!missingWork &&
                (draft.eventId == null || selected != null)), onClick = {
                val mentions = ArticleMentions(base, project.id)
                val next = mentions.confirmLinks(article, draft.copy(book = draft.book.trim()))
                val moved = next.workId != article.workId || next.book != article.book
                val last = if (moved) articles.filter { it.inVolume(project.id, next.workId, next.book) }
                    .maxOfOrNull { it.order } ?: -1 else -1
                onSave(if (moved) next.copy(order = last + 1) else next)
            })
        },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = onDismiss) },
    )
    if (pick.isNotEmpty()) {
        val eventMode = pick == "event"
        var query by remember(pick) { mutableStateOf("") }
        val events = remember(timeline, query, sources) {
            TimelineMath.sorted(timeline.eras, timeline.events).filter {
                it.title.contains(query, true) || TimelineMath.timelineStampLabel(timeline.eras, it.stamp).contains(query)
            }.sortedByDescending { sources?.eventIds?.contains(it.id) == true }
        }
        val people = remember(cast, query, sources) { cast.values.filter {
            it.name.contains(query, true) || it.subtitle.contains(query, true)
        }.sortedBy { it.name }.sortedByDescending { sources?.ocIds?.contains(it.id) == true } }
        OcDialog(
            onDismissRequest = { pick = "" },
            title = { Text(tr(if (eventMode) R.string.art_moment_pick else R.string.chapter_add_cast)) },
            text = {
                Column {
                    TextField(query, { query = it }, Modifier.fillMaxWidth(),
                        label = tr(if (eventMode) R.string.chapter_event_search else R.string.art_mention_search),
                        singleLine = true)
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        if (eventMode) {
                            if (events.isEmpty()) item {
                                Text(tr(if (timeline.events.isEmpty()) R.string.art_moment_empty else R.string.art_no_match))
                            }
                            items(events, key = { it.id }) { event ->
                                val date = TimelineMath.timelineStampLabel(timeline.eras, event.stamp)
                                val actors = event.actorIds.mapNotNull { cast[it]?.name }.joinToString("、")
                                Column(Modifier.fillMaxWidth().clickable {
                                    draft = draft.atEvent(event)
                                    pick = ""
                                }.padding(vertical = Spacing.sm)) {
                                    Text(event.title.ifBlank { tr(R.string.art_moment_untitled) })
                                    Text(listOf(date, actors).filter { it.isNotEmpty() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        } else {
                            if (people.isEmpty()) item { Text(tr(R.string.art_mention_none)) }
                            items(people, key = { it.id }) { oc ->
                                val on = oc.id in draft.linkedOcIds
                                val label = listOf(oc.name.ifBlank { tr(R.string.ed_untitled) }, oc.subtitle)
                                    .filter { it.isNotBlank() }.joinToString(" · ")
                                Text((if (on) "✓  " else "＋  ") + label,
                                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        draft = draft.copy(linkedOcIds =
                                            if (on) draft.linkedOcIds - oc.id else draft.linkedOcIds + oc.id)
                                    }.padding(vertical = Spacing.md))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(tr(R.string.label_close), onClick = { pick = "" }) },
        )
    }
}
