package com.whitemoon319.ocvault.ui.article

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.data.model.ChapterTimeline
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.directory
import com.whitemoon319.ocvault.data.model.work
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.allTags
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Volume
import com.whitemoon319.ocvault.data.model.WritingLog
import java.time.LocalDate
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding

@Composable
fun ArticleScreen(vm: VaultViewModel, onOpen: (String) -> Unit) {
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val pid by vm.currentProjectId.collectAsStateWithLifecycle()
    val project = current?.takeIf { it.id == pid } ?: return
    val all by vm.articles.collectAsStateWithLifecycle()
    val articles = remember(all, pid) { all.filter { it.projectId == pid } }
    key(pid) {
        var opened by rememberSaveable { mutableStateOf(false) }
        var workId by rememberSaveable { mutableStateOf<String?>(null) }
        if (!opened) {
            WorkShelf(vm, project, articles, onSelect = { workId = it; opened = true }, onOpen = onOpen)
        } else {
            BackHandler { opened = false }
            ChapterDirectory(vm, project, workId, articles, onOpen) { opened = false }
        }
    }
}

@Composable
private fun ChapterDirectory(
    vm: VaultViewModel,
    project: Project,
    workId: String?,
    all: List<Article>,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val work = project.work(workId)
    val articles = remember(all, workId) { all.filter { it.workId == workId } }
    val volumes = remember(project, articles) { project.directory(workId, articles) }
    val people by vm.ocs.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val names = remember(people) { people.associate { it.id to it.name } }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val planning = mode == 1
    var castId by rememberSaveable { mutableStateOf<String?>(null) }
    val linkedCast = remember(people, articles) {
        val linked = articles.flatMap { it.linkedOcIds }.toSet()
        people.filter { it.id in linked }.sortedBy { it.name }
    }
    val activeOc = castId?.takeIf { mode == 2 && linkedCast.any { oc -> oc.id == it } }
    var editWork by remember { mutableStateOf(false) }
    var seed by remember { mutableStateOf<Article?>(null) }
    var editing by remember { mutableStateOf<Article?>(null) }
    var showVolumes by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var tag by remember { mutableStateOf<String?>(null) }

    /*
     * 分类不是枚举，是用户自己起的自由文本，所以从现有数据里现抓。
     * 只有一个分类时不出筛选条 —— 一个选项没什么可筛的。
     */
    val cats = remember(articles) {
        articles.map { it.category.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    /*
     * 标签和分类一样，从现有数据现抓。
     *
     * 不维护一张「标签表」：那要处理「删掉最后一个用它的文章之后标签还在」
     * 的问题，而现抓天然没有这个问题 —— 没有文章用的标签根本不存在。
     */
    val allTags = remember(articles) {
        articles.flatMap { it.allTags }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    /*
     * 搜索直接扫正文，不建索引：几十篇文章加起来几十 KB，每次按键扫一遍是毫秒级。
     * 上索引反而要处理「正文改了索引没更新」，那是给自己找 bug。
     */
    val shown = remember(articles, q, cat, tag, names, links) {
        articles.filter { a ->
            (cat == null || a.category.trim() == cat) &&
                (tag == null || tag in a.allTags) &&
                (q.isBlank() || a.matchesChapter(q, names, links))
        }
    }
    /*
     * 组内顺序是一个本地 id 列表。
     *
     * 拖动时只改这个列表，松手才落库 —— 否则每交换一格就写一次库（还连带
     * 一次同步），拖过十行就是十次写。列表在 `shown` 变化时重置，而松手后
     * 写库正好会让 shown 变，所以两边不会打架。
     */
    val sortedIds = remember(shown, volumes) {
        val ranks = volumes.map { it.name }.withIndex().associate { it.value to it.index }
        shown.sortedWith(compareBy(
            { ranks[it.book.trim()] ?: Int.MAX_VALUE }, { it.book.trim() }, { it.order }, { -it.updatedAt },
        )).map { it.id }
    }
    var localIds by remember(sortedIds) { mutableStateOf(sortedIds) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val byId = remember(shown) { shown.associateBy { it.id } }
    /* 行高约 76dp（标题 + 预览 + 元信息行）。拖过一格的距离就换位 */
    val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.toPx() }
    val ordered = remember(localIds, byId) { localIds.mapNotNull { byId[it] } }
    val sequence = remember(ordered, links, activeOc, mode) {
        if (mode == 2) links.chronology(ordered, activeOc) else emptyList()
    }
    val exportList = if (activeOc == null) ordered else ordered.filter { activeOc in it.linkedOcIds }
    val groups = remember(ordered, volumes) {
        /*
         * 分组顺序跟卷表走，不再按卷名字母排。
         *
         * 卷表里没有的（老数据残留、或者用户手打了新名字）排在最后，
         * 二级按名字排 —— 至少要保证每次打开顺序一致。
         */
        val volOrder = volumes.map { it.name }
        ordered.groupBy { it.book.trim() }
            .entries
            .sortedWith(
                compareBy(
                    { volOrder.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                    { it.key },
                )
            )
    }

    /*
     * 悬浮底栏压在内容上的高度，交给 Scaffold 的 contentWindowInsets。
     *
     * FAB 的位置是按「内容区底部」算的，content 不让位，FAB 就会贴到屏幕底、
     * 直接压在胶囊上（盖住右侧两个图标）。而 content 自身**不消费**这个 bottom
     * —— 列表要一路铺到屏幕底，玻璃才有东西可透。
     */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current
    val barInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { barInset.roundToPx() }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, barInsetPx),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = work?.title ?: tr(if (workId == null) R.string.chapter_independent else R.string.chapter_missing_work),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
                    }
                },
                actions = {
                    /* 卷：改名、排序、新建、删除。卷名以前只能一篇篇改 */
                    IconButton(onClick = { showVolumes = true }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = tr(R.string.vol_title),
                        )
                    }
                    IconButton(onClick = { showExport = true }, enabled = exportList.isNotEmpty()) {
                        Icon(
                            Icons.Outlined.IosShare,
                            contentDescription = tr(if (exportList.size == articles.size) R.string.art_export_all else R.string.work_export_filtered),
                        )
                    }
                },
                color = MaterialTheme.colorScheme.background,
            )
        },
        floatingActionButton = {
            OcExtendedFab(
                onClick = { seed = Article(projectId = project.id, workId = work?.id, linkedOcIds = listOfNotNull(activeOc)) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(if (work != null) R.string.chapter_new else R.string.art_new), style = MaterialTheme.typography.titleSmall) },
            )
        },
    ) { pad ->
        Column(Modifier
            .padding(
                start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = pad.calculateTopPadding(),
                end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
            )
            .fillMaxSize()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OcFilterChip(selected = mode == 0, onClick = { mode = 0 },
                    label = { Text(tr(R.string.chapter_list)) })
                OcFilterChip(selected = planning, onClick = { mode = 1 },
                    label = { Text(tr(R.string.chapter_outlines)) })
                OcFilterChip(selected = mode == 2, onClick = { mode = 2 },
                    label = { Text(tr(R.string.chapter_chronology)) })
                if (work != null) TextButton(tr(R.string.work_settings), onClick = { editWork = true })
            }
            if (mode == 2 && linkedCast.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OcFilterChip(selected = activeOc == null, onClick = { castId = null },
                        label = { Text(tr(R.string.chapter_all_cast)) })
                    linkedCast.forEach { oc ->
                        OcFilterChip(selected = activeOc == oc.id, onClick = { castId = oc.id },
                            label = { Text(listOf(oc.name.ifBlank { tr(R.string.ed_untitled) }, oc.subtitle)
                                .filter { it.isNotBlank() }.joinToString(" · ")) })
                    }
                }
            }
            if (planning && work != null) {
                Text(work.outline.ifBlank { tr(R.string.work_plan) },
                    style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { editWork = true }.padding(Spacing.lg))
            }
            if (articles.isNotEmpty()) {
                TextField(
                    value = q,
                    onValueChange = { q = it },
                    label = tr(R.string.work_search),

                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.padding(start = Spacing.lg, end = Spacing.sm)) },
                    trailingIcon = {
                        if (q.isNotEmpty()) {
                            IconButton(onClick = { q = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = null)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg),
                )
                if (cats.size > 1 || allTags.isNotEmpty() || cat != null || tag != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg)
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = Spacing.tight),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        OcFilterChip(
                            selected = cat == null,
                            onClick = { cat = null },
                            label = { Text(tr(R.string.art_all_cats)) },
                        )
                        cats.forEach { c ->
                            OcFilterChip(
                                selected = cat == c,
                                onClick = { cat = if (cat == c) null else c },
                                label = { Text(c) },
                            )
                        }
                        /*
                         * 标签接在分类后面同一条横向滚动里。
                         *
                         * 再接一行就变成三行筛选条，正文区被压得只剩半屏。
                         * 用「#」前缀把两组区分开 —— 分类是名词，标签也是名词，
                         * 不标一下就分不清哪个是哪个。
                         */
                        allTags.forEach { t ->
                            OcFilterChip(
                                selected = tag == t,
                                onClick = { tag = if (tag == t) null else t },
                                label = { Text("#$t") },
                            )
                        }
                    }
                }
            }
            when {
                articles.isEmpty() -> Box(
                    Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            tr(R.string.art_empty),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(Spacing.tight))
                        Text(
                            tr(R.string.art_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                exportList.isEmpty() -> Box(
                    Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tr(R.string.art_no_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.xs,
                        bottom = Spacing.fabClearance,
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (mode == 2) {
                        item {
                            Text(tr(R.string.chapter_chronology_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(sequence, key = { it.id }) { a ->
                            ArticleRow(a, dragging = false, preview = a.book,
                                links = { ChapterLinks(a, timeline, links, names) { editing = a } },
                                onClick = { onOpen(a.id) })
                            HorizontalDivider()
                        }
                        return@LazyColumn
                    }
                    groups.forEach { (book, list) ->
                        item(key = "book-$book") {
                            Text(
                                book.ifBlank { tr(if (work == null) R.string.art_uncategorized else R.string.chapter_no_volume) },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 18.dp, bottom = Spacing.xs),
                            )
                        }
                        items(list, key = { it.id }) { a ->
                            Column(
                                Modifier.pointerInput(a.id, sortedIds) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingId = a.id
                                            dragAccum = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragAccum += amount.y
                                            val ids = localIds
                                            val i = ids.indexOf(a.id)
                                            if (i >= 0) {
                                                val j = when {
                                                    dragAccum > stepPx && i < ids.lastIndex -> i + 1
                                                    dragAccum < -stepPx && i > 0 -> i - 1
                                                    else -> -1
                                                }
                                                if (j >= 0) {
                                                    /*
                                                     * 只在同一「作品」内换位。
                                                     * 跨组换等于改这本书的归属 —— 那是另一回事，
                                                     * 得有个明确的入口，不能靠拖过头。
                                                     */
                                                    if (byId[ids[i]]?.book?.trim() == byId[ids[j]]?.book?.trim()) {
                                                        localIds = ids.moved(i, j)
                                                    }
                                                    dragAccum = 0f
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggingId = null
                                            dragAccum = 0f
                                            if (localIds != sortedIds) vm.reorderArticles(localIds)
                                        },
                                        onDragCancel = {
                                            draggingId = null
                                            dragAccum = 0f
                                            localIds = sortedIds
                                        },
                                    )
                                }
                            ) {
                                ArticleRow(
                                    a = a,
                                    dragging = draggingId == a.id,
                                    preview = if (planning) a.chapterOutline.ifBlank { tr(R.string.chapter_plan_empty) }
                                        else a.body.take(100),
                                    links = { ChapterLinks(a, timeline, links, names) { editing = a } },
                                    onClick = { if (planning) editing = a else onOpen(a.id) },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            }
                        }
                    }
                    /* 拖拽是隐藏手势，末尾给一行说明 */
                    item(key = "drag-hint") {
                        Text(
                            tr(R.string.art_drag_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(top = Spacing.lg),
                        )
                    }
                }
            }
        }
    }

    seed?.let { NewChapterDialog(vm, it, { seed = null }, onOpen) }
    if (editWork && work != null) WorkDialog(project, work, { editWork = false }) {
        vm.saveWork(project.id, it)
    }
    editing?.let { original ->
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val stale = tr(R.string.chapter_stale)
        ChapterDialog(original, project, all, timeline, people, false, { editing = null }) { next ->
            vm.updateChapter(original, next) {
                android.widget.Toast.makeText(ctx, stale, android.widget.Toast.LENGTH_LONG).show()
            }
            editing = null
        }
    }
    if (showVolumes) {
        /*
         * 篇数按卷名现算。卷表里可能有还没放文章的卷（先建卷再写），
         * 也可能有文章挂在没登记的卷上 —— counts 只负责显示，不参与删除逻辑。
         */
        val counts = remember(articles) { articles.groupingBy { it.book.trim() }.eachCount() }
        VolumeDialog(
            volumes = volumes,
            counts = counts,
            onRename = { from, to -> vm.renameVolume(project.id, workId, from, to) },
            onMove = { from, to ->
                val list = volumes.toMutableList()
                if (from in list.indices && to in list.indices) {
                    list.add(to, list.removeAt(from))
                    vm.saveVolumes(project.id, workId, list)
                }
            },
            onRemove = { name -> vm.renameVolume(project.id, workId, name, "") },
            onAdd = { name -> vm.saveVolumes(project.id, workId, volumes + Volume(name.trim())) },
            onDismiss = { showVolumes = false },
        )
    }

    if (showExport) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val exportOk = tr(R.string.art_export_ok)
        val exportFail = tr(R.string.art_export_fail)
        ExportDialog(
            scopeLabel = tr(R.string.work_export_scope, exportList.size, articles.size),
            onPick = { kind ->
                showExport = false
                /* 文件名带时间戳：连导两次不会互相覆盖 */
                val base = safeName(work?.title.orEmpty(), "尺素寸心-文章合集") + "-${System.currentTimeMillis()}"
                val ok = when (kind) {
                    "txt" -> saveBytes(
                        ctx, "$base.txt", "text/plain", textOfAll(exportList).toByteArray(Charsets.UTF_8),
                    )

                    "docx" -> saveBytes(
                        ctx,
                        "$base.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        docxOfAll(exportList),
                    )

                    else -> saveMarkdown(ctx, "$base.md", markdownOfAll(exportList))
                }
                android.widget.Toast.makeText(
                    ctx,
                    if (ok) exportOk else exportFail,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            },
            onDismiss = { showExport = false },
        )
    }
}

/**
 * 选导出格式。
 *
 * ── 为什么是三个而不是一个 ──────────────────────────────────
 *
 * md 只对「发到自己的博客/GitHub」有用。作者的日常是发给朋友看、贴进投稿
 * 系统、丢进群里 —— 那些场合要 txt 或 docx。之前只有 md 一个出口，等于
 * 成品出不去。
 */
@Composable
internal fun ExportDialog(
    scopeLabel: String? = null,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.exp_title)) },
        text = {
            Column {
                if (scopeLabel != null) Text(scopeLabel, style = MaterialTheme.typography.bodySmall)
                listOf(
                    Triple("txt", R.string.exp_txt, R.string.exp_txt_hint),
                    Triple("docx", R.string.exp_docx, R.string.exp_docx_hint),
                    Triple("md", R.string.exp_md, R.string.exp_md_hint),
                ).forEach { (kind, label, hint) ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(kind) }
                            .padding(vertical = Spacing.snug),
                    ) {
                        Text(tr(label), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            tr(hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.cancel), onClick = onDismiss)
        },
    )
}

