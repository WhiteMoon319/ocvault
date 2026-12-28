package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.ui.folio.*
import com.whitemoon319.ocvault.ui.theme.LocalPaper
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.Redo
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import com.whitemoon319.ocvault.ui.design.OcDialog
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.horizontalScroll
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.ChapterTimeline
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.worldsAt
import com.whitemoon319.ocvault.data.model.writingOrder
import com.whitemoon319.ocvault.data.model.pathIn
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr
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
@Composable
fun ArticleEditScreen(
    vm: VaultViewModel,
    id: String,
    onBack: () -> Unit,
    onOpenOc: (String) -> Unit = {},
    onHub: (String) -> Unit = {},
    openPolish: Boolean = false,
    previewInitially: Boolean = false,
) {
    val saves = remember(id) { ArticleSaves() }
    var draft by remember(id) { mutableStateOf<Article?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val editorDialogs = writingDialogs(id)
    var showChapter by editorDialogs.chapterOpen
    val trashed by editorDialogs.trashed
    LaunchedEffect(trashed) { if (trashed) onBack() }
    var showInfo by remember { mutableStateOf(false) }
    var showMention by remember { mutableStateOf(false) }
    /*
     * AI 面板默认收起。任务状态活在 ViewModel 里，所以用户关掉面板去别处，
     * 请求照样跑完、结果还在；回来点开就能接着看。
     */
    var showAi by rememberSaveable(id) { mutableStateOf(openPolish) }
    var showExport by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showVersions by remember(id) { mutableStateOf(false) }
    var openingVersions by remember(id) { mutableStateOf(false) }
    var showScenes by rememberSaveable(id) { mutableStateOf(false) }
    var sceneRejected by remember(id) { mutableStateOf(false) }
    var sceneId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var cursor by rememberSaveable(id) { mutableIntStateOf(0) }
    var showCast by remember { mutableStateOf(false) }
    var findQ by remember { mutableStateOf("") }
    var replaceQ by remember { mutableStateOf("") }
    var findIndex by remember { androidx.compose.runtime.mutableIntStateOf(0) }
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
    val polishStates by vm.ai.polish.collectAsStateWithLifecycle()
    val polishState = polishStates[id]

    /*
     * 副本后缀在这里先算好。
     *
     * `tr()` 是 @Composable —— 只能在组合作用域里调用。如果直接写在
     * `onDuplicate = { ... }` 这种普通 lambda 里，编译期就会报
     * 「@Composable invocations can only happen from the context of a
     * @Composable function」，而这行报错离真正的原因挺远。
     */
    val copySuffix = tr(R.string.art_copy_suffix)

    /* 时间轴：文章挂在它的某个事件上，见 ChapterDialog 里的「讲的是哪一刻」 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()

    /* 目录每次正文变了重扫：一万字扫一遍是毫秒级，比维护一份「脏了没」便宜 */
    val history = remember(id) { BodyHistory() }
    val bringBody = remember(id) { BringIntoViewRequester() }
    var layout by remember(id) { mutableStateOf<TextLayoutResult?>(null) }
    var jump by remember(id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(jump, layout, showOutline) {
        val offset = jump ?: return@LaunchedEffect
        val result = layout ?: return@LaunchedEffect
        if (showOutline || result.layoutInput.text.text != field.text) return@LaunchedEffect
        bringBody.bringIntoView(result.getCursorRect(offset.coerceIn(0, field.text.length)))
        jump = null
    }

    fun editBody(next: TextFieldValue, typing: Boolean = false, replay: Boolean = false) {
        if (!replay) history.record(field, next, if (typing) android.os.SystemClock.uptimeMillis() else null)
        if (field.text != next.text) draft = draft?.copy(body = next.text)
        cursor = next.selection.start
        field = next
        jump = if (typing) null else next.selection.start
    }

    val outline = remember(showOutline, field.text) {
        if (showOutline) outlineOf(field.text) else emptyList()
    }

    /*
     * 所有命中位置。
     *
     * 不建索引、不缓存到别处：正文最坏也就一万多字，每改一个字符重扫一遍
     * 是毫秒级；缓存反而要处理「正文变了但缓存没更新」。
     */
    val matches = remember(field.text, findQ, showFind) {
        if (!showFind || findQ.isEmpty()) {
            emptyList<Int>()
        } else {
            buildList {
                var i = field.text.indexOf(findQ, ignoreCase = true)
                while (i >= 0) {
                    add(i)
                    i = field.text.indexOf(findQ, i + findQ.length, ignoreCase = true)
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
        editBody(field.copy(selection = TextRange(pos, pos + findQ.length), composition = null))
    }

    fun replaceCurrent() {
        if (matches.isEmpty()) return
        val pos = matches[findIndex.coerceIn(0, matches.lastIndex)]
        val next = field.text.substring(0, pos) + replaceQ + field.text.substring(pos + findQ.length)
        editBody(TextFieldValue(next, TextRange(pos + replaceQ.length)))
    }

    fun replaceAllMatches() {
        if (matches.isEmpty()) return
        val next = field.text.replace(findQ, replaceQ, ignoreCase = true)
        editBody(TextFieldValue(next))
        findIndex = 0
    }
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val allArticles by vm.articles.collectAsStateWithLifecycle()
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val names = ocs.ocOptions().toMap()
    val cats = remember(allArticles) {
        allArticles.map { it.category.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    /* 打出一个 @ 时记住它的位置，选中角色后要把这个 @ 一起替换掉 */
    var mentionAt by remember { mutableStateOf<Int?>(null) }

    val writer = remember(id) { vm.ArticleWriter() }
    val failed = saveFailure()
    val recoveryText = tr(R.string.work_draft_saved)
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var stale by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        val a = writer.load(id)
        saves.reset(a)
        val recovered = vm.unsavedArticle(id)?.takeIf { it.projectId == (a?.projectId ?: vm.currentProjectId.value) }
        stale = recovered != null
        draft = recovered ?: a
        draft?.let { field = TextFieldValue(it.body, TextRange(cursor.coerceIn(0, it.body.length))) }
        loaded = true
    }
    /*
     * 自动保存用 800ms，比角色页的 500ms 长。
     *
     * 正文打字密度远高于填字段：500ms 差不多是「写完半句」的节奏，每次都要
     * 序列化整篇再写库。800ms 是「停一下」的量级，主观上仍然是即时保存。
     */
    val mentions = remember(ocs, draft?.projectId) {
        ArticleMentions(ocs, draft?.projectId.orEmpty())
    }
    fun submit(d: Article, preview: Boolean = false) {
        val resolved = if (d == saves.target) d else mentions.resolve(d)
        if (resolved != d) draft = resolved
        if (preview) openingVersions = true
        saves.submit(resolved, preview, { next, complete -> writer.save(next, complete) },
            current = { draft }, finishPreview = { openingVersions = false },
            accept = { saved ->
                draft = saved
                if (preview && !showScenes && !showChapter && !editorDialogs.saving.value && !stale) showVersions = true
            },
            recover = { latest ->
                if (!stale) failed()
                stale = true
                vm.retainArticleDraft(latest)
            })
    }
    // A scene edit writes the whole article. Never queue an older draft behind that write,
    // even if the debounce wakes before the next recomposition cancels this effect.
    fun pendingAutoSave() = draft?.takeIf {
        loaded && it != saves.target && !showChapter && !showScenes && !stale && !editorDialogs.saving.value && !openingVersions
    }
    LaunchedEffect(draft, mentions, saves.target, showChapter, showScenes, editorDialogs.saving.value, openingVersions) {
        val d = pendingAutoSave() ?: return@LaunchedEffect
        delay(800)
        if (pendingAutoSave() == d) submit(d)
    }
    com.whitemoon319.ocvault.ui.SaveOnExit(id) {
        if (!stale && !editorDialogs.saving.value && !editorDialogs.trashed.value) draft?.takeIf { it != saves.target }?.let { submit(it) }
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

    if (stale) {
        var copying by remember { mutableStateOf(false) }
        LaunchedEffect(a) { vm.retainArticleDraft(a) }
        OcDialog(onDismissRequest = {}, title = { Text(tr(R.string.work_changed)) },
            text = { Text(tr(R.string.work_draft_choice)) },
            confirmButton = {
                TextButton(tr(R.string.art_copy), enabled = !copying, onClick = {
                    copying = true
                    vm.duplicateArticle(id, copySuffix, snapshot = a, onFailure = { copying = false; failed() }) {
                        vm.forgetArticleDraft(id)
                        android.widget.Toast.makeText(app, recoveryText, android.widget.Toast.LENGTH_LONG).show()
                        onBack()
                    }
                })
            },
            dismissButton = {
                TextButton(tr(R.string.slice_discard), enabled = !copying, onClick = {
                    vm.forgetArticleDraft(id)
                    onBack()
                })
            })
    }
    var reading by rememberSaveable(id) { mutableStateOf(previewInitially) }
    var tools by rememberSaveable(id) { mutableStateOf(false) }
    val simple = !tools
    val preview = simple && reading
    LaunchedEffect(a.id) { vm.rememberArticle(a) }
    val chapterNumber = ordinal(remember(allArticles, id, project) {
        (project?.writingOrder(allArticles).orEmpty().indexOfFirst { it.id == id } + 1).coerceAtLeast(1)
    })
    val bodyWords = remember(a.body) { a.wordCount }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 13.dp)) {
                Row(Modifier.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tool(Glyph.Back, tr(R.string.ed_back), onBack)
                    Text(project?.name.orEmpty(), Modifier.weight(1f), style = face.titleSmall, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Tool(Glyph.Profile, tr(R.string.folio_reference)) { showCast = true }
                    Tool(if (preview) Glyph.Ink else Glyph.Eyes, tr(if (preview) R.string.folio_edit else R.string.folio_preview)) {
                        reading = !preview; tools = false
                    }
                    Tool(Glyph.Settings, tr(R.string.folio_more)) { tools = !tools; reading = false }
                }
                Rule(true)
                if (tools) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Tool(Glyph.Map, tr(R.string.outline_title)) { showOutline = true }
                    Tool(Glyph.Search, tr(R.string.find_title)) { showFind = !showFind }
                    Link(tr(R.string.art_export)) { showExport = true }
                    Spacer(Modifier.size(14.dp))
                    Link(tr(R.string.art_info)) { showInfo = true }
                    Spacer(Modifier.size(14.dp))
                    Link(tr(R.string.art_delete), color = cinnabar) { confirmDelete = true }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 830.dp).navigationBarsPadding().fillMaxSize().imePadding()) {
                if (simple) {
                    Text(if (preview) tr(R.string.folio_preview) else tr(R.string.folio_draft, chapterNumber),
                        Modifier.padding(start = 23.dp, top = 22.dp, bottom = 6.dp), cinnabar, style = face.bodySmall)
                } else {
                    com.whitemoon319.ocvault.ui.time.StudioEntry(vm, com.whitemoon319.ocvault.ui.time.Desk.Scene, a.id)
                    val path = a.pathIn(project)
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { showChapter = true }) {
                            if (path.isNotBlank()) Text(path, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            ChapterLinks(a, timeline, links, names)
                        }
                        OcTextButtonEx(tr(R.string.scene_count, a.scenes.size), onClick = { showScenes = true },
                            enabled = timeline.projectId == a.projectId)
                        OcTextButtonEx(tr(R.string.chapter_links), onClick = { showChapter = true })
                    }
                    a.scenes.singleOrNull { it.id == sceneId && timeline.projectId == a.projectId }?.let { pinned ->
                        key(id, pinned.id, pinned.eventId) { SceneReference(vm, timeline, pinned, a.linkedOcIds, { sceneId = null }, onHub) }
                    }
                }
                /* ── 标题 ── */
                val titleStyle = face.titleMedium.copy(
                    fontSize = 28.sp, lineHeight = 42.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                BasicTextField(
                    value = a.title,
                    readOnly = preview,
                    onValueChange = { draft = draft?.copy(title = it) },
                    textStyle = titleStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 23.dp, vertical = Spacing.snug),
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
                if (!simple) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                /* ── 查找替换 ── */
                if (showFind && !simple) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.xs),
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
                                modifier = Modifier.padding(horizontal = Spacing.tight),
                            )
                            IconButton(
                                onClick = { gotoMatch(findIndex - 1) },
                                enabled = matches.isNotEmpty(),
                            ) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = tr(R.string.find_prev))
                            }
                            IconButton(
                                onClick = { gotoMatch(findIndex + 1) },
                                enabled = matches.isNotEmpty(),
                            ) {
                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = tr(R.string.find_next))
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
                            OcTextButtonEx(tr(R.string.find_replace), onClick = { replaceCurrent() }, enabled = matches.isNotEmpty())
                            OcTextButtonEx(tr(R.string.find_replace_all), onClick = { replaceAllMatches() }, enabled = matches.isNotEmpty())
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
                    fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
                    fontSize = bodySize,
                    letterSpacing = .018.em,
                    lineHeight = bodySize * 2.2f,
                    color = MaterialTheme.colorScheme.onSurface,
                    textIndent = TextIndent(
                        firstLine = if (settings.articleIndent && !field.text.startsWith("　　")) 2.em else 0.em,
                    ),
                )
                val ruling = muted.copy(alpha = .29f)
                val ruled = LocalPaper.current?.plain != true
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 23.dp, vertical = Spacing.md)
                        .verticalScroll(rememberScrollState())
                        .fillMaxSize()
                        .drawBehind {
                            if (ruled) {
                                val gap = bodyStyle.lineHeight.toPx()
                                var y = gap - 1.dp.toPx()
                                while (y < size.height) {
                                    drawLine(ruling, Offset(0f, y), Offset(size.width, y), .7.dp.toPx())
                                    y += gap
                                }
                            }
                        },
                ) {
                    BasicTextField(
                        value = field,
                        readOnly = preview,
                        onTextLayout = { layout = it },
                        onValueChange = { nv ->
                            val before = field.text
                            editBody(nv, typing = true)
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
                        modifier = Modifier.fillMaxWidth().testTag("manuscript").bringIntoViewRequester(bringBody),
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

                if (simple) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Rule()
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(tr(R.string.art_words_n, bodyWords), Modifier.widthIn(max = 160.dp), muted, style = face.bodySmall)
                        Link(tr(R.string.folio_reference)) { showCast = true }
                        Link(tr(if (preview) R.string.folio_edit else R.string.folio_preview_short)) { reading = !reading }
                        Link(tr(R.string.folio_back), Glyph.Go, click = onBack)
                    }
                    Rule()
                    Text(tr(if (bodyWords > SOFT_LIMIT) R.string.art_too_long else R.string.art_autosave),
                        Modifier.align(Alignment.CenterHorizontally).padding(vertical = 7.dp), muted, style = face.labelSmall)
                } else {
                    /* ── 状态条 ── */
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.listHorizontal, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        IconButton(enabled = history.canUndo, onClick = { editBody(history.undo(field), replay = true) }) {
                            Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = tr(R.string.art_undo))
                        }
                        IconButton(enabled = history.canRedo, onClick = { editBody(history.redo(field), replay = true) }) {
                            Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = tr(R.string.art_redo))
                        }
                        OcTextButtonEx(tr(R.string.art_mention), onClick = { mentionAt = null; showMention = true })
                        /*
                         * 校对入口放状态条而不是顶栏：顶栏已经挤了导出、信息、删除三个图标，
                         * 再塞一个就变成一排小点。状态条本来就在讲「这篇现在什么状态」，
                         * 校对也是状态的一部分。
                         */
                        val task = polishState
                        OcTextButtonEx(tr(when {
                            task?.busy == true -> R.string.art_ai_running
                            task?.done == true -> R.string.art_ai_result
                            else -> R.string.art_ai
                        }), onClick = { showAi = true })
                        /*
                         * 设定速查。
                         *
                         * 移动端做不了「正文里悬停看卡片」—— BasicTextField 不支持点击
                         * 文本内的某个词。所以退一步：把本篇涉及的角色和世界列出来，
                         * 点一下跳过去看。写作时忘设定是真实痛点，但解决它不必推翻
                         * 纯文本架构。
                         */
                        OcTextButtonEx(tr(R.string.art_cast), onClick = { showCast = true })
                        OcTextButtonEx(tr(R.string.body_archive), onClick = {
                            if (!openingVersions && !stale && !editorDialogs.saving.value) {
                                draft?.let { submit(it, preview = true) }
                            }
                        })
                        Text(
                            tr(R.string.art_words_n, bodyWords),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            tr(R.string.art_autosave),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        if (bodyWords > SOFT_LIMIT) {
                            Text(
                                tr(R.string.art_too_long),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(end = Spacing.sm),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVersions && !stale) {
        BodyVersionsDialog(vm, writer, a, { showVersions = false }) { saved ->
            editBody(TextFieldValue(saved.body, TextRange(field.selection.start.coerceIn(0, saved.body.length))))
            draft = saved
            saves.reset(saved)
        }
    }
    if (showScenes && !stale && timeline.projectId == a.projectId) {
        val untitled = tr(R.string.art_untitled)
        val base = saves.committed
        val cardChanged = editorDialogs.sceneEdit.value?.let { (old, form) ->
            a.scenes.singleOrNull { it.id == form.id } != old
        } == true
        val live = allArticles.singleOrNull { it.id == a.id && it.projectId == a.projectId }
        val newer = live?.takeIf { (it != base || cardChanged) && base == saves.target }
        val reviewed = if (base == null) null else newer?.reviewChapter(base, a)
        SceneCards(vm, a, timeline, ocs.filter { it.projectId == a.projectId }, editorDialogs.saving.value,
            newer = newer, rejected = sceneRejected, missing = sceneRejected && live == null, canReview = reviewed != null,
            review = { done ->
                if (newer != null && base != null && reviewed != null && !editorDialogs.saving.value) {
                    editorDialogs.saving.value = true
                    writer.review(base, newer) { ok ->
                        editorDialogs.saving.value = false
                        sceneRejected = !ok
                        if (ok) {
                            if (reviewed.body != field.text) {
                                editBody(TextFieldValue(reviewed.body, TextRange(field.selection.start.coerceIn(0, reviewed.body.length))))
                            }
                            saves.reset(newer)
                            draft = reviewed
                            done()
                        }
                    }
                }
            }, recover = {
                val copy = a.withSceneDraft(editorDialogs.sceneEdit.value, untitled)
                vm.retainArticleDraft(copy)
                draft = copy
                stale = true
                showScenes = false
            }, close = { showScenes = false; sceneRejected = false },
            inspect = { sceneId = it; showScenes = false }) { cards, done ->
            if (!editorDialogs.saving.value && newer == null) {
                editorDialogs.saving.value = true
                val next = if (a == base) a else mentions.resolve(a)
                writer.save(next.copy(scenes = cards)) { saved ->
                    editorDialogs.saving.value = false
                    sceneRejected = saved == null
                    if (saved != null) {
                        draft = saved
                        saves.reset(saved)
                        done()
                    }
                }
            }
        }
    }
    if (showChapter && !stale) {
        project?.takeIf { it.id == a.projectId }?.let { owner ->
            val dialogs = editorDialogs
            ChapterDialog(mentions.resolve(a), owner, allArticles, timeline, ocs, false, dialogs = dialogs,
                onDismiss = { showChapter = false }) { next ->
                if (!dialogs.saving.value) {
                    dialogs.saving.value = true
                    writer.save(mentions.resolve(next)) { saved ->
                        dialogs.saving.value = false
                        if (saved == null) {
                            val copy = mentions.resolve(next)
                            vm.retainArticleDraft(copy)
                            draft = copy
                            stale = true
                            dialogs.form.value = null
                            showChapter = false
                        } else {
                            if (saved.body != field.text) {
                                editBody(TextFieldValue(saved.body, TextRange(field.selection.start.coerceIn(0, saved.body.length))))
                            }
                            dialogs.form.value = null
                            saves.reset(saved)
                            draft = saved
                            showChapter = false
                        }
                    }
                }
            }
        }
    }
    if (showInfo) {
        ArticleInfoDialog(
            article = remember(a, mentions) { mentions.resolve(a) },
            cats = cats,
            indent = settings.articleIndent,
            fontScale = settings.articleFontScale,
            onLayout = { ind, fs -> vm.setArticleLayout(ind, fs) },
            onDismiss = { showInfo = false },
            onChange = { draft = it },
            onDuplicate = {
                showInfo = false
                vm.duplicateArticle(id, copySuffix, snapshot = draft?.let { mentions.resolve(it) }, onFailure = failed)
            },
            worlds = worlds,
        )
    }
    if (showMention) {
        MentionDialog(
            ocs = ocs,
            onDismiss = { mentionAt = null; showMention = false },
            onPick = { oc ->
                showMention = false
                val txt = field.text
                val sel = field.selection
                val base = mentionAt
                    ?: (if (sel.collapsed) sel.start else sel.min)
                val pos = base.coerceIn(0, txt.length)
                /* 打 @ 进来的那条路：把那个 @ 一并吃掉，否则会出现 @@李世民 */
                val start = if (pos > 0 && txt[pos - 1] == '@') pos - 1 else pos
                val ins = "@${oc.name}"
                val end = if (mentionAt == null) sel.max else pos
                val next = txt.substring(0, start) + ins + txt.substring(end)
                editBody(TextFieldValue(next, TextRange(start + ins.length)))
                draft = draft?.let { it.copy(linkedOcIds = (it.linkedOcIds + oc.id).distinct()) }
                mentionAt = null
            },
        )
    }
    if (confirmDelete) OpaqueTheme {
        OcDialog(
            onDismissRequest = { if (!editorDialogs.saving.value) confirmDelete = false },
            title = { Text(tr(R.string.art_delete)) },
            text = {
                val label = listOf(a.book, a.title.ifBlank { tr(R.string.ed_untitled) }, "#${a.id.take(8)}")
                    .filter(String::isNotBlank).joinToString(" · ")
                Text(tr(R.string.art_delete_confirm, label), Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                OcTextButtonEx(tr(R.string.art_delete), enabled = !editorDialogs.saving.value, onClick = {
                    editorDialogs.saving.value = true
                    writer.trash(mentions.resolve(a)) { ok ->
                        editorDialogs.trashed.value = ok
                        editorDialogs.saving.value = false
                        confirmDelete = false
                        if (!ok) stale = true
                    }
                }, contentColor = MaterialTheme.colorScheme.error)
            },
            dismissButton = {
                TextButton(tr(R.string.cancel), enabled = !editorDialogs.saving.value, onClick = { confirmDelete = false })
            },
        )
    }
    if (showAi) {
        ArticleAiDialog(
            state = polishState,
            current = field.text,
            onStart = { mode -> vm.ai.startPolish(id, field.text, mode) },
            otherRunning = polishState == null && polishStates.values.any { it.busy },
            onStop = { polishState?.let(vm.ai::stopPolish) },
            onApply = apply@{ expected, text ->
                if (field.text != expected || vm.ai.polish.value[id] !== polishState) return@apply
                /*
                 * 只在用户点「采用」时才落地。
                 *
                 * 光标放回末尾而不是保留原位置：改写之后原光标位置的含义已经变了，
                 * 硬留着会把光标落在句子中间。
                 */
                editBody(TextFieldValue(text, TextRange(text.length)))
                polishState?.let(vm.ai::clearPolish)
                showAi = false
            },
            onDismiss = {
                showAi = false
                polishState?.takeIf { it.done }?.let(vm.ai::clearPolish)
            },
        )
    }

    val sendFile = articleExporter(vm.articleExport, safeName(a.title, "article"), listOf(a), ocs)
    if (showExport) ExportDialog(
        busy = vm.articleExport.busy,
        onPick = { kind -> if (sendFile(kind)) showExport = false },
        onDismiss = { showExport = false },
    )

    if (showCast) {
        val moment = links.moment(a)
        val cast = remember(ocs, timeline, moment) { TimelineMath.castAt(ocs, timeline, moment) }
        val places = remember(worlds, timeline, moment, a.eventId, a.linkedWorldIds) {
            if (a.eventId != null && moment == null) emptyList()
            else timeline.worldsAt(worlds.filter { it.id in a.linkedWorldIds }, moment?.let { SliceAnchor(it) })
        }
        val resolved = mentions.resolve(a).copy(stamp = moment)
        CastDialog(
            article = resolved,
            ocs = cast,
            worlds = places,
            eras = timeline.eras,
            onOpenOc = onOpenOc,
            backlinks = {
                com.whitemoon319.ocvault.ui.relation.ChapterBonds(vm, resolved, timeline, cast) {
                    showCast = false
                    onHub(it)
                }
                com.whitemoon319.ocvault.ui.world.WorldBacklinks(vm, a.id, moment, a.linkedWorldIds) {
                    showCast = false
                    onHub(it)
                }
            },
            onDismiss = { showCast = false },
        )
    }

    if (showOutline) {
        OcDialog(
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
                                        editBody(field.copy(selection = TextRange(item.offset), composition = null))
                                        showOutline = false
                                    }
                                    .padding(vertical = Spacing.sm),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(tr(R.string.label_close), onClick = { showOutline = false })
            },
        )
    }
}
