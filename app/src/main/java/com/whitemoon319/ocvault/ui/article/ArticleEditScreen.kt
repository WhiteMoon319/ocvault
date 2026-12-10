package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.basic.TextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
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
import androidx.compose.ui.text.TextRange
import androidx.compose.material3.FilterChip
import com.whitemoon319.ocvault.ui.design.Switch
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.inlineTagsOf
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.text.diffText
import com.whitemoon319.ocvault.ui.text.outlineOf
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
 *
 * ── 为什么要维护 linkedOcIds，而不是只留文本 ──────────────
 * novelWriter 的 `@char:李世民` 只是字符串匹配：角色一改名，引用就断了。
 * 我们有角色的 id，所以插入时写 id、保存时再扫一遍正文补齐 ——
 * 改名不断链，手打的 `@名字` 也认。角色页那头的反向查询才有意义。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleEditScreen(
    vm: VaultViewModel,
    id: String,
    onBack: () -> Unit,
    onOpenOc: (String) -> Unit = {},
) {
    var draft by remember(id) { mutableStateOf<Article?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showMention by remember { mutableStateOf(false) }
    /*
     * AI 面板默认收起。任务状态活在 ViewModel 里，所以用户关掉面板去别处，
     * 请求照样跑完、结果还在；回来点开就能接着看。
     */
    var showAi by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var findQ by remember { mutableStateOf("") }
    var replaceQ by remember { mutableStateOf("") }
    var findIndex by remember { mutableStateOf(0) }
    /*
     * 正文用 TextFieldValue 而不是 String：@ 引用要「插在光标处」，
     * 拿不到 selection 就只能追加到末尾，那没法用。
     */
    var field by remember(id) { mutableStateOf(TextFieldValue("")) }

    val ocs by vm.ocs.collectAsStateWithLifecycle()
    /* 世界条目：信息对话框里勾选「涉及的世界」用 */
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    /*
     * 校对任务状态。只认本文的：别的文章的结果不该在这个页面弹出来，
     * 所以下面用它之前会再比对一次 articleId。
     */
    val polishState by vm.polish.collectAsStateWithLifecycle()

    /*
     * 副本后缀在这里先算好。
     *
     * `tr()` 是 @Composable —— 只能在组合作用域里调用。如果直接写在
     * `onDuplicate = { ... }` 这种普通 lambda 里，编译期就会报
     * 「@Composable invocations can only happen from the context of a
     * @Composable function」，而这行报错离真正的原因挺远。
     */
    val copySuffix = tr(R.string.art_copy_suffix)

    /* 时间轴：文章挂在它的某个事件上，见 ArticleInfoDialog 里的「讲的是哪一刻」 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()

    /* 目录每次正文变了重扫：一万字扫一遍是毫秒级，比维护一份「脏了没」便宜 */
    val outline = remember(field.text) { outlineOf(field.text) }

    /*
     * 所有命中位置。
     *
     * 不建索引、不缓存到别处：正文最坏也就一万多字，每改一个字符重扫一遍
     * 是毫秒级；缓存反而要处理「正文变了但缓存没更新」。
     */
    val matches = remember(field.text, findQ) {
        if (findQ.isEmpty()) {
            emptyList<Int>()
        } else {
            buildList {
                var i = field.text.indexOf(findQ, ignoreCase = true)
                while (i >= 0) {
                    add(i)
                    i = field.text.indexOf(findQ, i + 1, ignoreCase = true)
                }
            }
        }
    }

    /*
     * 跳到第 i 个匹配。
     *
     * 用 selection 而不是自绘高亮：BasicTextField 没有「给某一段画背景」的
     * 钩子，而选中区间它原生支持 —— 顺带还白拿了「选中即滚到可见」。
     */
    fun gotoMatch(i: Int) {
        if (matches.isEmpty()) return
        val idx = ((i % matches.size) + matches.size) % matches.size
        findIndex = idx
        val pos = matches[idx]
        field = field.copy(selection = TextRange(pos, pos + findQ.length))
    }

    fun replaceCurrent() {
        if (matches.isEmpty()) return
        val pos = matches[findIndex.coerceIn(0, matches.lastIndex)]
        val next = field.text.substring(0, pos) + replaceQ + field.text.substring(pos + findQ.length)
        field = TextFieldValue(next, TextRange(pos + replaceQ.length))
        draft = draft?.copy(body = next)
    }

    fun replaceAllMatches() {
        if (matches.isEmpty()) return
        val next = field.text.replace(findQ, replaceQ, ignoreCase = true)
        field = TextFieldValue(next)
        draft = draft?.copy(body = next)
        findIndex = 0
    }
    /*
     * 全部文章只用来收集「这本书叫什么」—— 作品和分类都是自由文本，
     * 已有的值就是最好的候选，不用另外维护一张字典表。
     */
    val allArticles by vm.allArticles.collectAsStateWithLifecycle()
    val books = remember(allArticles) {
        allArticles.map { it.book.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val cats = remember(allArticles) {
        allArticles.map { it.category.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    /* 打出一个 @ 时记住它的位置，选中角色后要把这个 @ 一起替换掉 */
    var mentionAt by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(id) {
        val a = vm.loadArticle(id)
        draft = a
        if (a != null) field = TextFieldValue(a.body)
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
        /* 先把正文里出现的人补进关联（手打的 @名字 也算）。补完回写一次，下一轮再存 */
        val mentioned = ocs.mapNotNull { oc ->
            if (oc.name.isNotBlank() && d.body.contains("@" + oc.name)) oc.id else null
        }
        val merged = (d.linkedOcIds + mentioned).distinct()
        if (merged.size != d.linkedOcIds.size) {
            draft = d.copy(linkedOcIds = merged)
            return@LaunchedEffect
        }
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
                    IconButton(onClick = { showOutline = true }) {
                        Icon(
                            Icons.Outlined.MenuBook,
                            contentDescription = tr(R.string.outline_title),
                        )
                    }
                    IconButton(onClick = { showFind = !showFind }) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = tr(R.string.find_title),
                        )
                    }
                    IconButton(onClick = { showExport = true }) {
                        Icon(
                            Icons.Outlined.IosShare,
                            contentDescription = tr(R.string.art_export),
                        )
                    }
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

            /* ── 查找替换 ── */
            if (showFind) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = findQ,
                            onValueChange = {
                                findQ = it
                                /* 换关键词就从头数，否则「3/5」会指到新结果的中段 */
                                findIndex = 0
                            },
                            label = tr(R.string.find_placeholder),

                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            when {
                                findQ.isEmpty() -> ""
                                matches.isEmpty() -> tr(R.string.find_none)
                                else -> tr(
                                    R.string.find_count,
                                    findIndex.coerceIn(0, matches.lastIndex) + 1,
                                    matches.size,
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                        IconButton(
                            onClick = { gotoMatch(findIndex - 1) },
                            enabled = matches.isNotEmpty(),
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null)
                        }
                        IconButton(
                            onClick = { gotoMatch(findIndex + 1) },
                            enabled = matches.isNotEmpty(),
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null)
                        }
                        IconButton(onClick = { showFind = false }) {
                            Icon(Icons.Outlined.Close, contentDescription = tr(R.string.label_close))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = replaceQ,
                            onValueChange = { replaceQ = it },
                            label = tr(R.string.find_replace_hint),

                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { replaceCurrent() }, enabled = matches.isNotEmpty()) {
                            Text(
                                tr(R.string.find_replace),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        TextButton(onClick = { replaceAllMatches() }, enabled = matches.isNotEmpty()) {
                            Text(
                                tr(R.string.find_replace_all),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }

            /* ── 正文 ── */
            /*
             * 正文排版。
             *
             * 缩进用 `TextIndent(firstLine = 2.em)` —— `em` 是相对字号算的，
             * 调大字号时缩进跟着放大，两格始终是「两个字」，不用跟着改单位。
             *
             * 字号三档而不是滑杆：写作时要的是「看着舒服」，不是调参。
             */
            val bodySize = when (settings.articleFontScale) {
                0 -> 15.sp
                2 -> 20.sp
                else -> 17.sp
            }
            val bodyStyle: TextStyle = TextStyle(
                fontSize = bodySize,
                lineHeight = bodySize * 1.8f,
                color = MaterialTheme.colorScheme.onSurface,
                textIndent = TextIndent(
                    firstLine = if (settings.articleIndent) 2.em else 0.em,
                ),
            )
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = field,
                    onValueChange = { nv ->
                        val before = field.text
                        field = nv
                        draft = a.copy(body = nv.text)
                        /*
                         * 刚打出一个 @ 就直接弹角色选择器。
                         *
                         * 判据是「长度 +1 且光标本前那个字符是 @」—— 粘一大段
                         * 含 @ 文字的进来不该弹，那不是要引用谁。
                         */
                        val caret = nv.selection.start
                        if (nv.text.length == before.length + 1 &&
                            caret in 1..nv.text.length &&
                            nv.text[caret - 1] == '@'
                        ) {
                            mentionAt = caret
                            showMention = true
                        }
                    },
                    textStyle = bodyStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        Box {
                            if (field.text.isEmpty()) {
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
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = { showMention = true }) {
                    Text(tr(R.string.art_mention), style = MaterialTheme.typography.labelMedium)
                }
                /*
                 * 校对入口放状态条而不是顶栏：顶栏已经挤了导出、信息、删除三个图标，
                 * 再塞一个就变成一排小点。状态条本来就在讲「这篇现在什么状态」，
                 * 校对也是状态的一部分。
                 */
                TextButton(onClick = { showAi = true }) {
                    Text(tr(R.string.art_ai), style = MaterialTheme.typography.labelMedium)
                }
                /*
                 * 设定速查。
                 *
                 * 移动端做不了「正文里悬停看卡片」—— BasicTextField 不支持点击
                 * 文本内的某个词。所以退一步：把本篇涉及的角色和世界列出来，
                 * 点一下跳过去看。写作时忘设定是真实痛点，但解决它不必推翻
                 * 纯文本架构。
                 */
                TextButton(onClick = { showCast = true }) {
                    Text(tr(R.string.art_cast), style = MaterialTheme.typography.labelMedium)
                }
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
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
        }
    }

    if (showInfo) {
        ArticleInfoDialog(
            article = a,
            ocs = ocs,
            books = books,
            cats = cats,
            indent = settings.articleIndent,
            fontScale = settings.articleFontScale,
            onLayout = { ind, fs -> vm.setArticleLayout(ind, fs) },
            onDismiss = { showInfo = false },
            onChange = { draft = it },
            onDuplicate = {
                showInfo = false
                vm.duplicateArticle(id, copySuffix)
            },
            onUnlink = { oc ->
                val d = draft
                if (d != null && oc.name.isNotBlank()) {
                    /*
                     * 把正文里的「@名字」换成「名字」：去掉了 @，下次保存时扫描
                     * 就找不到，关联才不会又被加回来。
                     *
                     * 光标要夹到新长度内 —— 替换会让正文变短，原来的 offset 可能
                     * 越界，TextFieldValue 会直接抛。
                     */
                    val newBody = d.body.replace("@" + oc.name, oc.name)
                    field = TextFieldValue(
                        newBody,
                        TextRange(field.selection.start.coerceIn(0, newBody.length)),
                    )
                    draft = d.copy(
                        linkedOcIds = d.linkedOcIds - oc.id,
                        body = newBody,
                    )
                }
                showInfo = false
            },
            stamp = a.stamp,
            eras = timeline.eras,
            events = timeline.events,
            onStamp = { draft = a.copy(stamp = it) },
            worlds = worlds,
        )
    }
    if (showMention) {
        MentionDialog(
            ocs = ocs,
            onDismiss = { showMention = false },
            onPick = { name ->
                showMention = false
                val txt = field.text
                val sel = field.selection
                val base = mentionAt
                    ?: (if (sel.collapsed) sel.start else sel.min)
                val pos = base.coerceIn(0, txt.length)
                /* 打 @ 进来的那条路：把那个 @ 一并吃掉，否则会出现 @@李世民 */
                val start = if (pos > 0 && txt[pos - 1] == '@') pos - 1 else pos
                val ins = "@$name"
                val next = txt.substring(0, start) + ins + txt.substring(pos)
                field = TextFieldValue(next, TextRange(start + ins.length))
                draft = a.copy(body = next)
                mentionAt = null
            },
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
    if (showAi) {
        ArticleAiDialog(
            state = polishState?.takeIf { it.articleId == id },
            current = field.text,
            onStart = { mode -> vm.startPolish(id, field.text, mode) },
            onApply = { text ->
                /*
                 * 只在用户点「采用」时才落地。
                 *
                 * 光标放回末尾而不是保留原位置：改写之后原光标位置的含义已经变了，
                 * 硬留着会把光标落在句子中间。
                 */
                field = TextFieldValue(text, TextRange(text.length))
                draft = a.copy(body = text)
                vm.clearPolish()
                showAi = false
            },
            onDismiss = {
                showAi = false
                vm.clearPolish()
            },
        )
    }

    if (showExport) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        ExportDialog(
            onPick = { kind ->
                showExport = false
                /* 标题当文件名，导的是这一篇 */
                val base = safeName(a.title, "article")
                val ok = when (kind) {
                    "txt" -> saveBytes(
                        ctx, "$base.txt", "text/plain", textOf(a).toByteArray(Charsets.UTF_8),
                    )

                    "docx" -> saveBytes(
                        ctx,
                        "$base.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        docxOfAll(listOf(a)),
                    )

                    else -> saveMarkdown(ctx, "$base.md", markdownOf(a, ocs))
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

    if (showCast) {
        CastDialog(
            article = a,
            ocs = ocs,
            worlds = worlds,
            eras = timeline.eras,
            onOpenOc = onOpenOc,
            onDismiss = { showCast = false },
        )
    }

    if (showOutline) {
        AlertDialog(
            onDismissRequest = { showOutline = false },
            title = { Text(tr(R.string.outline_title)) },
            text = {
                if (outline.isEmpty()) {
                    Text(
                        tr(R.string.outline_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(outline) { item ->
                            Text(
                                item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        /*
                                         * 把光标放到那一行 —— BasicTextField 会跟着滚过去。
                                         * 不选中整行：光标比选区更轻，跳完还能继续写。
                                         */
                                        field = field.copy(selection = TextRange(item.offset))
                                        showOutline = false
                                    }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOutline = false }) { Text(tr(R.string.label_close)) }
            },
        )
    }
}

/**
 * AI 校对 / 润色面板。
 *
 * ── 为什么结果必须经用户点头才落地 ──────────────────────────
 *
 * 模型返回的是**改好的全文**，不是补丁。直接写回有两个挽回不了的后果：
 * 一是它可能顺手「精简」掉一整段（prompt 压得住大部分情况，压不住全部），
 * 二是正文是 BasicTextField 的本地 state，**没有 undo 栈** —— 覆盖之后就撤不回来了。
 *
 * 所以这里只出建议：先看字数变化、看它自己列了哪些改动，再决定用不用。
 *
 * ── 为什么还要跟 [current] 比一次 ──────────────────────────
 *
 * 一次请求十几秒到一分钟，用户在这期间接着往下写是常态。而结果对应的是
 * 提交那一刻的稿子 —— 闷头采用会把中间写的那几段抹掉。比出来不一样就直说。
 */
@Composable
private fun ArticleAiDialog(
    state: VaultViewModel.PolishState?,
    current: String,
    onStart: (String) -> Unit,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf("proof") }
    val busy = state?.busy == true
    val result = state?.result
    val original = state?.original ?: ""
    val stale = result != null && original != current

    /*
     * diff 在本地算，不问模型。
     *
     * 模型给的是它「觉得自己改了什么」，经常和实际情况对不上（摘片段时裁字、
     * 漏报、这次五处下次三处）。而原文和改后全文都在手上，自己对齐是确定性的，
     * 还能算出「其余 N 句一字未动」——那句才是用户真正想要的保证。
     */
    val diff = remember(original, result?.text) {
        if (result == null) null else diffText(original, result.text)
    }

    AlertDialog(
        /* 跑着的时候不让点外面关掉：关了看不到结果，回头还得重新等一次 */
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(R.string.art_ai_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            tr(R.string.art_ai_running),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    result != null -> {
                        Text(
                            tr(R.string.art_ai_chars, original.length, result.text.length),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (stale) {
                            Text(
                                tr(R.string.art_ai_stale),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        when {
                            diff == null || diff.isIdentical -> Text(
                                tr(R.string.art_ai_no_notes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            else -> {
                                Text(
                                    tr(R.string.art_ai_notes, diff.changed, diff.sameSentences),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                /*
                                 * 单处改动超过 400 字就不列了。
                                 *
                                 * 那通常意味着模型整篇重写了（或者 LCS 退化成了
                                 * 整篇一处），把 3000 字塞进对话框没法看，也不
                                 * 比直接读全文方便。说清楚，让人采用后自己看。
                                 */
                                val bulk = diff.changes.any {
                                    it.before.sumOf { s -> s.length } +
                                        it.after.sumOf { s -> s.length } > 400
                                }
                                if (bulk) {
                                    Text(
                                        tr(R.string.art_ai_bulk),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                } else {
                                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                                        items(diff.changes) { h ->
                                            Column(Modifier.padding(vertical = 4.dp)) {
                                                val before = h.before.joinToString("").trim()
                                                val after = h.after.joinToString("").trim()
                                                if (before.isNotBlank()) {
                                                    Text(
                                                        before,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                if (after.isNotBlank()) {
                                                    Text(
                                                        after,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    state?.error != null -> Text(
                        state?.error ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )

                    else -> {
                        FilterChip(
                            selected = mode == "proof",
                            onClick = { mode = "proof" },
                            label = { Text(tr(R.string.art_ai_proof)) },
                        )
                        Text(
                            tr(R.string.art_ai_proof_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(4.dp))
                        FilterChip(
                            selected = mode == "polish",
                            onClick = { mode = "polish" },
                            label = { Text(tr(R.string.art_ai_polish)) },
                        )
                        Text(
                            tr(R.string.art_ai_polish_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            tr(R.string.art_ai_limit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                busy -> Unit
                result != null -> TextButton(onClick = { onApply(result.text) }) {
                    Text(tr(R.string.art_ai_apply))
                }
                state?.error != null -> TextButton(onClick = onDismiss) {
                    Text(tr(R.string.cancel))
                }
                else -> TextButton(onClick = { onStart(mode) }) {
                    Text(tr(R.string.art_ai_start))
                }
            }
        },
        dismissButton = {
            if (!busy) {
                TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) }
            }
        },
    )
}

/** 作品 / 分类 / 已关联的角色。写作时看不见，需要时点顶栏那个 ⓘ */
@Composable
private fun ArticleInfoDialog(
    article: Article,
    ocs: List<Oc>,
    books: List<String>,
    cats: List<String>,
    indent: Boolean,
    fontScale: Int,
    onLayout: (Boolean, Int) -> Unit,
    onDismiss: () -> Unit,
    onChange: (Article) -> Unit,
    onDuplicate: () -> Unit,
    onUnlink: (Oc) -> Unit,
    stamp: Stamp?,
    eras: List<Era>,
    events: List<TimelineEvent>,
    onStamp: (Stamp?) -> Unit,
    worlds: List<WorldEntry>,
) {
    var book by remember(article.id) { mutableStateOf(article.book) }
    var category by remember(article.id) { mutableStateOf(article.category) }
    /*
     * 关联的世界条目。和角色不同，这里不自动扫正文。
     *
     * 角色名通常两三个字以上、而且作者会用 @ 显式提及；世界条目的名字经常
     * 是「唐」「长安」这种一两个字，正文里随便出现就自动挂上 —— 一篇写长安
     * 的文章会被挂上十几条，那不是关联，是噪音。
     */
    var worldIds by remember(article.id) { mutableStateOf(article.linkedWorldIds) }
    /* 标签：输入框里的临时值和已确认的列表分开存，避免「边打边存」 */
    var tags by remember(article.id) { mutableStateOf(article.tags) }
    var tagInput by remember { mutableStateOf("") }
    /* 正文里写的 #标签：只读，不存库（理由见 Tags.kt） */
    val inline = remember(article.body) { inlineTagsOf(article.body) }
    var showMoment by remember { mutableStateOf(false) }
    /* 保留整个 Oc 而不是只留名字：解除关联时要拿 id */
    val linkedOcs = remember(article.linkedOcIds, ocs) {
        article.linkedOcIds.mapNotNull { lid -> ocs.firstOrNull { it.id == lid } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                /*
                 * 从属：能点就别让人手打。
                 *
                 * 作品名和分类都是自由文本，写第二篇时手打「唐」很可能打成「唐朝」，
                 * 于是列表里多出一个只有一个成员的分组。已有的值直接摆成 chips，
                 * 想新建还是往下那个输入框。
                 */
                if (books.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        books.forEach { b ->
                            FilterChip(
                                selected = book.trim() == b,
                                onClick = { book = if (book.trim() == b) "" else b },
                                label = { Text(b) },
                            )
                        }
                    }
                }
                TextField(
                    value = book,
                    onValueChange = { book = it },
                    label = tr(R.string.art_book),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (cats.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        cats.forEach { c ->
                            FilterChip(
                                selected = category.trim() == c,
                                onClick = { category = if (category.trim() == c) "" else c },
                                label = { Text(c) },
                            )
                        }
                    }
                }
                TextField(
                    value = category,
                    onValueChange = { category = it },
                    label = tr(R.string.art_category),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                /*
                 * ── 标签 ────────────────────────────────────────────────
                 *
                 * 和上面两个不一样：作品和分类是「这篇在哪儿」，标签是
                 * 「这篇里有什么」。后者天然是多值的，而且跨卷跨分类。
                 *
                 * 输入时 `#` 会被吃掉 —— 作者习惯打 #唐，存进去的应该是「唐」，
                 * 否则筛选时 `#唐` 和 `唐` 会变成两个标签。
                 */
                Text(
                    tr(R.string.art_tags),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                /*
                 * 正文里写的 #标签 单独列一行、不可点。
                 *
                 * 它们不存进 tags（存了删不掉），所以这里只能看不能删 ——
                 * 要改就去正文改那几个字。不说清楚的话，用户会以为这里是坏的。
                 */
                if (inline.isNotEmpty()) {
                    Text(
                        tr(R.string.art_tags_inline, inline.joinToString(" ") { "#$it" }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (tags.isNotEmpty()) {
                    Column {
                        tags.forEach { t ->
                            AssistChip(
                                onClick = { tags = tags - t },
                                label = { Text("$t ×") },
                                modifier = Modifier.padding(end = 8.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = tr(R.string.art_tag_hint),

                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = tagInput.isNotBlank(),
                        onClick = {
                            val t = tagInput.trim().trimStart('#').trim()
                            if (t.isNotBlank() && t !in tags) tags = tags + t
                            tagInput = ""
                        },
                    ) { Text(tr(R.string.art_tag_add)) }
                }
                /* ── 排版（全局，点了就生效，不等确定） ── */
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Text(
                    tr(R.string.art_layout),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr(R.string.art_indent),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = indent, onCheckedChange = { onLayout(it, fontScale) })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        tr(R.string.art_font),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    listOf(
                        R.string.art_font_small,
                        R.string.art_font_mid,
                        R.string.art_font_large,
                    ).forEachIndexed { i, res ->
                        FilterChip(
                            selected = fontScale == i,
                            onClick = { onLayout(indent, i) },
                            label = { Text(tr(res)) },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                if (linkedOcs.isNotEmpty()) {
                    Text(
                        tr(R.string.art_linked_n, linkedOcs.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    /*
                     * 可点 = 可以取消引用。
                     *
                     * 关联原来只能加不能减：正文里删掉「@李世民」之后，linkedOcIds
                     * 里那条还在（保存时取并集，为的是角色改名后靠 id 不断链），
                     * 角色页于是继续显示「他被写进这篇」。
                     *
                     * 取消不能只是删 id —— 下次保存扫描正文又会加回来。真正的
                     * 「取消引用」是把正文里的 @ 也去掉，这样扫描才扫不到。
                     */
                    Column {
                        linkedOcs.forEach { oc ->
                            AssistChip(
                                onClick = { onUnlink(oc) },
                                label = {
                                    Text(oc.name.ifBlank { tr(R.string.ed_untitled) } + " ×")
                                },
                                modifier = Modifier.padding(end = 8.dp, bottom = 4.dp),
                            )
                        }
                    }
                    Text(
                        tr(R.string.art_unlink_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (worlds.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Text(
                        tr(R.string.art_worlds),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    /* 勾选式而不是搜索式：世界条目通常十几个，一屏就摆得下 */
                    worlds.forEach { w ->
                        val on = w.id in worldIds
                        AssistChip(
                            onClick = {
                                worldIds = if (on) worldIds - w.id else worldIds + w.id
                            },
                            label = {
                                Text(
                                    w.title.ifBlank { tr(R.string.ed_untitled) } +
                                        if (on) " ✓" else ""
                                )
                            },
                            modifier = Modifier.padding(end = 8.dp, bottom = 4.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                /*
                 * 挂到时间轴。
                 *
                 * ── 为什么选「事件」而不是自由挑年月日 ──────────────────
                 *
                 * `Article.stamp` 是 Stamp（年月日），但时间轴上显示文章靠的是
                 * 「和某个事件的 stamp 相等」。让用户自由填日期，很容易填出一个
                 * 轴上根本不存在的事件点 —— 那篇文章就永远不出现了，而且看不
                 * 出哪里错。
                 *
                 * 所以候选列表直接给事件：选中的是那个事件的 stamp，天然对得上。
                 */
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr(R.string.art_moment),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showMoment = true }) {
                        Text(
                            stamp?.let { TimelineMath.timelineStampLabel(eras, it) }
                                ?: tr(R.string.art_moment_none),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (stamp != null) {
                        TextButton(onClick = { onStamp(null) }) {
                            Text(
                                tr(R.string.stamp_clear),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                /*
                 * 另存为。
                 *
                 * 文章没有版本历史（自动保存会把库写爆），所以「改坏了」的
                 * 唯一退路就是提前留个副本。放在这里而不是顶栏：顶栏已经
                 * 挤了三个图标，而且这不是每天都会做的动作。
                 */
                TextButton(onClick = onDuplicate) {
                    Text(tr(R.string.art_copy), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onChange(
                    article.copy(
                        book = book.trim(),
                        category = category.trim(),
                        tags = tags,
                        linkedWorldIds = worldIds,
                    )
                )
                onDismiss()
            }) {
                Text(tr(R.string.ans_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) }
        },
    )

    if (showMoment) {
        val ordered = remember(events, eras) { TimelineMath.sorted(eras, events) }
        AlertDialog(
            onDismissRequest = { showMoment = false },
            title = { Text(tr(R.string.art_moment_pick)) },
            text = {
                if (ordered.isEmpty()) {
                    Text(
                        tr(R.string.art_moment_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(ordered) { ev ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onStamp(ev.stamp)
                                        showMoment = false
                                    }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    ev.title.ifBlank { tr(R.string.art_moment_untitled) },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    TimelineMath.timelineStampLabel(eras, ev.stamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoment = false }) { Text(tr(R.string.label_close)) }
            },
        )
    }
}

/** 挑一个角色插进正文。插的是 `@名字`，落在光标处 */
@Composable
private fun MentionDialog(
    ocs: List<Oc>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val hits = remember(q, ocs) {
        val base = if (q.isBlank()) ocs
        else ocs.filter { it.name.contains(q, true) || it.subtitle.contains(q, true) }
        base.sortedBy { it.name }.take(60)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_mention_title)) },
        text = {
            Column {
                TextField(
                    value = q,
                    onValueChange = { q = it },
                    label = tr(R.string.art_mention_search),

                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (hits.isEmpty()) {
                    Text(
                        tr(R.string.art_mention_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(hits, key = { it.id }) { oc ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(oc.name) }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    oc.name.ifBlank { tr(R.string.art_untitled) },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (oc.subtitle.isNotBlank()) {
                                    Text(
                                        oc.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) }
        },
    )
}

/**
 * 本篇涉及的设定速查。
 *
 * ── 为什么不是「正文里悬停看卡片」 ──────────────────────────
 * 那个形态在移动端做不了：正文是 BasicTextField，它不支持点击文本内的某个词。
 * 要做得换成自绘文本或富文本，等于推翻「一条记录一篇正文」的存储基础 ——
 * 而那套基础（可 diff、可同步、可回滚）比一个悬浮卡值钱得多。
 *
 * 退一步的做法：把本篇关联的角色和世界列出来，点一下跳过去。
 * 「写作时忘了设定」这个痛点是真的，但解法不必是富文本。
 */
@Composable
private fun CastDialog(
    article: Article,
    ocs: List<Oc>,
    worlds: List<WorldEntry>,
    eras: List<Era>,
    onOpenOc: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cast = remember(article.linkedOcIds, ocs) {
        article.linkedOcIds.mapNotNull { id -> ocs.firstOrNull { it.id == id } }
    }
    val places = remember(article.linkedWorldIds, worlds) {
        article.linkedWorldIds.mapNotNull { id -> worlds.firstOrNull { it.id == id } }
    }
    /* 文章挂了时刻，年龄按那一刻算 —— 不然 618 年这一篇会显示他今天的岁数 */
    val atLabel = article.stamp?.let { TimelineMath.timelineStampLabel(eras, it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.art_cast_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                if (atLabel != null) {
                    Text(
                        tr(R.string.art_cast_at, atLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (cast.isEmpty() && places.isEmpty()) {
                    Text(
                        tr(R.string.art_cast_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    cast.forEach { oc ->
                        val age = article.stamp?.let {
                            TimelineMath.ageAt(eras, oc.birth, oc.death, it)
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenOc(oc.id)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                oc.name.ifBlank { tr(R.string.ed_untitled) },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val bits = listOfNotNull(
                                oc.subtitle.takeIf { it.isNotBlank() },
                                age?.let { tr(R.string.art_cast_age, it) },
                            )
                            if (bits.isNotEmpty()) {
                                Text(
                                    bits.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (places.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(R.string.art_cast_worlds),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        places.forEach { w ->
                            Text(
                                w.title.ifBlank { tr(R.string.ed_untitled) } +
                                    w.category.takeIf { it.isNotBlank() }
                                        ?.let { c -> "（$c）" }.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.label_close)) }
        },
    )
}
