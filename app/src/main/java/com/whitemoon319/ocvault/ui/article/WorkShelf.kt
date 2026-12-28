package com.whitemoon319.ocvault.ui.article

import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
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
    val names = people.ocOptions().toMap()
    val shelves = remember(articles) { articles.groupBy { it.workId } }
    var newWork by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var pending by writingDialogs(project.id).pendingWork
    val created = project.work(pending)
    LaunchedEffect(created?.id) {
        if (created != null) {
            pending = null
            newWork = false
            onSelect(created.id)
        }
    }
    var stats by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val hits = remember(articles, query, names, links, project) {
        if (query.isBlank()) emptyList() else articles.filter { it.matchesChapter(query.trim(), names, links) ||
            it.pathIn(project).contains(query.trim(), ignoreCase = true) }
    }
    val bottom = LocalFloatingBarInset.current
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { OcTopAppBar(title = tr(R.string.work_shelf), subtitle = project.name,
            actions = {
                IconButton(onClick = { searching = !searching; query = "" }) {
                    Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search,
                        tr(if (searching) R.string.label_close else R.string.work_search))
                }
            }) },
        floatingActionButton = {
            OcExtendedFab(
                modifier = Modifier.padding(bottom = bottom),
                onClick = { newWork = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.work_create)) },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            if (searching) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                LaunchedEffect(focus) { focus.requestFocus() }
                TextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Spacing.listHorizontal).focusRequester(focus), singleLine = true,
                    label = tr(R.string.work_search), useLabelAsPlaceholder = true,
                    trailingIcon = if (query.isBlank()) null else {
                        { TextButton(tr(R.string.stamp_clear), onClick = { query = "" }) }
                    })
            }
            LazyColumn(Modifier.fillMaxSize().weight(1f),
                contentPadding = PaddingValues(start = Spacing.listHorizontal, end = Spacing.listHorizontal,
                    top = Spacing.sm, bottom = bottom + Spacing.fabClearance),
                verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
                if (!searching && com.whitemoon319.ocvault.BuildConfig.MULTI_TIMELINE && timeline.projectId == project.id) item {
                    com.whitemoon319.ocvault.ui.time.ShelfEndings(vm, timeline)
                }
                if (logs.isNotEmpty()) item { WritingSummary(logs) { stats = true } }
                if (query.isNotBlank()) {
                    val books = project.works.filter {
                        it.title.contains(query.trim(), true) || it.synopsis.contains(query.trim(), true)
                    }
                    items(books, key = { "work-" + it.id }) { w ->
                        WorkCard(w.title, shelves[w.id].orEmpty(), names, w.synopsis) { onSelect(w.id) }
                    }
                    if (hits.isEmpty() && books.isEmpty()) item { WorkEmpty(R.string.art_no_match, icon = Icons.Outlined.SearchOff) }
                    items(hits, key = { it.id }) { a ->
                        Column(Modifier.fillMaxWidth().clickable { onOpen(a.id) }.padding(vertical = Spacing.listItemVertical),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text(a.pathIn(project).ifBlank { tr(R.string.chapter_independent) },
                                style = MaterialTheme.typography.labelMedium)
                            Text(a.title.ifBlank { tr(R.string.art_untitled) }, style = MaterialTheme.typography.titleMedium)
                            ChapterLinks(a, timeline, links, names)
                        }
                    }
                } else {
                    if (project.works.isEmpty()) item {
                        WorkEmpty(R.string.work_hint, hint = R.string.work_empty)
                    }
                    items(project.works, key = { it.id }) { work ->
                        WorkCard(work.title, shelves[work.id].orEmpty(), names, work.synopsis) { onSelect(work.id) }
                    }
                    item {
                        HorizontalDivider(Modifier.padding(top = Spacing.lg))
                        Row(Modifier.fillMaxWidth().clickable { onSelect(null) }.padding(vertical = Spacing.lg),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr(R.string.chapter_independent), style = MaterialTheme.typography.titleSmall)
                                Text(tr(R.string.work_loose, shelves[null].orEmpty().size),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                        }
                    }
                    shelves.keys.filterNotNull().filter { project.work(it) == null }.forEach { id ->
                        item { WorkCard(tr(R.string.chapter_missing_work), shelves[id].orEmpty(), names) { onSelect(id) } }
                    }
                }
            }
        }
    }
    if (stats) WritingStatsDialog(logs) { stats = false }
    if (newWork) {
        val failed = saveFailure()
        WorkDialog(project, null, { newWork = false }, pending != null) { work ->
            pending = work.id
            vm.createWork(project.id, work) { ok ->
                if (!ok) {
                    pending = null
                    failed()
                }
            }
        }
    }
}

@Composable
private fun WorkCard(title: String, chapters: List<Article>, names: Map<String, String>, synopsis: String = "", open: () -> Unit) {
    val cast = remember(chapters, names) {
        chapters.flatMap { it.linkedOcIds }.distinct().mapNotNull { names[it] }.filter { it.isNotBlank() }
    }
    val stats = remember(chapters) { chapters.sumOf { it.wordCount } to chapters.count { it.eventId != null || it.stamp != null } }
    Card(modifier = Modifier.fillMaxWidth(), onClick = open) {
        Row(Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (synopsis.isNotBlank()) Text(synopsis, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(tr(R.string.work_counts, chapters.size, stats.first, stats.second),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (cast.isNotEmpty()) Text(cast.joinToString("、"), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun WorkDialog(project: Project, work: StoryWork?, dismiss: () -> Unit, saving: Boolean, save: (StoryWork) -> Unit) {
    var title by rememberSaveable { mutableStateOf(work?.title.orEmpty()) }
    var synopsis by rememberSaveable { mutableStateOf(work?.synopsis.orEmpty()) }
    val exit = guardedExit(title != work?.title.orEmpty() || synopsis != work?.synopsis.orEmpty(), saving, close = dismiss)
    val duplicate = project.works.any { it.id != work?.id && it.title == title.trim() }
    OcDialog(
        onDismissRequest = exit,
        title = { Text(tr(if (work == null) R.string.work_create else R.string.work_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextField(title, { title = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.work_title), singleLine = true)
                if (duplicate) Text(tr(R.string.work_duplicate), color = MaterialTheme.colorScheme.error)
                TextField(synopsis, { synopsis = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.work_synopsis),
                    minLines = 3, maxLines = 8)
                if (work == null) Text(tr(R.string.work_create_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(tr(if (work == null) R.string.work_enter else R.string.ans_save), enabled = !saving && title.isNotBlank() && !duplicate, onClick = {
                save((work ?: StoryWork(title = title.trim())).copy(title = title.trim(), synopsis = synopsis))
            })
        },
        dismissButton = { TextButton(tr(R.string.cancel), onClick = exit) },
    )
}

internal fun Article.matchesChapter(query: String, names: Map<String, String>, links: ChapterTimeline): Boolean =
    title.contains(query, true) || body.contains(query, true) || chapterOutline.contains(query, true) ||
        linkedOcIds.any { names[it]?.contains(query, true) == true } ||
        links.event(this)?.title?.contains(query, true) == true
