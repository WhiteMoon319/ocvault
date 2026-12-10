package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import com.whitemoon319.ocvault.ui.design.Checkbox
import com.whitemoon319.ocvault.ui.design.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.GalleryStore
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintIssue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText

/*
 * 角色识色：跟 Project.COLORS 同一套。
 *
 * 原来的第一个是 0xFF7C6FF0（紫）—— 新建角色默认就是紫的，
 * 和企划的紫还不完全一样，同一屏能看见两种紫。
 */
private val PRESET_COLORS = listOf(
    0xFF3F6B58L, 0xFF8A5A3CL, 0xFF4A6C8CL, 0xFF9C5B5BL,
    0xFF6E7A4EL, 0xFF7A6A5AL, 0xFF4E7A78L, 0xFF8A8F98L,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcEditScreen(
    vm: VaultViewModel,
    ocId: String,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit = {},
    onOpenRelation: (String) -> Unit = {},
) {
    /* 生日要用当前企划的纪元表来显示（「公元618年」而不是「618」） */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    var draft by remember(ocId) { mutableStateOf<Oc?>(null) }
    var loaded by remember(ocId) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // AI 结构化回填（M2）：贴一段人物小传，让服务端拆成字段
    var showStructure by remember { mutableStateOf(false) }
    // AI 挑刺（M2）：拿这个角色和全档比对，找自相矛盾
    var showLint by remember { mutableStateOf(false) }
    // 版本历史（M3）：每保存一次记一版，可回滚
    var showHistory by remember { mutableStateOf(false) }
    var currentPayload by remember { mutableStateOf("") }

    /*
     * 时间点模式。
     *
     * `atStamp == null` = 基线，也就是这一版之前的行为：改的就是库里的那份。
     * 选到某个时刻之后，页面显示的是「那一刻的他」，改动只写进那一刻的覆盖层，
     * 基线一个字都不动 —— 这是同一个人在不同时间的样子，不该互相覆盖。
     */
    var base by remember(ocId) { mutableStateOf<Oc?>(null) }
    var atStamp by remember(ocId) { mutableStateOf<Stamp?>(null) }
    var showMomentPicker by remember { mutableStateOf(false) }
    /* 删掉当前这个时刻（只摘掉这个角色那一份覆盖）要确认一次 */
    var confirmClearMoment by remember { mutableStateOf(false) }
    /*
     * 挑刺要用到的两样东西：
     *   · worlds —— 「此刻国号为唐」这类硬规则来自世界条目
     *   · moments —— 这个人在时间轴上有几处改动；没有就没什么时间线可校
     */
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    /*
     * 哪些文章写到了他。
     *
     * 反查才是这块的价值：在文章里 @ 一下是「顺手」，在角色页看到
     * 「他被写进这 3 篇」才是「档案」。数据侧靠 linkedOcIds 的 id 匹配，
     * 所以改角色名字不会让这条线断掉。
     */
    val allArticles by vm.articles.collectAsStateWithLifecycle()
    val relatedArticles = remember(allArticles, ocId) {
        allArticles.filter { ocId in it.linkedOcIds }
    }
    /*
     * 他在这张关系图上的所有连线。
     *
     * ── 为什么这里必须有 ────────────────────────────────────────
     *
     * 「他被写进哪几篇文章」「与他的问答」都在这一页了，唯独关系没有 ——
     * 而关系是这个 App 的核心数据之一。于是想确认「他和谁有关系」时，只能
     * 退出去、进关系图、从几十个节点里找那一个。文章都做了反查，关系不该漏。
     *
     * 判据是 fromId 或 toId 任一等于他：关系是有方向的（师父 → 徒弟），
     * 但对「这个人身上挂了什么」来说，两个方向都算。
     */
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()
    val myRelations = remember(allRelations, ocId) {
        allRelations.filter { it.fromId == ocId || it.toId == ocId }
    }
    val moments = remember(timeline, ocId) {
        TimelineMath.momentsOf(timeline.eras, timeline.events, ocId)
    }
    var lintMenu by remember { mutableStateOf(false) }
    val versionList by vm.versionList.collectAsStateWithLifecycle()
    val allOcs by vm.ocs.collectAsStateWithLifecycle()

    /*
     * 两个 AI 任务的状态。
     *
     * 任务本身在 viewModelScope 里跑，这里只订阅「跑到哪了」。所以用户随时
     * 可以关掉窗口、返回列表、去别的 Tab —— 请求不会跟着一起死，跑完
     * 会由 VaultApp 弹一句 Toast，并且这里的 done 一变就把结果窗口重新拉起来。
     */
    val structureState by vm.structure.collectAsStateWithLifecycle()
    val lintState by vm.lint.collectAsStateWithLifecycle()

    /*
     * 与这个角色有关的每日一问。
     *
     * 每日一问原来答完就只躺在「回看」里 —— 按时间铺开，与角色无关。
     * 可写这个人的时候，真正有用的是「关于他我问过什么、当时怎么答的」。
     *
     * 这里只**读**，不往档案 payload 里写：回答是 AnswerLog 的独立记录，
     * 已经有自己的同步、墓碑与版本语义；再复制一份进档案，就成了两份真相 ——
     * 改一处另一处不动，同步时还会被当成「这个人被改了」而互相顶掉。
     * 派生视图的好处是它永远等于库里的事实。
     */
    val allAnswers by vm.answers.collectAsStateWithLifecycle()
    val qaLogs = remember(allAnswers, ocId) {
        allAnswers.filter { it.ocId == ocId }.sortedByDescending { it.createdAt }
    }
    val myStructure = structureState?.takeIf { it.ocId == ocId }
    val myLint = lintState?.takeIf { it.ocId == ocId }

    /*
     * 跑完就自动把结果窗口拉起来。
     *
     * 用户刚才主动点了「拆字段」或「挑刺」，结果出来了当然要看；如果他已经
     * 翻到别的页面，这段 LaunchedEffect 不会执行，结果留在 flow 里，等他
     * 回到这个角色时再弹 —— 这比「弹一个跟当前页面无关的对话框」正确。
     */
    LaunchedEffect(myStructure?.done, myStructure?.fields?.size) {
        val s = myStructure
        if (s != null && s.done && s.fields.isNotEmpty()) showStructure = true
    }
    LaunchedEffect(myLint?.done) {
        val s = myLint
        if (s != null && s.done) showLint = true
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    /*
     * 打开历史面板时才拉数据。
     *
     * 不在进入编辑页时预取：绝大多数编辑会话根本不看历史，预取等于给每次
     * 进页面都加一次「读全表 + 走链」。历史是按需的。
     */
    LaunchedEffect(showHistory) {
        if (showHistory) {
            vm.loadVersions(ocId)
            currentPayload = vm.currentPayload(ocId).orEmpty()
        }
    }

    /*
     * 输入框统一走 filled 而不是 outlined。
     *
     * Material3 的 OutlinedTextField 每次绘制都要用 Path 描一圈圆角边框
     * （TextFieldDefaults → drawOutline），而这个页面光字段就有 17 组、
     * 每组两个输入框。滚动时每个新进入视口的框都要重新测量 + 描边，
     * 在 debug 构建上就是肉眼可见的掉帧。
     *
     * filled 变体只需要画一个圆角矩形底（drawRoundRect），不构建 Path，
     * 也没有 label 的描边避让计算。这里用很淡的 surfaceVariant 当底、
     * 去掉底部指示线，看上去是一块浅色输入块，比描边更贴合内容型页面。
     */
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
    )
    /*
     * 系统相册选择器（SAF / Photo Picker）。不需要任何存储权限 ——
     * 系统把选中的那一张以 URI 授权给本应用，我们只读一次就落盘。
     */
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            /*
             * 存成内嵌 base64，跟着 payload 一起同步 —— 原来是「写本地文件 +
             * payload 只存文件名」，换设备头像就没了，而且不报错，只是静静地
             * 退回「首字」。压缩在 IO 线程做（原图可能 4000×3000）。
             */
            scope.launch {
                val inline = AvatarStore.encodeInline(ctx, uri)
                if (inline != null) draft = draft?.copy(avatar = inline)
            }
        }
    }

    /*
     * ── 图集 ────────────────────────────────────────────────────────
     *
     * 选一张 → 压缩 → 追加。压缩在 IO 线程（`GalleryStore.encode` 里 withContext），
     * 这里只等结果。
     *
     * 失败要说话：用户点了「加一张」却什么都不发生，会以为功能坏了。用 2.5 秒的
     * 行内提示而不是弹窗 —— 这只是「这张图不行」，不需要用户点一下确认。
     */
    var galleryFailed by remember { mutableStateOf(false) }
    LaunchedEffect(galleryFailed) {
        if (galleryFailed) {
            delay(2500)
            galleryFailed = false
        }
    }
    val pickGallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val b64 = GalleryStore.encode(ctx, uri)
                val cur = draft
                if (b64 == null) {
                    galleryFailed = true
                } else if (cur != null && cur.gallery.size < GalleryStore.MAX_COUNT) {
                    draft = cur.copy(gallery = cur.gallery + b64)
                }
            }
        }
    }

    LaunchedEffect(ocId) {
        val b = vm.loadOc(ocId)
        base = b
        draft = b
        loaded = true
    }
    /*
     * 换时间点 = 换一张「那一刻的他」。
     *
     * 依赖里没有 timeline：该读的覆盖早就存进去了，不需要因为时间轴变了就
     * 重算正在编辑的草稿 —— 那会把用户刚敲的字冲掉。
     */
    LaunchedEffect(atStamp) {
        val b = base ?: return@LaunchedEffect
        val st = atStamp ?: return@LaunchedEffect
        draft = TimelineMath.applyOverrides(
            b,
            TimelineMath.overridesAt(timeline.eras, timeline.events, st, ocId),
        )
    }

    /*
     * 自动保存。
     *
     * 不是「点了保存才写」—— 这是个随手记的东西，用户会在等电梯的时候
     * 补两句话然后直接按返回。500ms 防抖，写完立刻落库，返回不需要确认。
     *
     * 依赖 draft 整体：任何一个字段变化都会重置计时器，所以连续打字时
     * 不会每一帧都写一次数据库。
     */
    /*
     * 保存草稿。
     *
     * 基线模式：和以前一样，直接写这条记录。
     * 时间点模式：算出「这一刻的草稿」相对「这一刻之前」的差异，写成覆盖层，
     * 只写进这一刻的事件。
     *
     * 差异必须扣掉**之前时刻已有的覆盖**（`others` 排除了本刻事件）——
     * 否则用户改一个字，写进去的是整份快照，下一个时刻继承下去就再也退不回来了。
     */
    fun persistDraft(d: Oc) {
        val b = base
        val st = atStamp
        if (b == null || st == null) {
            vm.saveOc(d)
            return
        }
        val tl = vm.timeline.value
        val k = TimelineMath.orderKey(tl.eras, st) ?: run {
            vm.saveOc(d)
            return
        }
        val others = tl.events.filterNot { TimelineMath.orderKey(tl.eras, it.stamp) == k }
        val prev = TimelineMath.overridesAt(tl.eras, others, st, ocId)
        vm.setOverlayAt(ocId, st, TimelineMath.overlayDiff(b, prev, d))
    }
    val latestPersist by rememberUpdatedState<(Oc) -> Unit> { d -> persistDraft(d) }

    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(500)
        persistDraft(d)
    }

    /*
     * 离开时再存一次。
     *
     * 上面那个防抖意味着「打完字 500ms 内按返回」会漏掉最后一次改动。
     * onDispose 是最后一道保险。
     *
     * ⚠ 必须走 rememberUpdatedState。DisposableEffect 的 effect 块只在
     * key 变化时执行，onDispose 捕获的是**创建那一刻**的 draft —— 而那时
     * draft 还是 null（数据是 LaunchedEffect 里异步读的）。原来直接写
     * `draft?.let { vm.saveOc(it) }`，表达式永远拿到 null，这个保险一直是坏的。
     */
    /*
     * 删除标记。
     *
     * onDispose 里的「离开前再存一次」在删除场景下是灾难：确认删除后立刻
     * onBack()，两条写入路径抢同一个 id，保存后到就复活。
     *
     * Repo 层已经堵住了（write 拒绝写墓碑），这里是第二道 —— 让那条保存
     * 压根不发出去。两道都留着：Repo 那道防「任何迟到的保存」，
     * 这道让删除路径本身干净。
     */
    val deletedNow = remember { mutableStateOf(false) }

    val latestDraft by rememberUpdatedState(draft)

    /*
     * ── 字段拖拽排序 ────────────────────────────────────────────────
     *
     * 手势挂在每行右侧那个「⋮」上：长按 → 上下拖 → 每越过约 40dp 就和相邻
     * 字段交换一次位置。菜单里的「上移 / 下移」保留 —— 长按拖拽对精细操作
     * 不友好（比如只挪一格），而菜单对无障碍更可靠。
     *
     * ── 为什么用「交换」而不是「实时跟手」 ──────────────────────────
     *
     * 字段行高度不固定（值是 maxLines = 8 的多行框），要让拖动中的行真正
     * 跟着手指走，得先测出每一行的实际高度、维护位移映射 —— 那是一个
     * LazyColumn 级别的 reorder 框架。这里的需求只是「把这个词条挪上面去」，
     * 交换式足够，而且不需要知道任何一行的尺寸：只数手指走了几格。
     *
     * 阈值 40dp 略高于最矮的一行：太灵敏会在想点菜单时误挪，太钝要拖半天。
     */
    var draggingFieldId by remember { mutableStateOf<String?>(null) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val dragStepPx = with(LocalDensity.current) { 40.dp.toPx() }

    /*
     * ── 撤销栈 ────────────────────────────────────────────────────
     *
     * 这个页面是 500ms 防抖自动保存，没有「保存」按钮 —— 于是「刚才手滑删了
     * 一整段」没有任何退路，只能去版本历史里整条回滚（那会把这次会话的其他
     * 改动一起带走）。这个栈只解决「上一步」。
     *
     * ── 为什么 800ms 内覆盖栈顶而不是新增 ──────────────────────────
     *
     * 输入一个字就是一次 draft 变更。全记下来的话，撤销一次只退一个字符，
     * 20 步容量连一句话都退不完，而用户心里的「一步」是「我刚写的那一段」。
     * 窗口按「距上次入栈」算，不看按键次数 —— 打字时的停顿天然就是断句。
     */
    val undoStack = remember { mutableStateListOf<Oc>() }
    var undoRestoring by remember { mutableStateOf(false) }
    var lastUndoPushAt by remember { mutableLongStateOf(0L) }

    LaunchedEffect(draft) {
        val d = draft ?: return@LaunchedEffect
        if (undoRestoring) {
            // 这次变化是撤销本身造成的，别再记一步 —— 否则栈永远退不完
            undoRestoring = false
            return@LaunchedEffect
        }
        val top = undoStack.lastOrNull()
        if (top != null && top.id != d.id) undoStack.clear()   // 换了角色，栈作废
        if (top == d) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (undoStack.isNotEmpty() && now - lastUndoPushAt < 800L) {
            undoStack[undoStack.lastIndex] = d
        } else {
            undoStack.add(d)
            if (undoStack.size > 20) undoStack.removeAt(0)
        }
        lastUndoPushAt = now
    }

    /*
     * 撤销上一段改动。
     *
     * 栈里至少要两个状态才有得退：栈顶是「现在」，它下面那个才是「上一步」。
     * 退完之后把栈顶弹掉，并用 undoRestoring 让那个 LaunchedEffect 跳过这次
     * 记录 —— 否则刚才退回去的状态会被当成一次新的编辑又压进栈里。
     */
    val undoLast = {
        if (undoStack.size >= 2) {
            undoStack.removeAt(undoStack.lastIndex)
            undoRestoring = true
            draft = undoStack.last()
        }
    }
    DisposableEffect(ocId) {
        onDispose {
            if (!deletedNow.value) latestDraft?.let { latestPersist(it) }
        }
    }

    val oc = draft
    if (oc == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) tr(R.string.ed_gone) else tr(R.string.ed_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                title = {
                    Text(
                        oc.name.ifBlank { tr(R.string.ed_untitled) },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    /*
                     * 撤销。
                     *
                     * 可撤销与否直接看栈深度（≥ 2 才有一对「现在 / 上一步」），
                     * 不另存一个布尔 —— 两份状态迟早会走岔，那时候按钮亮着却
                     * 点不动，比按钮灰着更让人困惑。
                     */
                    IconButton(onClick = undoLast, enabled = undoStack.size >= 2) {
                        Icon(
                            Icons.Outlined.Undo,
                            contentDescription = tr(R.string.ed_undo),
                            tint = if (undoStack.size >= 2) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        )
                    }
                    /*
                     * 历史（备份）。和关系、世界条目同一个位置、同一个图标。
                     *
                     * 只置一个标志：真正的 loadVersions 在下面那个
                     * `LaunchedEffect(showHistory)` 里做（它本来就有）。
                     * 这里再 launch 一次就是重复读库。
                     */
                    IconButton(onClick = { showHistory = true }) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = tr(R.string.label_history),
                        )
                    }
                    /*
                     * 生平：把他的一生（从生卒到参与的每个事件）拼成一篇文章。
                     *
                     * 放在历史旁边 —— 两者都是「回顾这个人」，一个看改动记录，
                     * 一个看人生轨迹。
                     */
                    IconButton(onClick = { vm.generateBiography(ocId) { onOpenArticle(it) } }) {
                        Icon(
                            Icons.Outlined.MenuBook,
                            contentDescription = tr(R.string.biog_generate),
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = tr(R.string.ed_delete),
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
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            /*
             * 时间点选择器。
             *
             * 放在头像上面：先确定「看哪个时刻」，再谈那一刻长什么样。
             * 基线永远排第一 —— 它是默认形态，也是所有覆盖的参照物。
             */
            item {
                val moments = TimelineMath.momentsOf(timeline.eras, timeline.events, ocId)
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = atStamp == null,
                            onClick = { atStamp = null },
                            label = { Text(tr(R.string.tl_at_base)) },
                        )
                        moments.forEach { ev ->
                            FilterChip(
                                selected = atStamp == ev.stamp,
                                onClick = {
                                    atStamp = if (atStamp == ev.stamp) null else ev.stamp
                                },
                                label = {
                                    val shown = if (ev.title.isBlank()) {
                                        stampText(timeline.eras, ev.stamp)
                                    } else {
                                        ev.title
                                    }
                                    Text(shown)
                                },
                            )
                        }
                        AssistChip(
                            onClick = { showMomentPicker = true },
                            label = { Text(tr(R.string.tl_add_moment)) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                    if (atStamp != null) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tr(R.string.tl_at_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            /*
                             * 删除入口必须显眼。
                             *
                             * 「新增时间点」是个带加号的按钮，一眼看得见；而建错了
                             * 想删的时候原来无处可点 —— 只能让它一直挂在时间轴上。
                             * 加和删要一样容易找。
                             */
                            TextButton(onClick = { confirmClearMoment = true }) {
                                Text(
                                    tr(R.string.tl_clear_moment),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OcAvatar(
                        oc = oc,
                        size = 88.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { pickAvatar.launch("image/*") },
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr(R.string.ed_avatar),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr(R.string.ed_avatar_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (oc.avatar.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    AvatarStore.delete(ctx, oc.avatar)
                                    draft = oc.copy(avatar = "")
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                            ) {
                                Text(tr(R.string.ed_avatar_remove), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item {
                TextField(
                    value = oc.name,
                    onValueChange = { draft = oc.copy(name = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.ed_name)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = fieldColors,
                )
            }

            item {
                TextField(
                    value = oc.subtitle,
                    onValueChange = { draft = oc.copy(subtitle = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.ed_subtitle)) },
                    placeholder = { Text(tr(R.string.ed_subtitle_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = fieldColors,
                )
            }
            item {
                /*
                 * 生日。填了它，时间轴上任何一年的年龄都是算出来的 ——
                 * 不用在每条事件里手写「此时 24 岁」，也不会写错。
                 *
                 * 时间点模式下置灰：生日是「他何时生」，不是「某一刻他长什么样」，
                 * 所以它不在覆盖层里。能点却存不下去，比点不动更糟。
                 */
                StampField(
                    label = tr(R.string.ed_birth),
                    stamp = oc.birth,
                    eras = timeline.eras,
                    enabled = atStamp == null,
                    onPick = { draft = oc.copy(birth = it) },
                )
                /*
                 * 卒年。和生日一样不进覆盖层 —— 「他何时死」是事实，不是
                 * 「某一刻他长什么样」。填了之后，看后世的时间点时他的年龄
                 * 会停在这一年，而不是继续往上长。
                 */
                StampField(
                    label = tr(R.string.ed_death),
                    stamp = oc.death,
                    eras = timeline.eras,
                    enabled = atStamp == null,
                    onPick = { draft = oc.copy(death = it) },
                )
            }

            /*
             * 标签。
             *
             * 放在「名字 / 定位」之后、「角色定位」之前 —— 它是索引，不是正文。
             * 正文（那些 fields）往下排；标签往上靠，因为读者扫列表时先看标签。
             */
            item {
                TagEditor(
                    tags = oc.tags,
                    onChange = { draft = oc.copy(tags = it) },
                )
            }

            /*
             * 图集。
             *
             * 图直接进 payload（base64），所以张数与体积都有硬上限；满了就
             * 把「加一张」整个藏掉，而不是留着让人点了没反应。
             */
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr(R.string.ed_gallery),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (oc.gallery.size >= GalleryStore.MAX_COUNT) {
                                tr(R.string.ed_gallery_full)
                            } else {
                                "${oc.gallery.size}/${GalleryStore.MAX_COUNT}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        oc.gallery.forEach { b64 ->
                            GalleryThumb(
                                b64 = b64,
                                onRemove = { draft = oc.copy(gallery = oc.gallery - b64) },
                            )
                        }
                        if (oc.gallery.size < GalleryStore.MAX_COUNT) {
                            AssistChip(
                                onClick = { pickGallery.launch("image/*") },
                                label = { Text(tr(R.string.ed_gallery_add)) },
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            )
                        }
                    }
                    if (galleryFailed) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr(R.string.ed_gallery_failed),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            /*
             * AI 结构化回填。
             *
             * 这里不做「自动填」——填 17 个字段是作者的事，AI 只负责把一段
             * 随手写的文字拆开。拆完必须由他逐条勾选，因为模型会抽错、
             * 会重复原话、也会把形容词当字段值。
             */
            item {
                /*
                     * 两个 AI 入口并排放。文字都很短 —— 1200px（412dp）宽下
                     * 「贴一段小传，AI 拆成字段」这种长度会直接换行撑破一行。
                     *
                     * 标签本身兼当状态显示：正在跑就写「拆解中…」，跑完了
                     * 写「拆好了 N」。这样用户关掉窗口去做别的事之后，回来
                     * 一眼就知道那次调用到底怎么了，不用再点一次。
                     */
                    val structureLabel = myStructure.let { st ->
                        when {
                            st == null -> tr(R.string.ed_structure)
                            st.busy -> tr(R.string.ed_structure_busy)
                            st.done && st.fields.isNotEmpty() -> tr(R.string.ed_structure_done, st.fields.size)
                            st.done && st.error != null -> tr(R.string.ed_structure_fail)
                            else -> tr(R.string.ed_structure)
                        }
                    }
                    val lintLabel = myLint.let { st ->
                        when {
                            st == null -> tr(R.string.ed_lint)
                            st.busy -> tr(R.string.ed_lint_busy)
                            st.done && st.error != null -> tr(R.string.ed_lint_fail)
                            st.done -> tr(R.string.ed_lint_done, st.issues?.size ?: 0)
                            else -> tr(R.string.ed_lint)
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = { showStructure = true },
                            label = { Text(structureLabel) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                        /*
                         * 挑刺分两种：
                         *   · 这一刻 —— 这个人在某一时刻的字段是否自洽
                         *   · 整条时间线 —— 一生里的变化说不说得通
                         *
                         * 一个按钮点开两个选项，而不是并排两个：并排会让「校对」
                         * 这一件事在界面上占两个位置，而其余入口都只有一个。
                         */
                        Box {
                            AssistChip(
                                onClick = { lintMenu = true },
                                label = { Text(lintLabel) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.FactCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            DropdownMenu(
                                expanded = lintMenu,
                                onDismissRequest = { lintMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(tr(R.string.ai_lint_moment)) },
                                    onClick = {
                                        lintMenu = false
                                        val st = myLint
                                        if (st != null && st.done) {
                                            showLint = true
                                        } else if (st?.busy != true) {
                                            vm.startLint(
                                                oc, allOcs,
                                                at = atStamp,
                                                worlds = worlds,
                                            )
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr(R.string.ai_lint_timeline)) },
                                    /* 时间轴上没有改动就没得校；正在跑也别再点 */
                                    enabled = moments.isNotEmpty() && myLint?.busy != true,
                                    onClick = {
                                        lintMenu = false
                                        vm.startLint(
                                            oc, allOcs,
                                            at = atStamp,
                                            mode = "timeline",
                                            worlds = worlds,
                                        )
                                    },
                                )
                            }
                        }
                }
            }

            item {
                Text(tr(R.string.ed_identity), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Oc.ROLES.forEach { role ->
                        FilterChip(
                            selected = oc.role == role,
                            onClick = { draft = oc.copy(role = role) },
                            label = { Text(role) },
                        )
                    }
                }
            }

            item {
                Text(tr(R.string.ed_color), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PRESET_COLORS.forEach { argb ->
                        val picked = oc.colorArgb.normalizedAccent() == argb
                        Box(
                            Modifier
                                .size(if (picked) 34.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .clickable { draft = oc.copy(colorArgb = argb) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (picked) {
                                Box(
                                    Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.ed_fields), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${oc.filledCount}/${oc.fields.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            /*
                 * contentType 告诉 LazyColumn「这些 item 是同一种东西」。
                 *
                 * 不加的话类型一律是 null，回收池按位置复用；加了之后
                 * 字段行之间的复用不会误用头部/说明这种不同高度的 item。
                 */
                items(oc.fields, key = { it.id }, contentType = { "field" }) { field ->
                    /*
                     * 位置在每次重组时重新算，不缓存。
                     *
                     * 上移/下移会让 id 到下标的映射整体变化，而 LazyColumn 的
                     * item lambda 会读到最新的 oc（它是刚从 draft 派生的）。
                     * 把 idx 传成上次算好的值就会「按了没反应」或「跳两格」。
                     */
                    val idx = oc.fields.indexOfFirst { it.id == field.id }
                    FieldRow(
                        field = field,
                        colors = fieldColors,
                        dragging = draggingFieldId == field.id,
                        onDragStart = {
                            draggingFieldId = field.id
                            dragAccum = 0f
                        },
                        onDrag = { dy ->
                            dragAccum += dy
                            /*
                             * 读 latestDraft 而不是 oc。
                             *
                             * pointerInput 的 lambda 捕获的是**组合那一刻**的
                             * oc；拖动中每交换一次都会触发重组，但闭包里那份
                             * 引用不会跟着变。直接用它，第二次交换就会在旧
                             * 下标上再算一遍 —— 表现为「拖动只动一格就卡住」。
                             */
                            val cur = latestDraft
                            val curIdx = cur?.fields?.indexOfFirst { it.id == field.id } ?: -1
                            if (cur != null && curIdx >= 0) {
                                when {
                                    dragAccum > dragStepPx && curIdx < cur.fields.lastIndex -> {
                                        draft = cur.copy(
                                            fields = cur.fields.moved(curIdx, curIdx + 1)
                                        )
                                        dragAccum = 0f
                                    }
                                    dragAccum < -dragStepPx && curIdx > 0 -> {
                                        draft = cur.copy(
                                            fields = cur.fields.moved(curIdx, curIdx - 1)
                                        )
                                        dragAccum = 0f
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            draggingFieldId = null
                            dragAccum = 0f
                        },
                        onChange = { updated ->
                            draft = oc.copy(
                                fields = oc.fields.map { if (it.id == field.id) updated else it }
                            )
                        },
                        canMoveUp = idx > 0,
                        canMoveDown = idx >= 0 && idx < oc.fields.lastIndex,
                        onMoveUp = {
                            draft = oc.copy(fields = oc.fields.moved(idx, idx - 1))
                        },
                        onMoveDown = {
                            draft = oc.copy(fields = oc.fields.moved(idx, idx + 1))
                        },
                        onRemove = {
                            draft = oc.copy(fields = oc.fields.filterNot { it.id == field.id })
                        },
                    )
                }

            item {
                /*
                 * 可发现性。
                 *
                 * 拖拽是隐藏手势 —— 不给一行字，用户永远不会长按那个 ⋮。
                 * 放在字段列表末尾而不是顶部：读完一整列格子之后再看到，比
                 * 一进来就被一行说明挡着更合适。
                 */
                Text(
                    tr(R.string.ed_field_drag_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.height(6.dp))
                // tr 是 @Composable，只能在组合期取；onClick 是普通 lambda
                val newFieldName = tr(R.string.ed_field_new)
                AssistChip(
                    onClick = {
                        draft = oc.copy(fields = oc.fields + OcField(name = newFieldName, value = ""))
                    },
                    label = { Text(tr(R.string.ed_field_add)) },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                )
            }

            /*
             * 问答存档：与这个人有关的每日一问，新的在上面。
             *
             * 只读。要改回答就回「叩寂求音」里去改 —— 那里才是它唯一的家。
             */
            if (qaLogs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        tr(R.string.ed_qa_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr(R.string.ed_qa_count, qaLogs.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(qaLogs, key = { "qa-" + it.id }) { log ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp),
                    ) {
                        Text(
                            log.questionText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(log.answer, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            log.date,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }

            if (relatedArticles.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        tr(R.string.art_related_n, relatedArticles.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(relatedArticles, key = { "rel-art-" + it.id }) { a ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenArticle(a.id) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                a.title.ifBlank { tr(R.string.art_untitled) },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                tr(R.string.art_meta, a.category, a.wordCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "\u203a",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }

            /*
             * 关系：他和谁连着。
             *
             * 放在文章后面 —— 文章那块更长，关系通常只有三五条，扫一眼就看完了。
             */
            if (myRelations.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        tr(R.string.ed_relation_n, myRelations.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(myRelations, key = { "rel-" + it.id }) { r ->
                    val outgoing = r.fromId == ocId
                    val otherId = if (outgoing) r.toId else r.fromId
                    val other = allOcs.firstOrNull { it.id == otherId }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRelation(r.id) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                other?.name.orEmpty()
                                    .ifBlank { tr(R.string.ed_relation_missing) },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            /*
                             * 方向要标出来。
                             *
                             * 「师父 → 徒弟」和「徒弟 → 师父」是两条不同的线，只写
                             * 「师徒」会让人分不清谁是谁的师父 —— 而这正是写关系时
                             * 最容易搞反的地方。
                             */
                            Text(
                                tr(
                                    if (outgoing) R.string.ed_relation_out
                                    else R.string.ed_relation_in,
                                    r.type,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "\u203a",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(24.dp))
                Text(
                    tr(R.string.ed_autosave_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    /*
     * AI 结构化回填。只在 draft 非空时渲染 —— 数据是异步读的，刚进页面
     * 那一瞬间 draft 还是 null，直接解引用会崩。
     *
     * 窗口的三种形态完全由 [StructureState] 决定：没跑过 → 输入原文；
     * 正在跑 → 告诉他可以关掉；跑完了 → 勾选结果。窗口本身不再持有请求。
     */
    val ocForStructure = draft
    if (showStructure && ocForStructure != null) {
        StructureDialog(
            stage = myStructure,
            existing = ocForStructure.fields.associate { it.name to it.value },
            onRawChange = { vm.setStructureRaw(ocForStructure.id, it) },
            onStart = { raw ->
                vm.startStructure(ocForStructure.id, raw)
                /* 立刻关窗：让用户盯着转圈十秒什么也做不了，而这十秒服务端已在算钱 */
                showStructure = false
            },
            onApply = { picked ->
                /*
                 * 同名的写进已有那一条，**不新增**。
                 *
                 * 新增的话档案里会出现两个「弱点」：它们 id 不同，同步时是两条
                 * 独立记录，AI 出题会把同一格看两遍，作者自己也分不清哪个算。
                 * 而预设的 18 个字段本来就是建好待填的空格子 —— AI 该做的是
                 * 填格子，不是再摆一排新格子。
                 *
                 * 覆盖的风险由 UI 承担：勾选行上标了「同名 · 覆盖」并显示原值，
                 * 而且写入会记一版历史，回滚一次就拿回来了。
                 */
                val byName = picked.distinctBy { it.name }.associateBy { it.name }
                val filled = ocForStructure.fields.map { f ->
                    val s = byName[f.name] ?: return@map f
                    f.copy(value = s.value)
                }
                val known = ocForStructure.fields.map { it.name }.toSet()
                val added = picked
                    .distinctBy { it.name }
                    .filter { it.name !in known }
                    .map { OcField(name = it.name, value = it.value) }
                draft = ocForStructure.copy(fields = filled + added)
                /* 结果用掉了，清掉状态，标签回到「拆字段」 */
                vm.clearStructure()
            },
            onDismiss = { showStructure = false },
        )
    }

    /*
     * AI 挑刺结果。同样只在 draft 非空时渲染。
     *
     * 请求不在这里发 —— 点「挑刺」那一刻就已经在后台跑了，这个窗口只负责
     * 展示 issues。所以它没有「正在跑」的开窗形态，只有结果与失败。
     */
    val ocForLint = draft
    if (showLint && ocForLint != null) {
        LintDialog(
            stage = myLint,
            onDismiss = { showLint = false },
        )
    }

    /*
     * 版本历史。
     *
     * 回滚后必须重新读一次 draft：编辑页的 draft 是本地状态，回滚改的是库，
     * 不重新加载的话界面上还是旧内容，作者会以为回滚没生效然后又保存一次
     * —— 那次保存会把刚回滚的内容又覆盖回去。
     */
    if (showMomentPicker) {
        StampDialog(
            initial = null,
            eras = timeline.eras,
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showMomentPicker = false },
            onConfirm = { st ->
                showMomentPicker = false
                /* 先建空壳，选择器里才有这一格；内容随后填 */
                vm.ensureMoment(st)
                atStamp = st
            },
        )
    }

    /*
     * 删掉当前时刻。
     *
     * 只摘掉**这个角色**那一份覆盖，不删整条事件 —— 同一个时刻可能还挂着别的
     * 角色和世界条目的变化，那些不在这一屏上，误删了也看不见。措辞要把这个
     * 区别说出来，否则用户以为是「从时间轴上抹掉这一刻」。
     */
    val momentToClear = atStamp
    if (confirmClearMoment && momentToClear != null) {
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { confirmClearMoment = false },
                title = {
                    Text(
                        tr(
                            R.string.tl_clear_moment_title,
                            stampText(timeline.eras, momentToClear),
                        ),
                    )
                },
                text = { Text(tr(R.string.tl_clear_moment_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClearMoment = false
                        vm.clearMoment(ocId, momentToClear)
                        atStamp = null
                    }) {
                        Text(
                            tr(R.string.tl_clear_moment_ok),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClearMoment = false }) {
                        Text(tr(R.string.ed_nevermind))
                    }
                },
            )
        }
    }

    if (showHistory && draft != null) {
        VersionHistoryDialog(
            versions = versionList,
            currentPayload = currentPayload,
            loadPayload = { seq -> vm.payloadAt(ocId, seq) },
            onRestore = { seq ->
                vm.restoreVersion(ocId, seq)
                scope.launch {
                    vm.reloadOc(ocId)?.let { draft = it }
                    currentPayload = vm.currentPayload(ocId).orEmpty()
                }
            },
            onDismiss = { showHistory = false },
        )
    }

    if (confirmDelete) {
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr(R.string.ed_delete_title, oc.name.ifBlank { tr(R.string.ed_untitled) })) },
                text = { Text(tr(R.string.ed_delete_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        /*
                         * 先立旗，再删。
                         *
                         * 旗子必须在 onBack() 之前立好 —— onBack 会立刻触发
                         * onDispose，而 onDispose 是同步读这个 flag 的。
                         * 顺序反了，那道保险就照常触发，等于白立。
                         */
                        deletedNow.value = true
                        // 删完才返回：列表不会「先显示再消失」闪一下
                        vm.deleteOc(oc.id) { onBack() }
                    }) { Text(tr(R.string.ed_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(tr(R.string.ed_nevermind)) }
                },
            )
        }
    }
}

/**
 * 把 [from] 那一项搬到 [to] 的位置，其余顺次让位。
 *
 * 只在相邻上下移里用（from 与 to 差 1），但实现是通用的：越界或原地不动
 * 一律原样返回 —— 调用方的按钮置灰只是「别按」，这里才是最后一道，
 * 免得某次下标算错把字段列表变成空。
 */
private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to) return this
    if (from !in indices || to !in indices) return this
    val out = toMutableList()
    out.add(to, out.removeAt(from))
    return out
}

