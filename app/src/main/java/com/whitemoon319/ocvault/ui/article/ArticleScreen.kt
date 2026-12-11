package com.whitemoon319.ocvault.ui.article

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
import androidx.compose.material.icons.outlined.MenuBook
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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

/**
 * 文章列表。
 *
 * ── 为什么按「作品」分组，而不是一条平铺 ──────────────────────
 * 写作软件（novelWriter / Manuskript）都用「书 → 章」的树，道理很实在：
 * 一本长篇有几十章，平铺列表里找「第 12 章」只能靠滚。
 *
 * 但第一版不做真树（parentId + 拖拽），只做**一层分组**：`book` 是自由文本，
 * 同名的归到一组，组内按 `order`、再按更新时间排。够用，而且升级成真树
 * 只是把分组换成父子关系，数据不用迁第二次。
 *
 * `book` 为空的一律归到最后一组「未归类」—— 随手写的东西不该顶在正稿前面。
 */
@Composable
fun ArticleScreen(vm: VaultViewModel, onOpen: (String) -> Unit) {
    val articles by vm.articles.collectAsStateWithLifecycle()
    /* 卷的顺序即目录顺序；补登记的卷由 VM 现算，这里直接用 */
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    /* 写作统计：一天一条，见 WritingLog */
    val logs by vm.writingLogs.collectAsStateWithLifecycle()
    var showVolumes by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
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
    val shown = remember(articles, q, cat, tag) {
        articles.filter { a ->
            (cat == null || a.category.trim() == cat) &&
                (tag == null || tag in a.allTags) &&
                (q.isBlank() || a.title.contains(q, true) || a.body.contains(q, true))
        }
    }
    /*
     * 组内顺序是一个本地 id 列表。
     *
     * 拖动时只改这个列表，松手才落库 —— 否则每交换一格就写一次库（还连带
     * 一次同步），拖过十行就是十次写。列表在 `shown` 变化时重置，而松手后
     * 写库正好会让 shown 变，所以两边不会打架。
     */
    var localIds by remember(shown, volumes) {
        /*
         * 卷的顺序来自 Project.volumes；没登记的卷（老数据里只有 book 字符串的）
         * 会被 indexOf 判成 -1，自然排到最后。未归类（book 为空）也落在那里。
         */
        val volOrder = volumes.map { it.name }
        mutableStateOf(
            shown
                .sortedWith(
                    compareBy(
                        { volOrder.indexOf(it.book.trim()).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                        { it.order },
                        { -it.updatedAt },
                    )
                )
                .map { it.id }
        )
    }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragAccum by remember { mutableStateOf(0f) }
    val byId = remember(shown) { shown.associateBy { it.id } }
    val latestIds = rememberUpdatedState(localIds)
    /* 行高约 76dp（标题 + 预览 + 元信息行）。拖过一格的距离就换位 */
    val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.toPx() }
    val ordered = remember(localIds, byId) { localIds.mapNotNull { byId[it] } }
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
                title = tr(R.string.tab_articles),
                actions = {
                    /* 卷：改名、排序、新建、删除。卷名以前只能一篇篇改 */
                    IconButton(onClick = { showVolumes = true }) {
                        Icon(
                            Icons.Outlined.MenuBook,
                            contentDescription = tr(R.string.vol_title),
                        )
                    }
                    IconButton(onClick = { showExport = true }) {
                        Icon(
                            Icons.Outlined.IosShare,
                            contentDescription = tr(R.string.art_export_all),
                        )
                    }
                },
                color = MaterialTheme.colorScheme.background,
            )
        },
        floatingActionButton = {
            OcExtendedFab(
                onClick = { vm.createArticle { onOpen(it) } },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.art_new), style = MaterialTheme.typography.titleSmall) },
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
            /* 今日与连续天数：写作软件里这一行是「每天都想打开」的东西 */
            if (logs.isNotEmpty()) {
                WritingSummary(logs = logs, onClick = { showStats = true })
            }
            if (articles.isNotEmpty()) {
                TextField(
                    value = q,
                    onValueChange = { q = it },
                    label = tr(R.string.art_search),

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
                if (cats.size > 1) {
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

                shown.isEmpty() -> Box(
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
                    groups.forEach { (book, list) ->
                        item(key = "book-$book") {
                            Text(
                                book.ifBlank { tr(R.string.art_uncategorized) },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 18.dp, bottom = Spacing.xs),
                            )
                        }
                        items(list, key = { it.id }) { a ->
                            Column(
                                Modifier.pointerInput(a.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingId = a.id
                                            dragAccum = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragAccum += amount.y
                                            val ids = latestIds.value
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
                                                    if (byId[ids[i]]?.book == byId[ids[j]]?.book) {
                                                        localIds = ids.moved(i, j)
                                                    }
                                                    dragAccum = 0f
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggingId = null
                                            dragAccum = 0f
                                            vm.reorderArticles(latestIds.value.mapNotNull { byId[it] })
                                        },
                                        onDragCancel = {
                                            draggingId = null
                                            dragAccum = 0f
                                            vm.reorderArticles(latestIds.value.mapNotNull { byId[it] })
                                        },
                                    )
                                }
                            ) {
                                ArticleRow(
                                    a = a,
                                    dragging = draggingId == a.id,
                                    onClick = { onOpen(a.id) },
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

    if (showVolumes) {
        /*
         * 篇数按卷名现算。卷表里可能有还没放文章的卷（先建卷再写），
         * 也可能有文章挂在没登记的卷上 —— counts 只负责显示，不参与删除逻辑。
         */
        val counts = remember(articles) { articles.groupingBy { it.book.trim() }.eachCount() }
        VolumeDialog(
            volumes = volumes,
            counts = counts,
            onRename = { from, to -> vm.renameVolume(from, to) },
            onMove = { from, to ->
                val list = volumes.toMutableList()
                if (from in list.indices && to in list.indices) {
                    list.add(to, list.removeAt(from))
                    vm.saveVolumes(list)
                }
            },
            onRemove = { name -> vm.removeVolume(name) },
            onAdd = { name -> vm.addVolume(name) },
            onDismiss = { showVolumes = false },
        )
    }

    if (showStats) {
        WritingStatsDialog(logs = logs, onDismiss = { showStats = false })
    }

    if (showExport) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        ExportDialog(
            onPick = { kind ->
                showExport = false
                /* 文件名带时间戳：连导两次不会互相覆盖 */
                val base = "尺素寸心-文章合集-${System.currentTimeMillis()}"
                val ok = when (kind) {
                    "txt" -> saveBytes(
                        ctx, "$base.txt", "text/plain", textOfAll(shown).toByteArray(Charsets.UTF_8),
                    )

                    "docx" -> saveBytes(
                        ctx,
                        "$base.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        docxOfAll(shown),
                    )

                    else -> saveMarkdown(ctx, "$base.md", markdownOfAll(shown))
                }
                android.widget.Toast.makeText(
                    ctx,
                    ctx.getString(if (ok) R.string.art_export_ok else R.string.art_export_fail),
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
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.exp_title)) },
        text = {
            Column {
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
private fun ArticleRow(a: Article, dragging: Boolean, onClick: () -> Unit) {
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
        val preview = a.body.replace('\n', ' ').replace('\r', ' ').trim().take(48)
        if (preview.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                preview,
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
                        enabled = newName.isNotBlank(),)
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
                TextButton(tr(R.string.vol_rename), onClick = { onRename(draft.trim()) })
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
private fun WritingSummary(logs: List<WritingLog>, onClick: () -> Unit) {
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
private fun WritingStatsDialog(logs: List<WritingLog>, onDismiss: () -> Unit) {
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
