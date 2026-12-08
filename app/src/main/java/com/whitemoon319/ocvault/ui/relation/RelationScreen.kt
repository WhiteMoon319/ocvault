package com.whitemoon319.ocvault.ui.relation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr

/** 节点占位尺寸。布局按它算最小间距，必须和实际渲染一致 */
private val NODE_W = 88.dp
private val NODE_H = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelationScreen(
    vm: VaultViewModel,
    onOpen: (String) -> Unit,
    onCreate: (String, String, String) -> Unit,
) {
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val relations by vm.relations.collectAsStateWithLifecycle()
    /* 世界条目自带 linkedOcIds，按世界筛关系网不需要新数据 */
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    /* 时刻筛选要读纪元和事件，才知道某条关系那一刻在不在 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    /* 节点构图存在 Settings 里（跟界面偏好一起同步），这里订阅它 */
    val settings by vm.settings.collectAsStateWithLifecycle()

    var selectedId by remember { mutableStateOf<String?>(null) }
    var listExpanded by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var newFrom by remember { mutableStateOf<String?>(null) }
    var newTo by remember { mutableStateOf<String?>(null) }
    var resetTick by remember { mutableStateOf(0) }

    /*
     * ── 导出 PNG ──────────────────────────────────────────────────
     *
     * 做法是「把图区域那块屏幕截下来」，不是重新用 Canvas 画一遍离屏图：
     *
     *   · 重画一遍等于把连线、箭头、标签、节点卡片、头像全部再实现一次 ——
     *     只要有一处和屏幕上的不一致，导出的图就是另一个样子。
     *   · 截图拿到的是**用户此刻看到的**（缩放、平移、拖过的位置、选中高亮），
     *     这恰好是他按下「导出」时想留下的东西。
     *
     * `hostView.draw(canvas)` 画的是整棵 View 树，所以用 translate 把图区域
     * 的窗口坐标抵消掉，得到的就是那一块。
     */
    var graphBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val hostView = androidx.compose.ui.platform.LocalView.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val exportDone = tr(R.string.rel_export_done)
    val exportFail = tr(R.string.rel_export_failed)

    fun exportGraph() {
        val b = graphBounds
        if (b.width <= 0f || b.height <= 0f) return
        val ok = runCatching {
            val w = b.width.toInt().coerceAtLeast(1)
            val h = b.height.toInt().coerceAtLeast(1)
            val bmp = android.graphics.Bitmap.createBitmap(
                w, h, android.graphics.Bitmap.Config.ARGB_8888,
            )
            val canvas = android.graphics.Canvas(bmp)
            canvas.translate(-b.left, -b.top)
            hostView.draw(canvas)
            val wrote = savePng(ctx, bmp)
            bmp.recycle()
            /*
             * 块的最后一句必须有值：`runCatching { }` 的类型取自最后一句表达式。
             * 原来最后一句是 bmp.recycle()（Unit），于是 getOrDefault(false) 拿到
             * RunCatching<Unit>，推断成 Any 并报 "Condition type mismatch"。
             */
            wrote
        }.getOrDefault(false)
        android.widget.Toast.makeText(
            ctx,
            if (ok) exportDone else exportFail,
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    val selectedOc = ocs.firstOrNull { it.id == selectedId }

    /*
     * 按世界筛。
     *
     * 世界条目自带 `linkedOcIds`（世界编辑页里勾的那些角色），所以「看某个世界的
     * 关系网」不需要任何新数据 —— 只取「两端都在这个世界里的人」之间的关系。
     *
     * 单选而不是多选：世界是分层的容器，同时看两个世界等于两张图叠在一起，
     * 比单选更难读懂。要看全部就点「全部世界」。
     */
    /*
     * 按时刻筛：只看这一刻存在的关系。
     *
     * 关系有了 since/until 之后，「618 年他认识谁」才是个能回答的问题。
     * 不选时刻 = 不按时间过滤，看整张网的完整样子 —— 这是默认值。
     */
    var atStamp by remember { mutableStateOf<Stamp?>(null) }
    var showStampPicker by remember { mutableStateOf(false) }
    val shownByTime = remember(relations, atStamp, timeline) {
        val st = atStamp ?: return@remember relations
        relations.filter { TimelineMath.relationActiveAt(timeline.eras, it, st) }
    }

    var worldFilter by remember { mutableStateOf<String?>(null) }
    /* 只列真的关联了角色的世界 —— 选了必然是空图的世界不该占一个 chip */
    val worldOptions = remember(worlds) { worlds.filter { it.linkedOcIds.isNotEmpty() } }
    val shownByWorld = remember(shownByTime, worldFilter, worldOptions) {
        val w = worldFilter ?: return@remember shownByTime
        val ids = worldOptions.firstOrNull { it.id == w }?.linkedOcIds?.toSet().orEmpty()
        if (ids.isEmpty()) shownByTime
        else shownByTime.filter { it.fromId in ids && it.toId in ids }
    }

    val shown = remember(shownByWorld, selectedId) {
        val sel = selectedId
        if (sel == null) shownByWorld
        else shownByWorld.filter { it.fromId == sel || it.toId == sel }
    }

    /*
     * 关系类型过滤。
     *
     * 空集 = 全部。多选而不是单选 —— 一段关系常常不止一个类型（宿敌 + 守护），
     * 单选会逼用户在每个类型之间来回切，只是想看「对峙的那几条线」而已。
     */
    var typeFilter by remember { mutableStateOf(setOf<String>()) }

    val shownByType = remember(shownByWorld, typeFilter) {
        if (typeFilter.isEmpty()) {
            shownByWorld
        } else {
            shownByWorld.filter { r -> r.typeList.any { it in typeFilter } }
        }
    }

    /*
     * 图里只画参与了可见关系的节点。
     *
     * 不这么做的话，筛「宿敌」时屏幕上会剩下十几个没有任何连线的孤点 ——
     * 看上去像数据丢了，而不是像筛选。
     *
     * ⚠ 原来只在**类型**筛选时裁节点，于是按世界 / 按时刻筛完就是
     * 「线全没了，人还站一排」，看着像筛选没生效。三个维度任何一个在筛，
     * 都只留端点 —— 线没了，人也不该留。
     */
    val anyFilter = typeFilter.isNotEmpty() || worldFilter != null || atStamp != null
    val graphOcs = remember(ocs, shownByType, anyFilter) {
        if (!anyFilter) {
            ocs
        } else {
            val keep = HashSet<String>()
            shownByType.forEach {
                keep.add(it.fromId)
                keep.add(it.toId)
            }
            ocs.filter { it.id in keep }
        }
    }

    val ocById = remember(ocs) { ocs.associateBy { it.id } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(tr(R.string.rel_title), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            when {
                                selectedOc != null -> tr(R.string.rel_selected, selectedOc.name.ifBlank { tr(R.string.ed_untitled) })
                                relations.isEmpty() -> tr(R.string.rel_empty)
                                else -> tr(R.string.rel_stats, ocs.size, relations.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { exportGraph() }) {
                        Icon(Icons.Outlined.Save, contentDescription = tr(R.string.rel_export))
                    }
                    IconButton(onClick = { resetTick++ }) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = tr(R.string.rel_relayout))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (ocs.size >= 2) {
                ExtendedFloatingActionButton(
                    onClick = { showCreate = true },
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text(tr(R.string.rel_link)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (ocs.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(64.dp))
                        Text(tr(R.string.rel_no_oc), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(R.string.rel_need_two),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                /*
                 * 世界过滤条。
                 *
                 * 和类型条分开成两行，因为它们是**与**关系、维度不同：
                 * 「唐这个国家里的人」+「宿敌」= 唐朝内部的敌对关系。
                 * 塞进同一行会让人以为是单选（选了这个就不能选那个）。
                 */
                if (worldOptions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = worldFilter == null,
                            onClick = { worldFilter = null },
                            label = { Text(tr(R.string.rel_world_all)) },
                        )
                        worldOptions.forEach { w ->
                            FilterChip(
                                selected = worldFilter == w.id,
                                onClick = {
                                    worldFilter = if (worldFilter == w.id) null else w.id
                                },
                                label = {
                                    Text(
                                        w.title.ifBlank { tr(R.string.ed_untitled) },
                                        maxLines = 1,
                                    )
                                },
                            )
                        }
                    }
                }

                /*
                 * 类型过滤条。
                 *
                 * 放在图上方而不是塞进顶栏：12 个类型横着滑，塞进顶栏会把标题挤没。
                 * 「全部」是一个显式 chip —— 点空白处取消过滤这件事不能靠猜。
                 */
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = typeFilter.isEmpty(),
                        onClick = { typeFilter = emptySet() },
                        label = { Text(tr(R.string.filter_all)) },
                    )
                    /* 候选同样要带上自定义与「数据里用过的」，否则筛不到旧数据里的类型 */
                    relationTypeOptions(
                        settings.relTypes,
                        relations.flatMap { it.typeList },
                    ).forEach { t ->
                        FilterChip(
                            selected = t in typeFilter,
                            onClick = {
                                typeFilter = if (t in typeFilter) typeFilter - t else typeFilter + t
                            },
                            label = { Text(t) },
                        )
                    }
                }
                /*
                 * 时刻条。单独一行而不是塞进类型条：它和类型、世界都不是一个维度，
                 * 混在一起会让人以为「选了时刻就不能筛类型」。
                 */
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = atStamp == null,
                        onClick = { atStamp = null },
                        label = { Text(tr(R.string.rel_at_all)) },
                    )
                    AssistChip(
                        onClick = { showStampPicker = true },
                        label = {
                            val st = atStamp
                            val text = if (st == null) {
                                tr(R.string.rel_at_pick)
                            } else {
                                stampText(timeline.eras, st)
                            }
                            Text(text)
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))

                /*
                 * 筛选后一个端点都不剩时，别留一块空白 —— 那看起来像卡了。
                 * 说清楚「这是筛出来的」，比让人去猜强。
                 */
                if (anyFilter && graphOcs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tr(R.string.rel_filter_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                GraphArea(
                    ocs = graphOcs,
                    relations = shownByType,
                    selectedId = selectedId,
                    onSelect = { selectedId = if (selectedId == it) null else it },
                    resetTick = resetTick,
                    savedPositions = settings.graphPos,
                    onPositions = vm::saveGraphPositions,
                    onResetPositions = vm::clearGraphPositions,
                    sessionKey = settings.currentProjectId,
                    onBounds = { graphBounds = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                }
                RelationPanel(
                    relations = shown,
                    ocById = ocById,
                    selectedName = selectedOc?.name,
                    expanded = listExpanded || selectedId != null,
                    onToggle = { listExpanded = !listExpanded },
                    onOpen = onOpen,
                )
            }
        }
    }

    if (showStampPicker) {
        StampDialog(
            initial = atStamp,
            eras = timeline.eras,
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showStampPicker = false },
            onConfirm = { st ->
                showStampPicker = false
                atStamp = st
            },
        )
    }

    if (showCreate) {
        /*
         * 建关系：两个框，点了框再挑人。
         *
         * 原版是「其一」「其二」两段，各自把全部角色铺一遍 —— 人一多就是两堵
         * 按钮墙，AlertDialog 的 text 区还不可滚动，第十个人就顶出屏幕。
         *
         * 也不用「一个列表连着点两下」：那样列表里没有可见的「下一次点击会填
         * 哪一端」，想换人每次都得重新推断一遍。框把这个状态摆成看得见的东西 ——
         * 粗边 + 高亮的那一端，就是接下来点角色会落进去的地方。
         */
        var query by remember { mutableStateOf("") }
        /* 当前在填哪一端。进来时①没选就先填①，①选过就填② */
        var activeSlot by remember { mutableStateOf(if (newFrom == null) 1 else 2) }
        val pickedA = newFrom
        val pickedB = newTo
        val ocA = pickedA?.let { ocById[it] }
        val ocB = pickedB?.let { ocById[it] }
        val matched = remember(ocs, query) {
            val q = query.trim()
            if (q.isEmpty()) ocs else ocs.filter { it.name.contains(q, true) }
        }
        /*
         * 把点到的人放进当前框。
         *
         * 同一个人不能同时占两端：如果另一端正是他，先把那一端松开，而不是
         * 拒绝这次点击 —— 点了没反应比「松开了另一端」更难理解。
         * 填好一端后，若另一端还空着，自动跳过去，省一次点击。
         */
        val assign: (String) -> Unit = { id ->
            if (activeSlot == 1) {
                newFrom = id
                if (newTo == id) newTo = null
                if (newTo == null) activeSlot = 2
            } else {
                newTo = id
                if (newFrom == id) newFrom = null
                if (newFrom == null) activeSlot = 1
            }
        }

        OpaqueTheme {
            AlertDialog(
                onDismissRequest = {
                    showCreate = false
                    newFrom = null
                    newTo = null
                },
                title = { Text(tr(R.string.rel_who)) },
                text = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SlotBox(
                                index = 1,
                                oc = ocA,
                                active = activeSlot == 1,
                                modifier = Modifier.weight(1f),
                                onTap = { activeSlot = 1 },
                            )
                            Icon(
                                Icons.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 6.dp).size(16.dp),
                            )
                            SlotBox(
                                index = 2,
                                oc = ocB,
                                active = activeSlot == 2,
                                modifier = Modifier.weight(1f),
                                onTap = { activeSlot = 2 },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr(R.string.rel_pick_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(tr(R.string.rel_search_hint)) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.heightIn(max = 260.dp)) {
                            items(matched, key = { it.id }) { oc ->
                                val slot = when (oc.id) {
                                    pickedA -> 1
                                    pickedB -> 2
                                    else -> 0
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.small)
                                        .background(
                                            if (slot != 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                                            else Color.Transparent
                                        )
                                        .clickable { assign(oc.id) }
                                        .padding(horizontal = 6.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OcAvatar(oc = oc, size = 28.dp, modifier = Modifier.clip(CircleShape))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            oc.name.ifBlank { tr(R.string.ed_untitled) },
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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
                                    if (slot != 0) {
                                        Text(
                                            if (slot == 1) "①" else "②",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                            if (matched.isEmpty()) {
                                item {
                                    Text(
                                        tr(R.string.rel_search_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = pickedA != null && pickedB != null,
                        onClick = {
                            val a = pickedA ?: return@TextButton
                            val b = pickedB ?: return@TextButton
                            showCreate = false
                            vm.createRelation(a, b) { id -> onCreate(a, b, id) }
                            newFrom = null
                            newTo = null
                        },
                    ) { Text(tr(R.string.rel_create)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showCreate = false
                        newFrom = null
                        newTo = null
                    }) { Text(tr(R.string.rel_cancel)) }
                },
            )
        }
    }
}

/**
 * 关系的一端：空着是个框，点了就成「当前在填的那一端」（粗边 + 主色）。
 *
 * 里面有人时带头像和名字，没人时只剩「① 其一 / ② 其二」的灰字 ——
 * 这两种状态必须一眼能分开，否则「还没选」会和「选了个没名字的人」混在一起。
 */
@Composable
private fun SlotBox(
    index: Int,
    oc: Oc?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
) {
    val shape = MaterialTheme.shapes.small
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                if (oc != null) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(
                width = if (active) 2.dp else 1.dp,
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .clickable { onTap() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (oc != null) {
            OcAvatar(oc = oc, size = 22.dp, modifier = Modifier.clip(CircleShape))
            Spacer(Modifier.width(6.dp))
        } else {
            Text(
                if (index == 1) "①" else "②",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            oc?.name?.ifBlank { tr(R.string.ed_untitled) }
                ?: tr(if (index == 1) R.string.rel_first else R.string.rel_second),
            style = MaterialTheme.typography.labelMedium,
            color = if (oc != null) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/* ------------------------------ 画布 ------------------------------ */

@Composable
private fun GraphArea(
    ocs: List<Oc>,
    relations: List<Relation>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    resetTick: Int,
    /** 已保存的构图（归一化 0..1），key = 角色 id */
    savedPositions: Map<String, List<Float>>,
    /** 松手时把当前构图交上去，归一化后存（VM 侧按 id 合并） */
    onPositions: (Map<String, List<Float>>) -> Unit,
    /** 「重排」：只清当前企划的构图 */
    onResetPositions: () -> Unit,
    /** 换企划等于换一张图，用它触发内存坐标清空 */
    sessionKey: String,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // 用户拖过的位置；没有记录就用算法算的
    val userPos = remember { mutableStateMapOf<String, Offset>() }
    /*
     * 换企划 = 换一张图。
     *
     * `userPos` 里存的是**像素**，是上一张图的画布上量出来的；换了企划还留着，
     * 遇上不同尺寸或不同节点集合就会让画面上多出几个"飘在别处"的点。
     * 清掉之后，新图要么走 `savedPositions`（摆过的），要么走算法布局。
     */
    LaunchedEffect(sessionKey) { userPos.clear() }

    // Canvas 的 draw lambda 不是 @Composable，主题色必须在这里先取出来
    val primary = MaterialTheme.colorScheme.primary
    val baseLine = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val chipBg = MaterialTheme.colorScheme.surfaceContainerLow

    /*
     * 复用同一个 Paint。
     *
     * Canvas 的 draw lambda 每一帧都会跑 —— 缩放、拖拽、选中节点时那几个
     * animateFloatAsState 的淡入淡出，全都会触发重绘。原来是在 lambda 里
     * `android.graphics.Paint()`，等于每帧、每一条关系都新建一个 Java 对象
     * 再 measureText 一次。关系多的时候这就是纯 GC 压力。
     *
     * 属性（color / textSize / alpha）每次画之前重设，对象只建一次。
     */
    val labelPaint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }

    /*
     * 箭头的 Path 只建一个，画之前 reset。
     *
     * Path 在 Compose 里背后是 Skia 的 native 对象：每 new 一个都要向
     * native 堆申请内存、再由 GC 释放。Canvas 的 draw lambda 每次缩放、
     * 拖动、选中动画都会重跑，如果每条边都在里面 new Path，就是每帧
     * 几十上百次 native 分配 —— 这也是采样里 __memset 和 GC 那些样本的
     * 一部分来源。
     */
    val arrowPath = remember { Path() }

    /*
     * 邻接表：判断「某个节点是否与选中节点相连」不必每次都遍历全部关系。
     *
     * 原来每个节点每帧都要 relations.any { ... } 全扫一遍 —— 那是
     * O(节点 × 关系)，且每次重组重算。建一次表之后是 O(1) 查找。
     */
    val neighbors = remember(relations) {
        val m = HashMap<String, MutableSet<String>>()
        relations.forEach { r ->
            m.getOrPut(r.fromId) { mutableSetOf() }.add(r.toId)
            m.getOrPut(r.toId) { mutableSetOf() }.add(r.fromId)
        }
        m
    }

    /*
     * 「重排」按钮：清掉内存里的拖拽位置**和**存下来的构图。
     *
     * resetTick 初值是 0，首次组合也会跑这个 effect —— 所以必须判 > 0。
     * 少了这个判断，就成了「一进页面把用户存好的构图清空」，比不保存还糟。
     */
    LaunchedEffect(resetTick) {
        if (resetTick > 0) {
            userPos.clear()
            /* 不能交空 map 了 —— 合并语义下空 map 等于「什么都没变」。
               交给 VM 只删当前企划的 key，别的企划的构图留着。 */
            onResetPositions()
        }
    }

    BoxWithConstraints(
        modifier.onGloballyPositioned { onBounds(it.boundsInWindow()) },
    ) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }

        val nodeW = with(density) { NODE_W.toPx() }
        val nodeH = with(density) { NODE_H.toPx() }
        val minGap = nodeW + with(density) { 12.dp.toPx() }

        val idKey = ocs.joinToString { it.id }
        val edgeKey = relations.joinToString { "${it.fromId}>${it.toId}" }
        /*
         * 已经摆好的节点：归一化比例 → 当前画布的像素位置。
         *
         * 有了它，布局就从「整图重排」变成「**只给还没位置的节点找位置**」：
         * 摆好的钉死不动，新节点靠斥力从它们身边挤出去。
         * 「新增角色 / 关系时图不动」的全部实现就在这里。
         */
        val savedKey = savedPositions.entries.joinToString { "${it.key}:${it.value}" }
        val pinned: Map<String, Offset> = remember(savedKey, w, h) {
            if (w <= 0f || h <= 0f) emptyMap()
            else savedPositions.mapNotNull { (id, v) ->
                if (v.size < 2) null else id to Offset(v[0] * w, v[1] * h)
            }.toMap()
        }
        val base = remember(idKey, edgeKey, w, h, pinned) {
            if (w <= 0f || h <= 0f) emptyMap()
            /*
             * 快速路径：每个节点都已经有位置，就不必再跑那 160 轮迭代。
             *
             * 这不是小优化 —— 松手存盘、切页面回来、改个筛选，都会走到这里；
             * 而「所有点都被钉住」时算法跑完的结果**就是** pinned 本身。
             * 20 个点是 160 × 190 次距离计算，白白占主线程。
             */
            else if (ocs.all { pinned.containsKey(it.id) }) pinned
            else forceLayout(
                ids = ocs.map { it.id },
                edges = relations.map { it.fromId to it.toId },
                width = w,
                height = h,
                minGap = minGap,
                pinned = pinned,
            )
        }

        /*
         * 把当前构图存下来（归一化 0..1）。
         *
         * 存的是**全部节点**，不只是被拖的那一个：算法算出来的位置同样值得固化。
         * 否则「摆好 A，再新建 B」时 B 的斥力会把 A 推走，用户只能说「我摆好了它又乱了」。
         */
        fun commitPositions() {
            if (w <= 0f || h <= 0f) return
            val enc = HashMap<String, List<Float>>(ocs.size)
            ocs.forEach { oc ->
                val p = userPos[oc.id] ?: base[oc.id] ?: return@forEach
                enc[oc.id] = listOf(
                    (p.x / w).coerceIn(0f, 1f),
                    (p.y / h).coerceIn(0f, 1f),
                )
            }
            onPositions(enc)
        }

        val transformState = rememberTransformableState { zoom, panChange, _ ->
            scale = (scale * zoom).coerceIn(0.55f, 2.4f)
            pan += panChange
        }

        Box(
            Modifier
                .fillMaxSize()
                .transformable(transformState)
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = pan.x,
                    translationY = pan.y,
                )
        ) {
            /* ---------------- 连线 ---------------- */
            Canvas(Modifier.fillMaxSize()) {
                val nodeR = with(density) { 26.dp.toPx() }
                val textPx = with(density) { 10.sp.toPx() }
                val padX = with(density) { 7.dp.toPx() }
                val padY = with(density) { 3.dp.toPx() }
                val arrow = with(density) { 7.dp.toPx() }

                relations.forEach { rel ->
                    val a = base[rel.fromId] ?: return@forEach
                    val b = base[rel.toId] ?: return@forEach
                    val pa = userPos[rel.fromId] ?: a
                    val pb = userPos[rel.toId] ?: b

                    /*
                     * 坐标全部拆成 float 局部变量。
                     *
                     * Offset 是 value class，正常会被内联成几条指令；但在
                     * debug 构建下主线程大量走 ART 解释器，每次 .x / .y /
                     * plus / minus 都是一次真实的方法调用。采样显示
                     * Offset.getX-impl + getY-impl + OffsetKt.Offset +
                     * constructor-impl 合计超过主线程的 3%。
                     *
                     * 这里每条边每帧至少做十几次 Offset 运算，关系一多就是
                     * 每帧上千次解释调用。改成 float 之后，只有交给
                     * drawLine/drawRoundRect 的两处才构造 Offset。
                     */
                    val ax = pa.x
                    val ay = pa.y
                    val bx = pb.x
                    val by = pb.y

                    val touching = selectedId == null ||
                        selectedId == rel.fromId || selectedId == rel.toId
                    val alpha = if (touching) 1f else 0.16f
                    val color = if (selectedId != null && touching) primary else baseLine

                    drawLine(
                        color = color.copy(alpha = alpha * 0.85f),
                        start = Offset(ax, ay),
                        end = Offset(bx, by),
                        strokeWidth = (1f + rel.intensity * 0.7f),
                    )

                    // 箭头落在靠近 to 的一侧，让「谁指向谁」看得出来
                    val dx = bx - ax
                    val dy = by - ay
                    val len = sqrt(dx * dx + dy * dy)
                    if (len > 1f) {
                        val ux = dx / len
                        val uy = dy / len
                        val tipX = bx - ux * (nodeR + 8f)
                        val tipY = by - uy * (nodeR + 8f)
                        /*
                         * 复用同一个 Path 并 reset。
                         *
                         * Path 背后是 native 对象，每帧每条边 new 一个
                         * 就是在不停地向 native 堆申请 8 个点、再交给 GC。
                         * reset 只清空路径数据，不重新申请内存。
                         */
                        arrowPath.reset()
                        arrowPath.moveTo(tipX, tipY)
                        arrowPath.lineTo(
                            tipX - ux * arrow - uy * arrow * 0.55f,
                            tipY - uy * arrow + ux * arrow * 0.55f,
                        )
                        arrowPath.lineTo(
                            tipX - ux * arrow + uy * arrow * 0.55f,
                            tipY - uy * arrow - ux * arrow * 0.55f,
                        )
                        arrowPath.close()
                        drawPath(arrowPath, color.copy(alpha = alpha))
                    }

                    // 关系名挂在中点，垫一个胶囊底色，压在线上也读得清
                    if (rel.type.isNotBlank()) {
                        val midX = (ax + bx) / 2f
                        val midY = (ay + by) / 2f
                        // 复用外部那个 Paint，只改属性，不 new
                        labelPaint.color = labelColor
                        labelPaint.textSize = textPx
                        labelPaint.alpha = (alpha * 255).toInt()
                        val tw = labelPaint.measureText(rel.type)
                        val bw = tw + padX * 2
                        val bh = textPx + padY * 2
                        drawRoundRect(
                            color = chipBg.copy(alpha = if (touching) 0.95f else 0.5f),
                            topLeft = Offset(midX - bw / 2, midY - bh / 2),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(bh / 2),
                        )
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(rel.type, midX, midY + textPx * 0.36f, labelPaint)
                        }
                    }
                }
            }

            /* ---------------- 节点 ---------------- */
            ocs.forEach { oc ->
                val p = userPos[oc.id] ?: base[oc.id] ?: Offset(w / 2f, h / 2f)
                val isSel = selectedId == oc.id
                // 邻接表 O(1) 查找，不再每帧遍历全部关系
                val related = selectedId != null &&
                    neighbors[selectedId]?.contains(oc.id) == true
                val dim = selectedId != null && !isSel && !related
                val alpha by animateFloatAsState(if (dim) 0.3f else 1f, label = "nodeAlpha")

                Column(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (p.x - nodeW / 2f).roundToInt(),
                                (p.y - nodeH / 2f).roundToInt(),
                            )
                        }
                        .width(NODE_W)
                        .graphicsLayer(alpha = alpha)
                        .pointerInput(oc.id) {
                            detectDragGestures(
                                /*
                                 * 松手才存。
                                 *
                                 * 拖动过程中每帧写一次数据库既慢又没必要；而且「拖到一半被
                                 * 存下来」在进程被杀之后就是半张图 —— 用户下次进来会看到一个
                                 * 他自己都没摆过的构图。
                                 */
                                onDragEnd = { commitPositions() },
                            ) { change, delta ->
                                change.consume()
                                /*
                                 * delta 是**屏幕像素**，而 userPos 存的是**世界坐标**。
                                 *
                                 * 父 Box 施加了 graphicsLayer(scale) —— 放大 2 倍时手指
                                 * 走 100px，节点只该走 50 世界 px。原来直接 `+ delta`，
                                 * 一缩放拖动就"飞出去"，手感完全不对，看起来像没反应或者
                                 * 一下跳老远。除以 scale 之后，任何缩放级别下节点都跟手。
                                 */
                                val step = if (scale > 0f) delta / scale else delta
                                userPos[oc.id] = (userPos[oc.id] ?: base[oc.id] ?: p) + step
                            }
                        }
                        .clickable { onSelect(oc.id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OcAvatar(
                        oc = oc,
                        size = if (isSel) 56.dp else 48.dp,
                        ring = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = oc.name.ifBlank { tr(R.string.ed_untitled) },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSel) primary else MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = oc.role,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        fontSize = 9.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/* ---------------------------- 底部关系面板 ---------------------------- */

@Composable
private fun RelationPanel(
    relations: List<Relation>,
    ocById: Map<String, Oc>,
    selectedName: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (selectedName != null) tr(R.string.rel_scope_one, selectedName.ifBlank { tr(R.string.ed_untitled) }, relations.size)
                    else tr(R.string.rel_scope_all, relations.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ExpandLess,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                if (relations.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().height(96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tr(R.string.rel_scope_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(relations, key = { it.id }) { rel ->
                            RelationRow(
                                rel = rel,
                                from = ocById[rel.fromId],
                                to = ocById[rel.toId],
                                onClick = { onOpen(rel.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RelationRow(rel: Relation, from: Oc?, to: Oc?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (from != null) OcAvatar(from, size = 28.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    "${from?.name?.ifBlank { "?" } ?: "?"} → ${to?.name?.ifBlank { "?" } ?: "?"}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(rel.type)
                        if (rel.note.isNotBlank()) append(" · ").append(rel.note)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(5) { i ->
                    Box(
                        Modifier
                            .size(5.dp)
                            .background(
                                if (i < rel.intensity) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                CircleShape,
                            )
                    )
                }
            }
        }
    }
}

/* ---------------------------- 布局算法 ---------------------------- */

/**
 * 力导向 + 碰撞分离。
 *
 * 上一版只有斥力和引力，人一多就叠在一起 —— 因为公式允许两个点重合。
 * 这一版每轮迭代末尾强制把距离小于 minGap 的点推开，保证每个头像都看得见。
 *
 * 迭代 160 次：再加次数肉眼看不出来，但角色多时会在主线程上卡一下。
 */
private fun forceLayout(
    ids: List<String>,
    edges: List<Pair<String, String>>,
    width: Float,
    height: Float,
    minGap: Float,
    /**
     * 已经摆好的节点。给了位置的**一步都不动**，只当障碍物。
     *
     * 这是「用户摆好的构图不该被算法改掉」的实现。以前每次增删节点都整图重算，
     * 摆了两小时的关系图在新建一个角色后散架 —— 算法永远比人手更"合理"，
     * 但用户要的是他摆的那张。
     */
    pinned: Map<String, Offset> = emptyMap(),
    iterations: Int = 160,
): Map<String, Offset> {
    if (ids.isEmpty() || width <= 0f || height <= 0f) return emptyMap()
    val cx = width / 2f
    val cy = height / 2f
    val rnd = Random(0x5EED)
    val pad = minGap / 2f
    val pos = HashMap<String, Offset>(ids.size)
    ids.forEachIndexed { i, id ->
        /* 有固定位置就用它（也要夹进画布，否则窄屏上恢复出来的图会跑到屏幕外） */
        pos[id] = pinned[id]?.let { p ->
            Offset(p.x.coerceIn(pad, width - pad), p.y.coerceIn(pad, height - pad))
        } ?: run {
            val angle = (2.0 * Math.PI * i / ids.size).toFloat()
            val r = minOf(width, height) * 0.33f
            Offset(
                (cx + r * cos(angle) + rnd.nextFloat() * 10f - 5f).coerceIn(pad, width - pad),
                (cy + r * sin(angle) + rnd.nextFloat() * 10f - 5f).coerceIn(pad, height - pad),
            )
        }
    }

    val k = minOf(width, height) * 0.42f

    repeat(iterations) { iter ->
        val temp = (1f - iter.toFloat() / iterations) * (minOf(width, height) * 0.05f) + 0.4f
        val disp = HashMap<String, Offset>(ids.size)
        ids.forEach { disp[it] = Offset.Zero }

        // 斥力
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val a = ids[i]
                val b = ids[j]
                val pa = pos.getValue(a)
                val pb = pos.getValue(b)
                var d = pa - pb
                var dist = sqrt(d.x * d.x + d.y * d.y)
                if (dist < 0.01f) {
                    d = Offset(rnd.nextFloat() - 0.5f, rnd.nextFloat() - 0.5f)
                    dist = 1f
                }
                val f = (k * k) / dist
                val ux = d.x / dist
                val uy = d.y / dist
                disp[a] = disp.getValue(a) + Offset(ux * f, uy * f)
                disp[b] = disp.getValue(b) - Offset(ux * f, uy * f)
            }
        }

        // 引力（沿边）
        edges.forEach { (a, b) ->
            val pa = pos[a] ?: return@forEach
            val pb = pos[b] ?: return@forEach
            val d = pa - pb
            val dist = sqrt(d.x * d.x + d.y * d.y).coerceAtLeast(0.01f)
            val f = (dist * dist) / k * 0.055f
            val ux = d.x / dist
            val uy = d.y / dist
            disp[a] = (disp[a] ?: Offset.Zero) - Offset(ux * f, uy * f)
            disp[b] = (disp[b] ?: Offset.Zero) + Offset(ux * f, uy * f)
        }

        // 向心 + 落位
        ids.forEach { id ->
            /*
             * 固定节点跳过落位。
             *
             * 它仍然参与上面的斥力和引力（对别的点来说是障碍物），但自己不移动。
             * 少了这一句，钉住的点会在第一次迭代就被推走半格 ——「不动」就成了
             * 「几乎不动」，用户一眼能看出图在偷偷抖。
             */
            if (pinned.containsKey(id)) return@forEach
            val p = pos.getValue(id)
            val d = disp.getValue(id)
            val toCenter = Offset(cx - p.x, cy - p.y) * 0.012f
            var step = d * 0.016f + toCenter
            val len = sqrt(step.x * step.x + step.y * step.y)
            if (len > temp) step = step * (temp / len)
            pos[id] = Offset(
                (p.x + step.x).coerceIn(pad, width - pad),
                (p.y + step.y).coerceIn(pad, height - pad),
            )
        }

        // 碰撞分离：这一步才是「人多也不重叠」的关键
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val a = ids[i]
                val b = ids[j]
                val pa = pos.getValue(a)
                val pb = pos.getValue(b)
                val d = pa - pb
                val dist = sqrt(d.x * d.x + d.y * d.y)
                if (dist > 0.01f && dist < minGap) {
                    val fixedA = pinned.containsKey(a)
                    val fixedB = pinned.containsKey(b)
                    /*
                     * 两边都被固定：不推。
                     *
                     * 这是用户自己把两个节点摆重叠了 —— 可能是故意的（表示同一个人的
                     * 两面），也可能只是懒得挪。算法没有资格替他改。
                     */
                    if (fixedA && fixedB) continue
                    val push = minGap - dist
                    val ux = d.x / dist
                    val uy = d.y / dist
                    /* 一方钉死时，整段位移全给另一方，否则各让一半 */
                    if (!fixedA) {
                        val give = if (fixedB) push else push / 2f
                        pos[a] = Offset(
                            (pa.x + ux * give).coerceIn(pad, width - pad),
                            (pa.y + uy * give).coerceIn(pad, height - pad),
                        )
                    }
                    if (!fixedB) {
                        val give = if (fixedA) push else push / 2f
                        pos[b] = Offset(
                            (pb.x - ux * give).coerceIn(pad, width - pad),
                            (pb.y - uy * give).coerceIn(pad, height - pad),
                        )
                    }
                }
            }
        }
    }
    return pos
}

/**
 * 把一张 Bitmap 写进相册。
 *
 * Android 10 起走 MediaStore 的 `RELATIVE_PATH` + `IS_PENDING`，**不需要任何权限**。
 * 10 以下没有这两个字段，往 `EXTERNAL_CONTENT_URI` 插需要 WRITE_EXTERNAL_STORAGE ——
 * 没申请就失败。
 *
 * 这是有意的取舍：minSdk 是 26，但为两代老系统多要一个存储权限，等于让所有新系统
 * 用户也看那个授权框。宁可老机器上导出失败并提示，也不把权限塞给所有人。
 */
private fun savePng(ctx: android.content.Context, bmp: android.graphics.Bitmap): Boolean {
    val resolver = ctx.contentResolver
    val values = android.content.ContentValues().apply {
        put(
            android.provider.MediaStore.Images.Media.DISPLAY_NAME,
            "relation-${System.currentTimeMillis()}.png",
        )
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/尺素寸心")
            /* 写完之前标记 pending，避免相册里出现一张半截图 */
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(
        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        values,
    ) ?: return false
    val wrote = resolver.openOutputStream(uri)?.use {
        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
    } ?: false
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        values.clear()
        values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    return wrote
}
