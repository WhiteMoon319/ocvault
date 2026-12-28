package com.whitemoon319.ocvault.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Search
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import com.whitemoon319.ocvault.ui.time.showHistoryIfActive
import com.whitemoon319.ocvault.ui.time.Shelf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.repo.SearchHit
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.Tag
import com.whitemoon319.ocvault.ui.text.tr

/**
 * 全局搜索。
 *
 * ── 和档案页那个搜索框的区别 ────────────────────────────────────
 *
 * 档案页的搜索只筛**当前企划的角色**，用的是已经在内存里的那份列表，打字即出。
 * 这里搜的是**全部企划的全部角色 / 设定 / 关系**，每次都要读全表、解 JSON，
 * 所以：防抖 300ms + 取消上一次 + 结果显示「在哪个企划」。
 *
 * ── 为什么结果不分页 ────────────────────────────────────────────
 *
 * 每类各取前 30 条。一个作者一天写不了 30 个同名的角色；真到那一步，
 * 需要的是更好的关键词，不是第 31 条结果。
 */
@Composable
fun SearchScreen(
    vm: VaultViewModel,
    onBack: () -> Unit,
    onOpen: (kind: String, id: String, projectId: String) -> Unit,
    /** 角色结果的快捷入口：直接打开聚焦该角色的关系图 */
    onOpenGraph: (id: String, projectId: String) -> Unit = { _, _ -> },
) {
    if (showHistoryIfActive(vm, Shelf.All, onBack)) return
    val hits by vm.searchHits.collectAsStateWithLifecycle()
    val searching by vm.searching.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }

    /*
     * 防抖。
     *
     * key 是 query：每敲一个字都会重启这个 effect，上一次的 delay 被取消，
     * 300ms 内没继续输入才真正发查询。`vm.search` 内部还会再取消上一次任务，
     * 两重保险 —— 中途某次查询已经在跑时，光靠这里取消不了它。
     */
    LaunchedEffect(query) {
        vm.search(query)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.label_close))
                    }
                },
                title = tr(R.string.search_title),
                color = MaterialTheme.colorScheme.background,
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                label = tr(R.string.search_hint),

                useLabelAsPlaceholder = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.padding(start = Spacing.lg, end = Spacing.sm)) },
                singleLine = true,
            )
            Spacer(Modifier.height(Spacing.sm))

            when {
                searching -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        CircularProgressIndicator(Modifier.padding(top = 48.dp))
                    }
                }
                query.isBlank() -> Hint(tr(R.string.search_idle_hint))
                hits.isEmpty() -> Hint(tr(R.string.search_empty_hint))
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(hits, key = { it.kind + it.id }) { hit ->
                        SearchRow(
                            hit = hit,
                            onClick = { onOpen(hit.kind, hit.id, hit.projectId) },
                            onOpenGraph = if (hit.kind == "oc") {
                                { onOpenGraph(hit.id, hit.projectId) }
                            } else null,
                        )
                        ListItemDivider(startInset = 16.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 48.dp),
        )
    }
}

@Composable
private fun SearchRow(hit: SearchHit, onClick: () -> Unit, onOpenGraph: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.snug),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Tag(text = tr(kindLabel(hit.kind)))
                Text(
                    text = hit.title.ifBlank { tr(R.string.label_untitled) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hit.snippet.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hit.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hit.project.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hit.project,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(Spacing.sm))
        if (onOpenGraph != null) {
            IconButton(onClick = onOpenGraph) {
                Icon(Icons.Outlined.AccountTree, contentDescription = tr(R.string.rel_open_graph))
            }
        }
    }
}

/**
 * 种类 → 资源 id。
 *
 * 与 `TrashScreen.kindLabel` 是同一张表。两处都只有四行，暂时各留一份；
 * 如果出现第三处，就该抽到 `ui/components` 里了 —— 现在抽，是为了一个
 * 四行函数引入跨包依赖，不值。
 */
private fun kindLabel(kind: String): Int = when (kind) {
    "oc" -> R.string.label_character
    "world" -> R.string.label_lore
    "relation" -> R.string.label_relation
    "article" -> R.string.label_article
    "project" -> R.string.label_project
    "timeline" -> R.string.label_timeline
    else -> R.string.trash_kind_other
}