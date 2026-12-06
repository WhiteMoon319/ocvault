package com.whitemoon319.ocvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.data.model.OcField
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintIssue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
fun OcEditScreen(vm: VaultViewModel, ocId: String, onBack: () -> Unit) {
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
    val versionList by vm.versionList.collectAsStateWithLifecycle()
    val allOcs by vm.ocs.collectAsStateWithLifecycle()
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
            val name = AvatarStore.save(ctx, ocId, uri)
            if (name != null) draft = draft?.copy(avatar = name)
        }
    }

    LaunchedEffect(ocId) {
        draft = vm.loadOc(ocId)
        loaded = true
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
    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(500)
        vm.saveOc(d)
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
    DisposableEffect(ocId) {
        onDispose {
            if (!deletedNow.value) latestDraft?.let { vm.saveOc(it) }
        }
    }

    val oc = draft
    if (oc == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) "这条记录已经不存在了" else "载入中…",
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
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Text(
                        oc.name.ifBlank { "未命名" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "删除",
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
                            "头像",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "点左边的圆从相册选一张，会自动居中裁成方形。",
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
                                Text("移除头像", color = MaterialTheme.colorScheme.error)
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
                    label = { Text("名字") },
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
                    label = { Text("一句话定位") },
                    placeholder = { Text("比如：青云宗外门弟子，剑修，右手有旧伤") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = fieldColors,
                )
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
                 */
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = { showStructure = true },
                        label = { Text("拆字段") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    AssistChip(
                        onClick = { showLint = true },
                        label = { Text("挑刺") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.FactCheck,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    AssistChip(
                        onClick = { showHistory = true },
                        label = { Text("历史") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }

            item {
                Text("身份", style = MaterialTheme.typography.labelSmall,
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
                Text("主题色", style = MaterialTheme.typography.labelSmall,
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
                    Text("档案字段", style = MaterialTheme.typography.titleMedium,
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
                Spacer(Modifier.height(4.dp))
                AssistChip(
                    onClick = {
                        draft = oc.copy(fields = oc.fields + OcField(name = "新字段", value = ""))
                    },
                    label = { Text("加一个字段") },
                    leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    "改动会自动保存到本机。换行、断网都不影响。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    /*
     * AI 结构化回填的对话框。
     *
     * 只在 draft 非空时渲染 —— OcEditScreen 的数据是异步读的，刚进页面
     * 那一瞬间 draft 还是 null，直接解引用会崩。
     */
    val ocForStructure = draft
    if (showStructure && ocForStructure != null) {
        StructureDialog(
            vm = vm,
            existing = ocForStructure.fields.associate { it.name to it.value },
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
            },
            onDismiss = { showStructure = false },
        )
    }

    /*
     * AI 挑刺对话框。同样只在 draft 非空时渲染。
     *
     * others 传的是「其他角色」—— 自己会被 lintOc 跳过，所以这里不用先过滤。
     */
    val ocForLint = draft
    if (showLint && ocForLint != null) {
        LintDialog(
            vm = vm,
            oc = ocForLint,
            others = allOcs,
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
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除「${oc.name.ifBlank { "未命名" }}」？") },
            text = { Text("会从列表移除，并在本地留一条删除标记。这样多端同步时，别的设备上的旧版本不会把它推回来。") },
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
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("算了") }
            },
        )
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

@Composable
private fun FieldRow(
    field: OcField,
    colors: TextFieldColors,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onChange: (OcField) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    /*
     * 删除确认。
     *
     * 这个按钮原来是一点就删，而它在每一行的最右边 —— 右侧正好是拇指
     * 滑动的落点，又和「值」输入框只隔 8dp。手指在长文本里定位的时候，
     * 误触一次就是整段没了；字段本身还有 id，删掉再加回来在版本历史里
     * 看起来是「删一建一」，不是「删了又填回来」。
     *
     * 确认框里带上字段名和值的前几个字，让作者确认的是**这一条**，
     * 而不是一个抽象的「确定要删吗」。
     */
    var confirmRemove by remember(field.id) { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.width(92.dp)) {
            TextField(
                value = field.name,
                onValueChange = { onChange(field.copy(name = it)) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.labelSmall,
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                colors = colors,
            )
        }
        Spacer(Modifier.width(8.dp))
        TextField(
            value = field.value,
            onValueChange = { onChange(field.copy(value = it)) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("…", style = MaterialTheme.typography.bodySmall) },
            textStyle = MaterialTheme.typography.bodyMedium,
            minLines = 1,
            maxLines = 8,
            shape = MaterialTheme.shapes.small,
            colors = colors,
        )
        /*
         * 一行只放一个「⋮」，不塞三个图标。
         *
         * 行的宽度是抢来的：字段名 92dp 定宽、值那一栏要尽可能宽。再加两个
         * 箭头图标，值就只剩不到 190dp，长句子的换行密度肉眼可见地变差。
         * 调顺序不是高频动作，收进菜单，把位置留给正文。
         */
        var menuOpen by remember(field.id) { mutableStateOf(false) }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "这个字段的更多操作",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text("上移") },
                    enabled = canMoveUp,
                    onClick = {
                        menuOpen = false
                        onMoveUp()
                    },
                )
                DropdownMenuItem(
                    text = { Text("下移") },
                    enabled = canMoveDown,
                    onClick = {
                        menuOpen = false
                        onMoveDown()
                    },
                )
                DropdownMenuItem(
                    text = { Text("删掉这个字段", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        confirmRemove = true
                    },
                )
            }
        }
    }

    if (confirmRemove) {
        val label = field.name.ifBlank { "这一条" }
        val preview = field.value.replace("\n", " ").trim()
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("删掉「$label」？") },
            text = {
                Text(
                    if (preview.isBlank()) {
                        "这一格还是空的，删掉不影响内容。"
                    } else {
                        "这一格里写着：${preview.take(60)}" +
                            if (preview.length > 60) "…" else ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text("删掉", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("算了") }
            },
        )
    }
}

/**
 * AI 结构化回填对话框。
 *
 * ── 为什么是「先看再勾」而不是「一键填充」───────────────
 *
 * 服务端给的每条都带 confidence，但那只是模型的自评，不是事实。
 * 模型会：
 *   · 把形容词当字段值（「他很冷漠」→ 性格:很冷漠，这是同义反复）
 *   · 拆出同名的字段，和作者已经写好的重叠
 *   · 在信息不足时硬凑一条低分项
 *
 * 所以这里必须让作者自己勾。
 *
 * ── 同名字段的处理：改成「填进去」，不再是「不许勾」────────
 *
 * 原来的做法是同名一律禁用勾选。理由是不覆盖作者写好的东西 —— 方向没错，
 * 但结论错了：最常见的场景恰恰是**字段建好了、值还没填**（预设 18 个字段
 * 全是空的），这时 AI 拆出来的「性格关键词」正是要用它填的那一格，而它
 * 被禁用了。作者只能手动复制粘贴，或者先删掉空字段再加一条新的 ——
 * 后者还会让字段 id 变掉，历史里看起来像一删一建。
 *
 * 现在的规则：
 *   · 同名 → 勾选后**写进已有的那一条**，不新增重复字段
 *   · 原值非空时会被覆盖 —— 所以行内标明白「会覆盖」，并且这次覆盖
 *     会进版本历史，回滚一次就能拿回来
 *   · 默认仍然不选同名项。默认值只影响「懒得看的人」，不该替他做决定
 */
@Composable
private fun StructureDialog(
    vm: VaultViewModel,
    /** 字段名 → 当前值。用 Map 而不是 Set，是为了能告诉作者「这一格现在写的是什么」 */
    existing: Map<String, String>,
    onApply: (List<FieldSuggestion>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var raw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<List<FieldSuggestion>>(emptyList()) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }

    val done = result.isNotEmpty()
    AlertDialog(
        /*
         * decorFitsSystemWindows = false 是「让对话框自己处理键盘」的前置条件。
         *
         * 默认的对话框窗口不接收 ime insets —— 键盘弹起来时它既不缩也不移，
         * 于是这个多行输入框的下半截被键盘盖住，而对话框又没有滚动条能带
         * 你下去看。关掉之后配合下面的 imePadding，整个对话框会浮到键盘上方。
         */
        properties = DialogProperties(decorFitsSystemWindows = false),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (done) "勾选要加进去的字段" else "AI 拆字段") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!done) {
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { raw = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("把人物小传、或随手写的设定贴进来") },
                        minLines = 6,
                        maxLines = 12,
                        enabled = !busy,
                        shape = MaterialTheme.shapes.small,
                    )
                    if (!error.isNullOrBlank()) {
                        Text(
                            error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        "只抽原文写到的内容，不推测、不补全。一次最多 8000 字（现在 ${raw.length}）。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    result.forEach { f ->
                        /* null = 档案里没有这个字段名；非 null = 有，值是它的当前值 */
                        val dupValue: String? = existing[f.name]
                        val dup = dupValue != null
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                /*
                                 * 同名的也能勾。勾上表示「填进已有那一格」，
                                 * 不是「再加一条同名的」—— 见文件顶部的说明。
                                 */
                                checked = f.name in picked,
                                onCheckedChange = { on ->
                                    picked = if (on) picked + f.name else picked - f.name
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        f.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${(f.confidence * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                    if (dup) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (dupValue.isNullOrBlank()) "同名 · 填入" else "同名 · 覆盖",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (dupValue.isNullOrBlank()) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            },
                                        )
                                    }
                                }
                                Text(
                                    f.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                /*
                                 * 会覆盖的时候把原值也摆出来。
                                 *
                                 * 不摆的话，「覆盖」两个字没有分量 —— 作者不知道
                                 * 自己将要丢掉的是什么，也就不会去看。原值在这里
                                 * 只截两行，够他认出「这是我写过的那段」。
                                 */
                                if (dup && !dupValue.isNullOrBlank()) {
                                    Text(
                                        "现在：${dupValue.replace("\n", " ").take(60)}"
                                            + if (dupValue.length > 60) "…" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (!error.isNullOrBlank()) {
                        Text(
                            error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!done) {
                TextButton(
                    enabled = raw.isNotBlank() && !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            error = null
                            vm.structureText(raw)
                                .onSuccess { list ->
                                    result = list
                                    /*
                                     * 默认勾选规则：
                                     *   · 档案里没这个字段名 → 勾（纯新增，没有风险）
                                     *   · 有名字但值是空的 → 勾（预设的 18 个空字段
                                     *     正是最需要 AI 填的地方，这也正是这次要修的）
                                     *   · 有值且非空 → 不勾（会覆盖作者的原文，让他自己决定）
                                     */
                                    picked = list
                                        .filter {
                                            val v = existing[it.name]
                                            v == null || v.isBlank()
                                        }
                                        .map { it.name }
                                        .toSet()
                                    if (list.isEmpty()) error = "AI 没从这段文字里抽出可用的字段"
                                }
                                .onFailure { error = it.message ?: "拆解失败" }
                            busy = false
                        }
                    },
                ) { Text(if (busy) "拆解中…（长文可能要一两分钟）" else "开始拆") }
            } else {
                TextButton(
                    enabled = picked.isNotEmpty(),
                    onClick = {
                        onApply(result.filter { it.name in picked })
                        onDismiss()
                    },
                ) { Text("应用 ${picked.size} 项") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(if (done) "取消" else "关闭")
            }
        },
    )
}

/**
 * AI 挑刺对话框。
 *
 * 和 [StructureDialog] 的关键区别：**它没有可「应用」的东西**。
 * 挑刺只输出文字提醒，不改任何数据，所以流程是单向的 —— 进来就开始，
 * 看完点关闭，没有确认步骤。
 *
 * 进来即调用（而不是像拆字段那样等用户点按钮）是因为这里没有输入成本：
 * 用户既然点了「挑刺」，意图已经很明确，再让他点一次「开始」是浪费。
 */
@Composable
private fun LintDialog(
    vm: VaultViewModel,
    oc: Oc,
    others: List<Oc>,
    onDismiss: () -> Unit,
) {
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var issues by remember { mutableStateOf<List<LintIssue>?>(null) }
    var truncated by remember { mutableStateOf(false) }

    LaunchedEffect(oc.id) {
        vm.lintOc(oc, others)
            .onSuccess { r ->
                issues = r.issues
                truncated = r.truncated
            }
            .onFailure { error = it.message ?: "挑刺失败" }
        busy = false
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("AI 挑刺") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val err = error
                val list = issues
                when {
                    busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "正在通读全档…（比出题慢一些）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    err != null -> Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )

                    list == null || list.isEmpty() -> Text(
                        "没挑出矛盾。\n\n这不等于档案没问题 —— 只是模型这次没找到可指摘的地方。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    else -> {
                        list.forEach { issue ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    Modifier
                                        .padding(top = 6.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(levelColor(issue.level)),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        issue.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    if (issue.evidence.isNotBlank()) {
                                        Text(
                                            "依据：${issue.evidence}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        /*
                                         * 没给依据的提示，可信度低一档。
                                         * 必须说出来 —— 否则作者会把模型随口一句
                                         * 当成结论去改设定。
                                         */
                                        Text(
                                            "模型没给依据，可信度低",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.outline,
                                        )
                                    }
                                }
                            }
                        }
                        if (truncated) {
                            Text(
                                "结果不完整：档案太大，这次只比对了一部分。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("关闭") }
        },
    )
}

/** error 红 / warn 黄 / 其他灰。未知 level 一律当 info，不假设服务端永远白名单 */
@Composable
private fun levelColor(level: String) = when (level) {
    "error" -> MaterialTheme.colorScheme.error
    "warn" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.outline
}
