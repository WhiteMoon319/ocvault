package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.delay

/** 单篇超过这个字数就提示拆章。只提示，不截 —— 那是用户的稿子 */
private const val SOFT_LIMIT = 15_000

/**
 * 编辑一篇文章。
 *
 * ── 为什么全屏、没有侧栏 ────────────────────────────────────
 * 写作软件里这叫 Focus Mode（novelWriter 有、Scrivener 有）：写作时干扰最少，
 * 结构性的东西（作品 / 分类 / 关联）都收进顶栏那个「信息」里。
 *
 * ── 为什么正文是 BasicTextField 而不是 OutlinedTextField ──
 * 后者自带边框、内边距和内部滚动，一篇文章几千字时滚动会和外面叠在一起。
 * 正文要的就是「一整块可以随意滚的纸」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleEditScreen(vm: VaultViewModel, id: String, onBack: () -> Unit) {
    var draft by remember(id) { mutableStateOf<Article?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        draft = vm.loadArticle(id)
        loaded = true
    }
    /*
     * 自动保存用 800ms，比角色页的 500ms 长。
     *
     * 正文打字密度远高于填字段：500ms 差不多是「写完半句」的节奏，每次都要
     * 序列化整篇再写库。800ms 是「停一下」的量级，主观上仍然是即时保存。
     */
    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(800)
        vm.saveArticle(d)
    }
    /* 离开时再兜一次：800ms 内按返回键的话，上面那个 effect 还没跑到 */
    DisposableEffect(id) {
        onDispose { draft?.let { vm.saveArticle(it) } }
    }

    val a = draft
    if (a == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                if (loaded) tr(R.string.ed_gone) else tr(R.string.ed_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
                    }
                },
                title = {},
                actions = {
                    IconButton(onClick = { showInfo = true }) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = tr(R.string.art_info),
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = tr(R.string.art_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            /* ── 标题 ── */
            val titleStyle = MaterialTheme.typography.headlineSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
            )
            BasicTextField(
                value = a.title,
                onValueChange = { draft = a.copy(title = it) },
                textStyle = titleStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (a.title.isEmpty()) {
                            Text(
                                tr(R.string.art_untitled),
                                style = titleStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }
                        inner()
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            /* ── 正文 ── */
            val bodyStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(
                lineHeight = 26.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = a.body,
                    onValueChange = { draft = a.copy(body = it) },
                    textStyle = bodyStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (a.body.isEmpty()) {
                                Text(
                                    tr(R.string.art_body_hint),
                                    style = bodyStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                )
                            }
                            inner()
                        }
                    },
                )
                /* 末尾留白：不然最后一行永远贴着底栏 */
                Spacer(Modifier.height(80.dp))
            }

            /* ── 状态条 ── */
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    tr(R.string.art_words_n, a.wordCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    tr(R.string.art_autosave),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.weight(1f))
                if (a.wordCount > SOFT_LIMIT) {
                    Text(
                        tr(R.string.art_too_long),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (showInfo) {
        ArticleInfoDialog(
            article = a,
            onDismiss = { showInfo = false },
            onChange = { draft = it },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr(R.string.art_delete)) },
            text = { Text(tr(R.string.art_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteArticle(id) { onBack() }
                }) {
                    Text(tr(R.string.art_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(tr(R.string.cancel))
                }
            },
        )
    }
}

/** 作品 / 分类。写作时看不见，需要时点顶栏那个 ⓘ */
@Composable
private fun ArticleInfoDialog(
    article: Article,
    onDismiss: () -> Unit,
    onChange: (Article) -> Unit,
) {
    var book by remember(article.id) { mutableStateOf(article.book) }
    var category by remember(article.id) { mutableStateOf(article.category) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = book,
                    onValueChange = { book = it },
                    label = { Text(tr(R.string.art_book)) },
                    placeholder = { Text(tr(R.string.art_book_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text(tr(R.string.art_category)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onChange(article.copy(book = book.trim(), category = category.trim()))
                onDismiss()
            }) {
                Text(tr(R.string.ans_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) }
        },
    )
}