package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import com.whitemoon319.ocvault.ui.design.OcDialog
import androidx.compose.runtime.saveable.rememberSaveable
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TextField
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.GalleryStore
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.mergeEdit
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.ChapterTimeline
import com.whitemoon319.ocvault.data.model.pathIn
import com.whitemoon319.ocvault.ui.article.NewChapterDialog
import com.whitemoon319.ocvault.ui.article.writingDialogs
import com.whitemoon319.ocvault.ui.article.chapterTime
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.ui.roleplay.encodeStamp
import com.whitemoon319.ocvault.ui.roleplay.decodeStamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.data.model.EventEdit
import com.whitemoon319.ocvault.ui.roleplay.pointLabel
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

@Composable
fun OcEditScreen(
    vm: VaultViewModel,
    ocId: String,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit = {},
    onOpenRelation: (String) -> Unit = {},
    onOpenRelationGraph: (String) -> Unit = {},
    onHub: (String) -> Unit = {},
    openStructure: Boolean = false,
    openCheck: Boolean = false,
) {
    /* 生日要用当前企划的纪元表来显示（「公元618年」而不是「618」） */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    var draft by remember(ocId) { mutableStateOf<Oc?>(null) }
    var loaded by remember(ocId) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // AI 结构化回填（M2）：贴一段人物小传，让服务端拆成字段
    var showStructure by rememberSaveable(ocId) { mutableStateOf(openStructure) }
    var choosingCheck by rememberSaveable(ocId) { mutableStateOf(openCheck) }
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
    var momentKey by rememberSaveable(ocId) { mutableStateOf(encodeStamp(null)) }
    var sourceId by rememberSaveable(ocId) { mutableStateOf<String?>(null) }
    var edit by remember(ocId) { mutableStateOf<EventEdit?>(null) }
    val atStamp = remember(momentKey) { decodeStamp(momentKey) }
    var badSource by remember(ocId) { mutableStateOf(false) }
    var recovered by remember(ocId) { mutableStateOf<VaultViewModel.MomentDraft?>(null) }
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
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val chapterLinks = remember(timeline) { ChapterTimeline(timeline) }
    var writing by writingDialogs(ocId).seed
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
    var versionList by remember(ocId) {
        mutableStateOf(emptyList<com.whitemoon319.ocvault.data.repo.VersionHistory.VersionInfo>())
    }
    val allOcs by vm.ocs.collectAsStateWithLifecycle()

    /*
     * 两个 AI 任务的状态。
     *
     * 任务本身在 viewModelScope 里跑，这里只订阅「跑到哪了」。所以用户随时
     * 可以关掉窗口、返回列表、去别的 Tab —— 请求不会跟着一起死，跑完
     * 会由 VaultApp 弹一句 Toast，并且这里的 done 一变就把结果窗口重新拉起来。
     */
    val structureState by vm.ai.structure.collectAsStateWithLifecycle()
    val lintState by vm.ai.lint.collectAsStateWithLifecycle()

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
    val taskKey = com.whitemoon319.ocvault.ui.AiController.EditorKey(ocId, atStamp, sourceId)
    val myStructure = structureState[taskKey]
    val myLint = lintState[taskKey]

    /*
     * 跑完就自动把结果窗口拉起来。
     *
     * 用户刚才主动点了「拆字段」或「挑刺」，结果出来了当然要看；如果他已经
     * 翻到别的页面，这段 LaunchedEffect 不会执行，结果留在 flow 里，等他
     * 回到这个角色时再弹 —— 这比「弹一个跟当前页面无关的对话框」正确。
     */
    LaunchedEffect(taskKey, myStructure?.done, myStructure?.fields?.size) {
        val s = myStructure
        if (!choosingCheck && s != null && s.done && s.fields.isNotEmpty()) showStructure = true
    }
    LaunchedEffect(taskKey, myLint?.done) {
        val s = myLint
        if (!choosingCheck && !showStructure && s != null && s.done) showLint = true
    }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    /*
     * 打开历史面板时才拉数据。
     *
     * 不在进入编辑页时预取：绝大多数编辑会话根本不看历史，预取等于给每次
     * 进页面都加一次「读全表 + 走链」。历史是按需的。
     */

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
                if (inline != null && atStamp == null) draft = draft?.copy(avatar = inline)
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
                } else if (atStamp == null && cur != null && cur.gallery.size < GalleryStore.MAX_COUNT) {
                    draft = cur.copy(gallery = cur.gallery + b64)
                }
            }
        }
    }

    var submitted by remember(ocId) { mutableStateOf<Oc?>(null) }

    var saving by remember(ocId) { mutableStateOf(false) }
    var blocked by remember(ocId) { mutableStateOf(false) }
    var leaveAfterSave by remember(ocId) { mutableStateOf(false) }
    var attached by remember(ocId) { mutableStateOf(true) }
    val deletedNow = remember(ocId) { mutableStateOf(false) }
    val undoStack = remember(ocId, atStamp, sourceId) { mutableStateListOf<Oc>() }
    androidx.compose.runtime.DisposableEffect(ocId) { onDispose { attached = false } }

    fun resetBaseline(value: Oc?) {
        momentKey = encodeStamp(null)
        sourceId = null
        edit = null
        base = value
        submitted = value
        draft = value
    }

    fun retain(value: Oc, source: EventEdit) {
        val pending = VaultViewModel.MomentDraft(value, source.event)
        vm.retainMoment(pending)
        recovered = pending
    }

    fun persistDraft(d: Oc): Boolean {
        if (saving) return false
        if (d == submitted) return true
        val b = base ?: return false
        val current = edit
        if (current == null) {
            if (decodeStamp(momentKey) != null) return false
            if (blocked) {
                vm.retainProfile(b, d)
                return false
            }
            saving = true
            vm.saveOc(b, d) { saved ->
                saving = false
                if (deletedNow.value) return@saveOc
                // More input can arrive while Room is writing, even on the way out of the screen.
                val latest = draft ?: d
                val next = saved?.mergeEdit(d, latest)
                if (saved == null || next == null) {
                    leaveAfterSave = false
                    blocked = true
                    vm.retainProfile(b, latest)
                    return@saveOc
                }
                if (saved.copy(updatedAt = d.updatedAt) != d) undoStack.clear()
                vm.forgetProfile(ocId)
                base = saved
                submitted = saved
                draft = next
                if (next != saved) persistDraft(next)
                else if (attached && leaveAfterSave) {
                    leaveAfterSave = false
                    onBack()
                }
            }
            return false
        } else {
            val next = vm.timelineEditor.submitMoment(current, current.edit(b, d), b) { retain(d, current) }
            if (next == null) {
                retain(d, current)
                return false
            }
            edit = next
        }
        submitted = d
        return true
    }

    fun flush() = draft?.let { persistDraft(it) } == true

    fun selectMoment(next: Stamp?, eventId: String?) {
        if (!flush()) return
        val b = base ?: return
        if (next == null) return resetBaseline(b)
        val current = EventEdit.open(vm.timeline.value, ocId, next, eventId)
        if (current == null || current.expected.projectId != b.projectId) {
            badSource = true
            return
        }
        edit = current
        momentKey = encodeStamp(next)
        sourceId = current.event.id
        submitted = current.project(b)
        draft = submitted
    }

    LaunchedEffect(ocId) {
        val original = vm.loadOc(ocId)
        val stamp = decodeStamp(momentKey)
        val event = sourceId
        val pending = vm.profileDraft(ocId)
        if (pending != null) {
            resetBaseline(pending.base)
            draft = pending.draft
            blocked = true
            loaded = true
            return@LaunchedEffect
        }
        resetBaseline(original)
        if (original != null) {
            recovered = vm.retainedMoment(original.projectId, ocId)
            if (stamp != null && event != null) selectMoment(stamp, event)
        }
        loaded = true
    }

    if (badSource) OpaqueTheme {
        com.whitemoon319.ocvault.ui.timeline.ReignDialog(tr(R.string.point_lost), { badSource = false }) {
            Text(tr(R.string.point_changed))
        }
    }

    val latestDraft by rememberUpdatedState(draft)
    val latestPersist by rememberUpdatedState<(Oc) -> Unit> { d -> persistDraft(d) }

    LaunchedEffect(draft, atStamp, sourceId) {
        val d = draft
        if (!loaded || d == null || d == submitted) return@LaunchedEffect
        delay(500)
        if (draft == d) persistDraft(d)
    }

    fun leave() {
        if (blocked) {
            val original = base ?: return
            vm.retainProfile(original, draft ?: return)
            onBack()
        } else if (flush()) onBack() else if (saving) leaveAfterSave = true
    }
    androidx.activity.compose.BackHandler(enabled = saving || draft != submitted) { leave() }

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
    var undoRestoring by remember(ocId, atStamp, sourceId) { mutableStateOf(false) }
    var lastUndoPushAt by remember(ocId, atStamp, sourceId) { mutableLongStateOf(0L) }

    LaunchedEffect(draft, atStamp, sourceId) {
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
        if (undoStack.size > 1 && now - lastUndoPushAt < 800L) {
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
            lastUndoPushAt = 0L
            draft = undoStack.last()
        }
    }
    com.whitemoon319.ocvault.ui.SaveOnExit(ocId) {
        if (!deletedNow.value) draft?.let { latestPersist(it) }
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

    writing?.let { NewChapterDialog(vm, it, { writing = null }, onOpenArticle) }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val scopeHint = tr(R.string.mt_biography_scope)
            Column {
                OcEditorBar(
                    name = oc.name,
                    canUndo = undoStack.size >= 2,
                    onBack = ::leave,
                    undoLast = undoLast,
                    onHistory = {
                        scope.launch {
                            versionList = vm.loadVersions(ocId)
                            currentPayload = vm.currentPayload(ocId).orEmpty()
                            showHistory = true
                        }
                    },
                    onBiography = {
                        vm.generateBiography(ocId, onBlocked = {
                            android.widget.Toast.makeText(ctx, scopeHint, android.widget.Toast.LENGTH_SHORT).show()
                        }) { onOpenArticle(it) }
                    },
                    onDelete = { confirmDelete = true },
                )
                if (blocked) {
                    Text(tr(R.string.profile_changed), modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.error)
                    Row {
                        TextButton(tr(R.string.profile_retry), {
                            blocked = false
                            flush()
                        })
                        TextButton(tr(R.string.profile_discard), {
                            scope.launch {
                                val latest = vm.loadOc(ocId)
                                vm.forgetProfile(ocId)
                                undoStack.clear()
                                resetBaseline(latest)
                                blocked = false
                                if (latest == null) onBack()
                            }
                        })
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item { Spacer(Modifier.height(Spacing.xs)) }

            /*
             * 时间点选择器。
             *
             * 放在头像上面：先确定「看哪个时刻」，再谈那一刻长什么样。
             * 基线永远排第一 —— 它是默认形态，也是所有覆盖的参照物。
             */
            item {
                OcMomentSelector(timeline, ocId, oc.name, edit, ::selectMoment, ::flush) { shown ->
                    val b = base
                    if (b != null && edit === shown) {
                        val cleared = vm.timelineEditor.submitMoment(shown, shown.clear(), b) { badSource = true }
                        if (cleared != null) resetBaseline(b) else badSource = true
                    }
                }
                OcTextButtonEx(tr(R.string.point_title), {
                    if (flush()) {
                        val point = edit?.takeIf { it.exact && it.expected == vm.timeline.value }
                        onHub(if (point == null) com.whitemoon319.ocvault.ui.roleplay.sliceRoute(oc.projectId, oc.id, atStamp)
                            else com.whitemoon319.ocvault.ui.roleplay.pointRoute(oc.projectId, oc.id,
                                com.whitemoon319.ocvault.data.roleplay.SliceAnchor(point.event.stamp, eventId = point.event.id)))
                    }
                })
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OcAvatar(
                        oc = oc,
                        size = 88.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = atStamp == null) { pickAvatar.launch("image/*") },
                    )
                    Spacer(Modifier.width(Spacing.lg))
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr(R.string.ed_avatar),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            tr(R.string.ed_avatar_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (atStamp == null && oc.avatar.isNotBlank()) {
                            OcTextButtonEx(tr(R.string.ed_avatar_remove), onClick = {
                                    AvatarStore.evict(oc.avatar)
                                    draft = oc.copy(avatar = "")
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), contentColor = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item {
                TextField(
                    value = oc.name,
                    onValueChange = { draft = oc.copy(name = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.ed_name),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            item {
                TextField(
                    value = oc.subtitle,
                    onValueChange = { draft = oc.copy(subtitle = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.ed_subtitle),
                    placeholder = tr(R.string.ed_subtitle_hint),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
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
                if (atStamp != null) Text(tr(R.string.moment_read_only), style = MaterialTheme.typography.bodySmall)
                TagEditor(
                    tags = oc.tags,
                    editable = atStamp == null,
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
                        Spacer(Modifier.width(Spacing.sm))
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
                    Spacer(Modifier.height(Spacing.tight))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        oc.gallery.forEach { b64 ->
                            GalleryThumb(
                                b64 = b64,
                                editable = atStamp == null,
                                onRemove = { draft = oc.copy(gallery = oc.gallery - b64) },
                            )
                        }
                        if (atStamp == null && oc.gallery.size < GalleryStore.MAX_COUNT) {
                            OcAssistChip(
                                onClick = { pickGallery.launch("image/*") },
                                label = { Text(tr(R.string.ed_gallery_add)) },
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            )
                        }
                    }
                    if (galleryFailed) {
                        Spacer(Modifier.height(Spacing.xs))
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
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OcAssistChip(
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
                            OcAssistChip(
                                onClick = { lintMenu = true },
                                label = { Text(lintLabel) },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.FactCheck,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            OcDropdownMenu(
                                expanded = lintMenu,
                                onDismissRequest = { lintMenu = false },
                            ) {
                                OcDropdownMenuItem(
                                    text = { Text(tr(R.string.ai_lint_moment)) },
                                    onClick = {
                                        lintMenu = false
                                        val st = myLint
                                        if (st != null && st.done && st.mode == "moment") {
                                            showLint = true
                                        } else if (st?.busy != true) {
                                            vm.ai.startLint(
                                                oc, allOcs,
                                                source = edit,
                                                worlds = worlds,
                                            )
                                        }
                                    },
                                )
                                OcDropdownMenuItem(
                                    text = { Text(tr(R.string.ai_lint_timeline)) },
                                    /* 时间轴上没有改动就没得校；正在跑也别再点 */
                                    enabled = moments.isNotEmpty() && myLint?.busy != true,
                                    onClick = {
                                        lintMenu = false
                                        vm.ai.startLint(
                                            oc, allOcs,
                                            source = edit,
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
                Spacer(Modifier.height(Spacing.tight))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Oc.ROLES.forEach { role ->
                        OcFilterChip(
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
                Spacer(Modifier.height(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.snug)) {
                    PRESET_COLORS.forEach { argb ->
                        val picked = oc.colorArgb.normalizedAccent() == argb
                        Box(
                            Modifier
                                .size(if (picked) 34.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .clickable(enabled = atStamp == null) { draft = oc.copy(colorArgb = argb) },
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
                Spacer(Modifier.height(Spacing.xs))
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
                        canMoveUp = atStamp == null && idx > 0,
                        canMoveDown = atStamp == null && idx >= 0 && idx < oc.fields.lastIndex,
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
                    tr(if (atStamp == null) R.string.ed_field_drag_hint else R.string.moment_read_only),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.height(Spacing.tight))
                // tr 是 @Composable，只能在组合期取；onClick 是普通 lambda
                val newFieldName = tr(R.string.ed_field_new)
                OcAssistChip(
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
                    Spacer(Modifier.height(Spacing.xl))
                    Text(
                        tr(R.string.ed_qa_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(Spacing.xs))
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
                            .padding(top = Spacing.md, bottom = Spacing.xs),
                    ) {
                        Text(
                            log.questionText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(log.answer, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            log.date,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }

            item {
                com.whitemoon319.ocvault.ui.world.WorldBacklinks(vm, ocId, atStamp,
                    worlds.filter { ocId in it.linkedOcIds }.map { it.id }, onHub)
                OcTextButtonEx(tr(R.string.chapter_write_oc), onClick = {
                    val event = timeline.events.singleOrNull { it.id == sourceId && it.stamp == atStamp }
                    writing = Article(projectId = oc.projectId, linkedOcIds = listOf(ocId),
                        stamp = atStamp, eventId = event?.id)
                })
            }
            if (relatedArticles.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(Spacing.xl))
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
                            .padding(vertical = Spacing.snug),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                listOf(a.pathIn(project), a.title.ifBlank { tr(R.string.art_untitled) })
                                    .filter { it.isNotBlank() }.joinToString(" › "),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                chapterTime(a, timeline, chapterLinks) + " · " +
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
            item(key = "pair-chronicle") {
                com.whitemoon319.ocvault.ui.relation.PickPeer(oc, allOcs, atStamp, onHub)
            }
            if (myRelations.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(Spacing.xl))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            tr(R.string.ed_relation_n, myRelations.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        /* 从角色直接看他的局部关系图：只显示一 / 两层邻居 */
                        TextButton(
                            tr(R.string.rel_open_graph),
                            onClick = { onOpenRelationGraph(ocId) },
                        )
                    }
                }
                items(myRelations, key = { "rel-" + it.id }) { r ->
                    val outgoing = r.fromId == ocId
                    val otherId = if (outgoing) r.toId else r.fromId
                    val other = allOcs.firstOrNull { it.id == otherId }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRelation(r.id) }
                            .padding(vertical = Spacing.snug),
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
                Spacer(Modifier.height(Spacing.xxl))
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
            existing = ocForStructure.fields,
            otherRunning = structureState.values.any { it.busy } && myStructure?.busy != true && myStructure?.fields.isNullOrEmpty(),
            onRawChange = { vm.ai.setStructureRaw(taskKey, it) },
            onStart = { raw ->
                vm.ai.startStructure(taskKey, raw)
                /* 立刻关窗：让用户盯着转圈十秒什么也做不了，而这十秒服务端已在算钱 */
                showStructure = false
            },
            onApply = { picked ->
                draft = ocForStructure.copy(fields = applyStructure(ocForStructure.fields, picked))
                /* 结果用掉了，清掉状态，标签回到「拆字段」 */
                myStructure?.let(vm.ai::clearStructure)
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
    if (choosingCheck && ocForLint != null) {
        OcDialog(
            onDismissRequest = { choosingCheck = false },
            title = { Text(tr(R.string.rp_hub_lint)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(ocForLint.name.ifBlank { tr(R.string.label_untitled) })
                    Text(tr(R.string.rp_hub_cost))
                    if (myLint != null) OcTextButtonEx(tr(if (myLint.busy) R.string.ed_lint_busy else R.string.rp_hub_result), {
                        choosingCheck = false
                        showLint = true
                    })
                    OcTextButtonEx(tr(R.string.ai_lint_moment), {
                        choosingCheck = false
                        vm.ai.startLint(ocForLint, allOcs, source = edit, worlds = worlds)
                    }, enabled = lintState.values.none { it.busy })
                    if (moments.isEmpty()) Text(tr(R.string.rp_hub_no_moment))
                    else OcTextButtonEx(tr(R.string.ai_lint_timeline), {
                        choosingCheck = false
                        vm.ai.startLint(ocForLint, allOcs, source = edit, mode = "timeline", worlds = worlds)
                    }, enabled = lintState.values.none { it.busy })
                }
            },
            confirmButton = { OcTextButtonEx(tr(R.string.label_cancel), { choosingCheck = false }) },
        )
    }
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
    recovered?.let { pending -> OpaqueTheme {
        OcDialog(onDismissRequest = { recovered = null }, title = { Text(tr(R.string.timeline_edit_failed)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stampText(timeline.eras, pending.event.stamp) + " · " + pending.event.pointLabel())
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text((listOf(pending.oc.name, pending.oc.subtitle, pending.oc.role) +
                            pending.oc.fields.map { it.name + " · " + it.value }).joinToString("\n"))
                    }
                }
            }, confirmButton = {
                TextButton(tr(R.string.timeline_back_base), {
                    scope.launch {
                        val saved = vm.reloadOc(ocId)?.takeIf { it.projectId == pending.oc.projectId } ?: return@launch
                        resetBaseline(saved)
                        vm.forgetMoment(pending.oc.projectId, ocId)
                        recovered = null
                    }
                })
            }, dismissButton = { TextButton(tr(R.string.tl_cancel), { recovered = null }) })
    } }

    if (showHistory && draft != null) {
        VersionHistoryDialog(
            versions = versionList,
            currentPayload = currentPayload,
            loadPayload = { seq -> vm.payloadAt(ocId, seq) },
            onRestore = restore@{ seq ->
                if (saving || blocked || draft != submitted) return@restore false
                if (!vm.restoreVersion(ocId, seq, currentPayload)) return@restore false
                val restored = vm.reloadOc(ocId) ?: return@restore false
                resetBaseline(restored)
                versionList = vm.loadVersions(ocId)
                currentPayload = vm.currentPayload(ocId).orEmpty()
                true
            },
            onDismiss = { showHistory = false },
        )
    }

    if (confirmDelete) {
        CastChangeDialog(vm, listOfNotNull(base), null,
            title = tr(R.string.ed_delete_title, oc.name.ifBlank { tr(R.string.ed_untitled) }),
            message = tr(R.string.ed_delete_body), dismiss = { confirmDelete = false },
            saved = {
                deletedNow.value = true
                confirmDelete = false
                onBack()
            })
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
