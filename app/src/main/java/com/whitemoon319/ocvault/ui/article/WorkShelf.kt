package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

@Composable
internal fun WorkShelf(
    vm: VaultViewModel,
    project: Project,
    articles: List<Article>,
    onSelect: (String?) -> Unit,
    onOpen: (String) -> Unit,
) {
    val logs by vm.writingLogs.collectAsStateWithLifecycle()
    val people by vm.ocs.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val names = remember(people) { people.associate { it.id to it.name } }
    val shelves = remember(articles) { articles.groupBy { it.workId } }
    var newWork by remember { mutableStateOf(false) }
    var newArticle by remember { mutableStateOf<Article?>(null) }
    var stats by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val hits = remember(articles, query, names, links, project) {
        if (query.isBlank()) emptyList() else articles.filter { it.matchesChapter(query.trim(), names, links) ||
            it.pathIn(project).contains(query.trim(), ignoreCase = true) }
    }
    val bottom = LocalFloatingBarInset.current
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { OcTopAppBar(title = tr(R.string.tab_articles), subtitle = project.name,
            actions = { TextButton(tr(R.string.work_create), onClick = { newWork = true }) }) },
        floatingActionButton = {
            OcExtendedFab(
                modifier = Modifier.padding(bottom = bottom),
                onClick = { newArticle = Article(projectId = project.id) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.chapter_start)) },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = bottom + Spacing.fabClearance),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (logs.isNotEmpty()) item { WritingSummary(logs) { stats = true } }
            item {
                TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = tr(R.string.work_search), useLabelAsPlaceholder = true,
                    trailingIcon = if (query.isBlank()) null else {
                        { TextButton(tr(R.string.stamp_clear), onClick = { query = "" }) }
                    })
            }
            if (query.isNotBlank()) {
                if (hits.isEmpty()) item { Text(tr(R.string.art_no_match)) }
                items(hits, key = { it.id }) { a ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(a.id) }.padding(vertical = Spacing.sm)) {
                        Text(a.pathIn(project).ifBlank { tr(R.string.chapter_independent) },
                            style = MaterialTheme.typography.labelMedium)
                        Text(a.title.ifBlank { tr(R.string.art_untitled) }, style = MaterialTheme.typography.titleMedium)
                        ChapterLinks(a, timeline, links, names)
                    }
                }
            } else {
                item {
                    Text(tr(R.string.work_shelf), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = Spacing.md))
                }
                if (project.works.isEmpty()) item {
                    Text(tr(R.string.work_hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(project.works, key = { it.id }) { work ->
                    WorkCard(work.title, shelves[work.id].orEmpty(), names) { onSelect(work.id) }
                }
                item {
                    WorkCard(tr(R.string.chapter_independent), shelves[null].orEmpty(), names) { onSelect(null) }
                }
                shelves.keys.filterNotNull().filter { project.work(it) == null }.forEach { id ->
                    item { WorkCard(tr(R.string.chapter_missing_work), shelves[id].orEmpty(), names) { onSelect(id) } }
                }
            }
        }
    }
    if (stats) WritingStatsDialog(logs) { stats = false }
    if (newWork) WorkDialog(project, null, { newWork = false }) { vm.saveWork(project.id, it) }
    newArticle?.let { NewChapterDialog(vm, it, { newArticle = null }, onOpen) }
}

@Composable
private fun WorkCard(title: String, chapters: List<Article>, names: Map<String, String>, open: () -> Unit) {
    val cast = remember(chapters, names) {
        chapters.flatMap { it.linkedOcIds }.distinct().mapNotNull { names[it] }.filter { it.isNotBlank() }
    }
    val stats = remember(chapters) { chapters.sumOf { it.wordCount } to chapters.count { it.eventId != null || it.stamp != null } }
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .46f),
        RoundedCornerShape(18.dp)).clickable(onClick = open).padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(tr(R.string.work_counts, chapters.size, stats.first, stats.second),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (cast.isNotEmpty()) Text(cast.joinToString("、"), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun WorkDialog(project: Project, work: StoryWork?, dismiss: () -> Unit, save: (StoryWork) -> Unit) {
    var title by remember { mutableStateOf(work?.title.orEmpty()) }
    var outline by remember { mutableStateOf(work?.outline.orEmpty()) }
    val duplicate = project.works.any { it.id != work?.id && it.title == title.trim() }
    OcDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(if (work == null) R.string.work_create else R.string.work_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextField(title, { title = it }, Modifier.fillMaxWidth(), label = tr(R.string.work_title), singleLine = true)
                if (duplicate) Text(tr(R.string.work_duplicate), color = MaterialTheme.colorScheme.error)
                TextField(outline, { outline = it }, Modifier.fillMaxWidth(), label = tr(R.string.work_plan),
                    minLines = 3, maxLines = 8)
            }
        },
        confirmButton = {
            TextButton(tr(R.string.ans_save), enabled = title.isNotBlank() && !duplicate, onClick = {
                save((work ?: StoryWork(title = title.trim())).copy(title = title.trim(), outline = outline))
                dismiss()
            })
        },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = dismiss) },
    )
}

internal fun Article.matchesChapter(query: String, names: Map<String, String>, links: ChapterTimeline): Boolean =
    title.contains(query, true) || body.contains(query, true) || chapterOutline.contains(query, true) ||
        linkedOcIds.any { names[it]?.contains(query, true) == true } ||
        links.event(this)?.title?.contains(query, true) == true