@Composable
private fun ArticleRow(
    a: Article,
    dragging: Boolean,
    preview: String,
    links: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            /* 拖动中的那一条抬起来：换位时手指底下的东西不动，看着才不晕 */
            .background(
                if (dragging) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.md),
    ) {
        Text(
            a.title.ifBlank { tr(R.string.art_untitled) },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        /* 预览只取一行：换行符换成空格，不然 maxLines=1 会显示成一串空白 */
        links()
        val excerpt = preview.replace('\n', ' ').replace('\r', ' ').trim().take(48)
        if (excerpt.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                excerpt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            buildString {
                append(tr(R.string.art_meta, a.category, a.wordCount))
                if (a.allTags.isNotEmpty()) {
                    append("  ·  ")
                    append(a.allTags.joinToString(" ") { "#$it" })
                }
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 卷管理：改名、排序、删除、新建。
 *
 * ── 为什么改名要点「确定」而不是边打边改 ────────────────────
 *
 * 改名是一次批量操作：这一卷下的每一篇文章都要重写 `book` 并进同步队列。
 * 边打边改的话，「第十二卷」打到「第十」的那一刻就已经批量改过一次 ——
 * 中间每个前缀都是一次全量写库加一次推送。
 *
 * ── 为什么删除要单独确认 ────────────────────────────────────
 *
 * 卷里的文章不会跟着删，只是变成「未归类」。但用户点删除时想的是「这个
 * 分组不要了」，不一定想到「那 8 篇文章会散到未归类里」。所以把篇数写在
 * 确认框里。
 */
@Composable
private fun VolumeDialog(
    volumes: List<Volume>,
    counts: Map<String, Int>,
    onRename: (String, String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var pendingRemove by remember { mutableStateOf<String?>(null) }

    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.vol_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (volumes.isEmpty()) {
                    Text(
                        tr(R.string.vol_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(volumes) { i, v ->
                            VolumeRow(
                                name = v.name,
                                count = counts[v.name] ?: 0,
                                first = i == 0,
                                last = i == volumes.lastIndex,
                                onRename = { to -> onRename(v.name, to) },
                                canRename = { candidate -> volumes.none { it.name == candidate } },
                                onMove = { delta -> onMove(i, i + delta) },
                                onRemove = { pendingRemove = v.name },
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = tr(R.string.vol_new),

                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(tr(R.string.vol_add), onClick = {
                            onAdd(newName)
                            newName = ""
                        },
                        enabled = newName.isNotBlank() && volumes.none { it.name == newName.trim() },)
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = onDismiss)
        },
    )

    val removing = pendingRemove
    if (removing != null) {
        OcDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(tr(R.string.vol_delete)) },
            text = { Text(tr(R.string.vol_delete_confirm, removing, counts[removing] ?: 0)) },
            confirmButton = {
                OcTextButtonEx(tr(R.string.vol_delete), onClick = {
                    pendingRemove = null
                    onRemove(removing)
                }, contentColor = MaterialTheme.colorScheme.error)
            },
            dismissButton = {
                TextButton(tr(R.string.cancel), onClick = { pendingRemove = null })
            },
        )
    }
}

@Composable
private fun VolumeRow(
    name: String,
    count: Int,
    first: Boolean,
    last: Boolean,
    onRename: (String) -> Unit,
    canRename: (String) -> Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var draft by remember(name) { mutableStateOf(name) }
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            /* 只有真的改了才出现「改」，否则每行常驻一个按钮，看着像操作栏 */
            if (draft.trim() != name && draft.isNotBlank()) {
                TextButton(tr(R.string.vol_rename), onClick = { onRename(draft.trim()) },
                    enabled = canRename(draft.trim()))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr(R.string.vol_count, count),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f),
            )
            TextButton("↑", onClick = { onMove(-1) }, enabled = !first)
            TextButton("↓", onClick = { onMove(1) }, enabled = !last)
            OcTextButtonEx(tr(R.string.vol_delete), onClick = onRemove, contentColor = MaterialTheme.colorScheme.error)
        }
    }
}

/* ------------------------- 写作统计 ------------------------- */

/**
 * 今日字数 + 连续天数 + 近七日。
 *
 * ── 为什么放在文章列表顶上 ──────────────────────────────────
 *
 * 写作软件里这一行是「每天都想打开」的全部理由：数字涨了，人就想再涨一点。
 * 放进设置页等于让它再也被人看见。
 */
@Composable
internal fun WritingSummary(logs: List<WritingLog>, onClick: () -> Unit) {
    val byDay = logs.associate { it.day to it.words }
    val today = LocalDate.now()
    val streak = streakOf(byDay, today)
    val parts = buildList {
        add(tr(R.string.stat_today, byDay[today.toString()] ?: 0))
        if (streak > 0) add(tr(R.string.stat_streak, streak))
        add(tr(R.string.stat_week, sumBetween(byDay, today.minusDays(6), today)))
    }
    Text(
        parts.joinToString("  ·  "),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.snug),
    )
}

/**
 * 连续写了多少天。
 *
 * 今天还没写不算断 —— 一天才刚开始。早上一打开就看到「连续 0 天」，
 * 那是在惩罚还没坐下来的人。
 */
private fun streakOf(byDay: Map<String, Int>, today: LocalDate): Int {
    var d = if ((byDay[today.toString()] ?: 0) > 0) today else today.minusDays(1)
    var n = 0
    while ((byDay[d.toString()] ?: 0) > 0) {
        n++
        d = d.minusDays(1)
    }
    return n
}

private fun sumBetween(byDay: Map<String, Int>, from: LocalDate, to: LocalDate): Int {
    var d = from
    var sum = 0
    while (!d.isAfter(to)) {
        sum += byDay[d.toString()] ?: 0
        d = d.plusDays(1)
    }
    return sum
}

/**
 * 最近两周的逐日明细。
 *
 * 没写的那天也列出来（0 字）：只列有记录的天，看不出「断更断在哪一段」——
 * 而那正是作者想确认的事。
 */
@Composable
internal fun WritingStatsDialog(logs: List<WritingLog>, onDismiss: () -> Unit) {
    val byDay = logs.associate { it.day to it.words }
    val today = LocalDate.now()
    val days = remember(today) { (0..13).map { today.minusDays(it.toLong()) } }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.stat_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                Text(
                    tr(R.string.stat_total, logs.sumOf { it.words }),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(days) { _, d ->
                        val w = byDay[d.toString()] ?: 0
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                d.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                tr(R.string.stat_words, w),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (w > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = onDismiss)
        },
    )
}
