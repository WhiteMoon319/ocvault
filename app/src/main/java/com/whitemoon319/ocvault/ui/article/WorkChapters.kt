package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlin.math.roundToInt

@Composable
internal fun ChapterSearch(
    articles: List<Article>, query: String, category: String?, tag: String?,
    change: (String, String?, String?) -> Unit, close: () -> Unit,
) {
    val cats = remember(articles) { articles.map { it.category.trim() }.filter(String::isNotEmpty).distinct().sorted() }
    val tags = remember(articles) { articles.flatMap { it.allTags }.distinct().sorted() }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    Row(Modifier.padding(horizontal = Spacing.listHorizontal, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        TextField(query, { change(it, category, tag) }, Modifier.weight(1f).focusRequester(focus), singleLine = true,
            label = tr(R.string.work_search), useLabelAsPlaceholder = true)
        IconButton(close) { Icon(Icons.Outlined.Close, tr(R.string.label_close)) }
    }
    if (cats.size > 1 || tags.isNotEmpty() || category != null || tag != null) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(start = Spacing.listHorizontal, end = Spacing.listHorizontal, bottom = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OcFilterChip(category == null && tag == null, { change(query, null, null) },
                label = { Text(tr(R.string.art_all_cats)) })
            cats.forEach { c ->
                OcFilterChip(category == c, { change(query, c.takeUnless { it == category }, tag) }, label = { Text(c) })
            }
            tags.forEach { t ->
                OcFilterChip(tag == t, { change(query, category, t.takeUnless { it == tag }) }, label = { Text("#$t") })
            }
        }
    }
}

