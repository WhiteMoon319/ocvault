package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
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
    val groups = remember(articles) {
        articles
            .sortedWith(
                compareBy(
                    { it.book.isBlank() },
                    { it.book },
                    { it.order },
                    { -it.updatedAt },
                )
            )
            .groupBy { it.book.trim() }
    }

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
        if (articles.isEmpty()) {
            Box(
                Modifier.fillMaxSize().padding(pad).padding(32.dp),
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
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
                        ArticleRow(a, onClick = { onOpen(a.id) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleRow(a: Article, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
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