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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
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
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr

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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleScreen(vm: VaultViewModel, onOpen: (String) -> Unit) {
    val articles by vm.articles.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }

    /*
     * 分类不是枚举，是用户自己起的自由文本，所以从现有数据里现抓。
     * 只有一个分类时不出筛选条 —— 一个选项没什么可筛的。
     */
    val cats = remember(articles) {
        articles.map { it.category.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    /*
     * 搜索直接扫正文，不建索引：几十篇文章加起来几十 KB，每次按键扫一遍是毫秒级。
     * 上索引反而要处理「正文改了索引没更新」，那是给自己找 bug。
     */
    val shown = remember(articles, q, cat) {
        articles.filter { a ->
            (cat == null || a.category.trim() == cat) &&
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
    var localIds by remember(shown) {
        mutableStateOf(
            shown
                .sortedWith(
                    compareBy(
                        { it.book.isBlank() },
                        { it.book },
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
    val groups = remember(ordered) { ordered.groupBy { it.book.trim() } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        tr(R.string.tab_articles),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                actions = {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    IconButton(onClick = {
                        val ok = saveMarkdown(
                            ctx,
                            "尺素寸心-文章合集-${System.currentTimeMillis()}.md",
                            markdownOfAll(shown),
                        )
                        android.widget.Toast.makeText(
                            ctx,
                            ctx.getString(if (ok) R.string.art_export_ok else R.string.art_export_fail),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }) {
                        Icon(
                            Icons.Outlined.IosShare,
                            contentDescription = tr(R.string.art_export_all),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.createArticle { onOpen(it) } },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.art_new)) },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (articles.isNotEmpty()) {
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    placeholder = { Text(tr(R.string.art_search)) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (q.isNotEmpty()) {
                            IconButton(onClick = { q = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = null)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
                if (cats.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = cat == null,
                            onClick = { cat = null },
                            label = { Text(tr(R.string.art_all_cats)) },
                        )
                        cats.forEach { c ->
                            FilterChip(
                                selected = cat == c,
                                onClick = { cat = if (cat == c) null else c },
                                label = { Text(c) },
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
                        Spacer(Modifier.height(6.dp))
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
                        start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    groups.forEach { (book, list) ->
                        item(key = "book-$book") {
                            Text(
                                book.ifBlank { tr(R.string.art_uncategorized) },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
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
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
            }
        }
    }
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
            .padding(horizontal = 8.dp, vertical = 12.dp),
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
        Spacer(Modifier.height(4.dp))
        Text(
            tr(R.string.art_meta, a.category, a.wordCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/* ───────────────────────── 导出 ───────────────────────── */

/**
 * 写成 .md 放进「下载/尺素寸心」。
 *
 * 走 MediaStore 的 `RELATIVE_PATH` + `IS_PENDING`，和关系图导出 PNG 同一套路，
 * 不需要任何存储权限。代价是 Android 10 以下没这两个字段 —— 那里返回 false，
 * 上层提示一句。为两代老系统给所有新系统用户加一个授权框，不划算。
 */
private fun saveMarkdown(ctx: android.content.Context, name: String, text: String): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
    val resolver = ctx.contentResolver
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/markdown")
        put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/尺素寸心")
        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(
        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
    ) ?: return false
    val ok = runCatching {
        resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
    }.getOrDefault(false)
    values.clear()
    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    return ok
}

/** 文件名里不能有的字符一律换成下划线；太长也只取前 40 个字 */
private fun safeName(s: String, fallback: String): String {
    val t = s.replace(Regex("[\\\\/:*?\"<>|\r\n\t]"), "_").trim().take(40)
    return t.ifBlank { fallback }
}

private fun markdownOf(a: Article, ocs: List<Oc>): String {
    val sb = StringBuilder()
    sb.append("# ").append(a.title.ifBlank { "未命名" }).append("\n\n")
    sb.append(a.body.trim()).append("\n\n")
    sb.append("---\n\n")
    val names = a.linkedOcIds.mapNotNull { id -> ocs.firstOrNull { it.id == id }?.name }
        .filter { it.isNotBlank() }
    sb.append("分类：").append(a.category.ifBlank { "—" })
        .append(" · ").append(a.wordCount).append(" 字")
    if (names.isNotEmpty()) sb.append(" · 涉及：").append(names.joinToString("、"))
    sb.append("\n")
    return sb.toString()
}

/**
 * 整部导出：按「作品」分一级标题，每篇二级。这是 novelWriter 的
 * Build Manuscript —— 把散着的文件拼成一份可以发给别人看的东西。
 */
private fun markdownOfAll(articles: List<Article>): String {
    val sb = StringBuilder()
    sb.append("# 尺素寸心 · 文章合集\n\n")
    val groups = articles
        .sortedWith(compareBy({ it.book.isBlank() }, { it.book }, { it.order }, { -it.updatedAt }))
        .groupBy { it.book.trim() }
    groups.forEach { (book, list) ->
        sb.append("\n# ").append(book.ifBlank { "未归类" }).append("\n")
        list.forEach { a ->
            sb.append("\n## ").append(a.title.ifBlank { "未命名" }).append("\n\n")
            sb.append(a.body.trim()).append("\n")
        }
    }
    return sb.toString()
}

/** 把一个元素从 from 挪到 to，其余保持相对顺序 */
private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to) return this
    val out = toMutableList()
    out.add(to, out.removeAt(from))
    return out
}