@Composable
internal fun WorkChapters(
    chapters: List<Article>, volumes: List<Volume>, names: Map<String, String>, timeline: Timeline,
    links: ChapterTimeline, reverse: Boolean, searching: Boolean, allowCreate: Boolean, newChapter: (String) -> Unit,
    manage: () -> Unit, open: (String) -> Unit, edit: (Article) -> Unit, reorder: (List<Article>, List<String>) -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    val groups = remember(chapters) { chapters.groupBy { it.book.trim() } }
    val order = remember(volumes, groups, reverse) {
        val books = volumes.map { it.name } + listOfNotNull("".takeIf { groups.containsKey("") })
        if (reverse) books.reversed() else books
    }
    val date = remember { java.text.SimpleDateFormat("yyyy.MM.dd  HH:mm", java.util.Locale.getDefault()) }
    val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = Spacing.xxl)) {
        if (searching && chapters.isEmpty()) item {
            WorkEmpty(R.string.art_no_match, icon = Icons.Outlined.SearchOff)
        }
        order.forEach { book ->
            val list = groups[book].orEmpty()
            if (searching && list.isEmpty()) return@forEach
            val expanded = searching || book !in collapsed
            if (book.isNotEmpty() || volumes.isNotEmpty()) item(key = "vol-$book") {
                Row(Modifier.fillMaxWidth().clickable(enabled = !searching) {
                    collapsed = if (expanded) collapsed + book else collapsed - book
                }.padding(horizontal = Spacing.listHorizontal, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (expanded) Icons.Outlined.ArrowDropDown else Icons.AutoMirrored.Outlined.ArrowRight,
                        null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = Spacing.xs)) {
                        Text(book.ifBlank { tr(R.string.chapter_no_volume) }, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        Text(tr(R.string.work_volume_stats, list.size, remember(list) { list.sumOf { it.wordCount } }),
                            Modifier.padding(top = Spacing.xs), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                WorkDivider()
            }
            if (expanded) {
                chapterRows(state, list, reverse, names, timeline, links, date, book.isNotEmpty(), open, edit, reorder)
                if (allowCreate && !searching && book.isNotEmpty()) item(key = "add-$book") {
                    InlineAdd(R.string.chapter_new, true) { newChapter(book) }
                    WorkDivider()
                }
            }
        }
        if (allowCreate && !searching) {
            item { InlineAdd(if (volumes.isEmpty()) R.string.chapter_new else R.string.work_outside, false) {
                collapsed = collapsed - ""
                newChapter("")
            } }
            item { InlineAdd(R.string.work_new_volume, false, manage) }
            if (chapters.size > 1 && !reverse) item {
                Text(tr(R.string.art_drag_hint), Modifier.padding(start = Spacing.listHorizontal, end = Spacing.listHorizontal, top = Spacing.md),
                    color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun InlineAdd(label: Int, nested: Boolean, action: () -> Unit) {
    val indent = if (nested) Spacing.listHorizontal + Spacing.xxl else Spacing.listHorizontal
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 60.dp)
        .padding(start = indent, end = Spacing.listHorizontal),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Text(tr(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun LazyListScope.chapterRows(
    state: LazyListState,
    list: List<Article>, reverse: Boolean, names: Map<String, String>, timeline: Timeline,
    links: ChapterTimeline, date: java.text.DateFormat, nested: Boolean,
    open: (String) -> Unit, edit: (Article) -> Unit, reorder: (List<Article>, List<String>) -> Unit,
) {
    items(if (reverse) list.reversed() else list, key = { "chapter-" + it.id }) { a ->
        var delta by remember(list, reverse) { mutableFloatStateOf(0f) }
        var dragging by remember(list, reverse) { mutableStateOf(false) }
        val gesture = if (reverse || list.size < 2) Modifier else Modifier.pointerInput(list, state) {
            val rank = list.mapIndexed { i, item -> "chapter-" + item.id to i }.toMap()
            fun centers() = state.layoutInfo.visibleItemsInfo.mapNotNull { item ->
                rank[item.key]?.let { it to (item.offset + item.size / 2f) }
            }
            detectDragGesturesAfterLongPress(
                onDragStart = { dragging = true; delta = 0f },
                onDrag = { change, amount ->
                    change.consume()
                    val visible = centers()
                    val start = visible.firstOrNull { it.first == list.indexOf(a) }?.second
                    if (start != null) delta = (delta + amount.y).coerceIn(
                        visible.first().second - start, visible.last().second - start,
                    )
                },
                onDragEnd = {
                    val i = list.indexOf(a)
                    val j = dropIndex(centers(), i, delta)
                    if (i != j) reorder(list, list.map { it.id }.moved(i, j))
                    dragging = false
                    delta = 0f
                },
                onDragCancel = { dragging = false; delta = 0f },
            )
        }
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth().zIndex(if (dragging) 1f else 0f)
            .offset { IntOffset(0, delta.roundToInt()) }
            .background(if (dragging) colors.primaryContainer else Color.Transparent)
            .then(gesture).clickable { open(a.id) }
            .padding(start = if (nested) Spacing.listHorizontal + Spacing.xxl else Spacing.listHorizontal, end = Spacing.sm)
            .heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = Spacing.listItemVertical)) {
                Text(a.title.ifBlank { tr(R.string.art_untitled) }, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr(R.string.art_words_n, a.wordCount) + "    " + date.format(java.util.Date(a.updatedAt)),
                    Modifier.padding(top = Spacing.xs), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                val summary = buildList {
                    if (a.linkedOcIds.isNotEmpty()) add(a.linkedOcIds.joinToString("、") { names[it].orEmpty() }
                        .takeIf { a.linkedOcIds.all { id -> !names[id].isNullOrBlank() } }
                        ?: tr(R.string.art_linked_n, a.linkedOcIds.size))
                    if (a.eventId != null || a.stamp != null) add(chapterTime(a, timeline, links))
                }
                if (summary.isNotEmpty()) Text(summary.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ edit(a) }, Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Link, tr(R.string.chapter_links), Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        }
        WorkDivider()
    }
}

internal fun dropIndex(centers: List<Pair<Int, Float>>, from: Int, delta: Float): Int {
    val origin = centers.firstOrNull { it.first == from }?.second ?: return from
    return centers.minByOrNull { kotlin.math.abs(it.second - (origin + delta)) }?.first ?: from
}
