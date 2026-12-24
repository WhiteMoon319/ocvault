package com.whitemoon319.ocvault.ui.relation

import androidx.core.graphics.createBitmap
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.AccountTree
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Card
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Surface
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.whitemoon319.ocvault.data.model.DEFAULT_RELATION_GRAPH_VIEW_ID
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationGraphDensity
import com.whitemoon319.ocvault.data.model.relationGraphDensity
import com.whitemoon319.ocvault.data.model.relationNeighborhood
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.defaultRelationColorToken
import com.whitemoon319.ocvault.data.model.defaultRelationLineStyle
import com.whitemoon319.ocvault.data.model.defaultRelationColorToken
import com.whitemoon319.ocvault.data.model.defaultRelationLineStyle
import com.whitemoon319.ocvault.data.model.relationTypeStyle
import com.whitemoon319.ocvault.data.model.relationTypeStyleMap
import com.whitemoon319.ocvault.data.model.RelationGraphViewSet
import com.whitemoon319.ocvault.data.model.activeRelationGraphViewId
import com.whitemoon319.ocvault.data.model.defaultRelationGraphView
import com.whitemoon319.ocvault.data.model.toNamedView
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
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding

/** 节点占位尺寸。布局按它算最小间距，必须和实际渲染一致 */
internal val NODE_W = 88.dp
internal val NODE_H = 96.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelationScreen(
    vm: VaultViewModel,
    onOpen: (String) -> Unit,
    onCreate: (String, String, String) -> Unit,
    /** 从角色页「看关系图」进来时，直接聚焦该角色（局部图） */
    initialFocusId: String? = null,
) {
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val relations by vm.relations.collectAsStateWithLifecycle()
    /* 世界条目自带 linkedOcIds，按世界筛关系网不需要新数据 */
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    /* 时刻筛选要读纪元和事件，才知道某条关系那一刻在不在 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    /* 节点构图存在 Settings 里（跟界面偏好一起同步），这里订阅它 */
    val settings by vm.settings.collectAsStateWithLifecycle()
    /* 专题图是独立的 RelationView 记录；默认视图不写库，仍由 Settings 旧字段生成 */
    val relationViews by vm.relationViews.collectAsStateWithLifecycle()

    val relationViewSet = remember(settings.relationGraphViewSets, settings.relationGraphViews, relationViews, projectId) {
        val records = relationViews.filter { it.projectId == projectId }
        val activeViewId = settings.activeRelationGraphViewId(projectId, records.mapTo(HashSet()) { it.id })
        RelationGraphViewSet(
            activeViewId = activeViewId,
            views = listOf(settings.defaultRelationGraphView(projectId)) + records.map { it.toNamedView() },
        )
    }
    val activeRelationView = relationViewSet.views.firstOrNull { it.id == relationViewSet.activeViewId }
        ?: relationViewSet.views.first()

    var selectedId by remember(projectId) { mutableStateOf<String?>(null) }
    /* 列表模式：大图或窄屏下比画布好读；临时状态，不写进视图配置 */
    var listMode by rememberSaveable(projectId) { mutableStateOf(false) }
    /* 聚焦人物与层数（1/2 层邻居）：角色局部图，临时状态、不写回视图 */
    var focusId by rememberSaveable(projectId) { mutableStateOf(initialFocusId) }
    var focusDepth by rememberSaveable(projectId) { mutableIntStateOf(1) }
    var showFocusPick by remember { mutableStateOf(false) }
    /* 「全部关系」抽屉是否打开。原来是常驻贴底的面板，现在只在点开时才有 */
    var sheetOpen by remember(projectId) { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var newFrom by remember(projectId) { mutableStateOf<String?>(null) }
    var newTo by remember(projectId) { mutableStateOf<String?>(null) }
    var newDirection by remember(projectId) { mutableStateOf(RelationDirection.Directed) }
    var resetTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }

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
    val exportBg = MaterialTheme.colorScheme.background.toArgb()
    val exportFg = MaterialTheme.colorScheme.onSurface.toArgb()
    val exportSub = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    /**
     * 导出 PNG：把视图名与当前筛选摘要画在图上方，并在图下方附一份类型图例
     * （颜色 + 线型 + 类型名），避免导出后忘了哪个颜色代表什么。
     */
    fun exportGraph(title: String, meta: String, legend: List<Triple<String, Int, String>>) {
        val b = graphBounds
        if (b.width <= 0f || b.height <= 0f) return
        val ok = runCatching {
            val w = b.width.toInt().coerceAtLeast(1)
            val h = b.height.toInt().coerceAtLeast(1)
            val dm = ctx.resources.displayMetrics.density
            val headerH = (54f * dm).toInt().coerceAtLeast(1)
            val legendRowH = (22f * dm).toInt()
            val legendH = if (legend.isEmpty()) 0 else (legend.size * legendRowH + (12f * dm).toInt())
            val bmp = createBitmap(w, h + headerH + legendH)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(exportBg)
            val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = exportFg
                textSize = 15f * dm
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            val metaPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = exportSub
                textSize = 12f * dm
            }
            val pad = 14f * dm
            val maxW = (w - pad * 2).coerceAtLeast(1f)
            fun fit(text: String, paint: android.graphics.Paint): String =
                android.text.TextUtils.ellipsize(
                    text, android.text.TextPaint(paint), maxW, android.text.TextUtils.TruncateAt.END,
                ).toString()
            canvas.drawText(fit(title, titlePaint), pad, 22f * dm, titlePaint)
            canvas.drawText(fit(meta, metaPaint), pad, 42f * dm, metaPaint)
            canvas.save()
            canvas.translate(-b.left, -b.top + headerH)
            hostView.draw(canvas)
            canvas.restore()
            /* 图例：每行「短线段（含线型）+ 类型名」 */
            if (legend.isNotEmpty()) {
                var y = (headerH + h + 6f * dm)
                legend.forEach { (name, argb, style) ->
                    val linePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = argb
                        strokeWidth = 3f * dm
                        strokeCap = android.graphics.Paint.Cap.ROUND
                    }
                    val pathEffect = when (style) {
                        "dashed" -> android.graphics.DashPathEffect(floatArrayOf(14f, 9f), 0f)
                        "dotted" -> android.graphics.DashPathEffect(floatArrayOf(2.5f, 7f), 0f)
                        else -> null
                    }
                    if (pathEffect != null) linePaint.pathEffect = pathEffect
                    canvas.drawLine(pad, y, pad + 28f * dm, y, linePaint)
                    canvas.drawText(fit(name, metaPaint), pad + 36f * dm, y + 4f * dm, metaPaint)
                    y += legendRowH
                }
            }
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
    var atStamp by remember(projectId) { mutableStateOf(activeRelationView.atStamp) }
    var showStampPicker by remember { mutableStateOf(false) }
    val shownByTime = remember(relations, atStamp, timeline) {
        val st = atStamp ?: return@remember relations
        relations.filter { TimelineMath.relationActiveAt(timeline.eras, timeline.events, it, st) }
    }

    var worldFilter by remember(projectId) { mutableStateOf(activeRelationView.worldId) }
    /* 三个筛选菜单的展开状态 */
    var worldMenu by remember { mutableStateOf(false) }
    var typeMenu by remember { mutableStateOf(false) }
    var stampMenu by remember { mutableStateOf(false) }
    /* 只列真的关联了角色的世界 —— 选了必然是空图的世界不该占一个 chip */
    val worldOptions = remember(worlds) { worlds.filter { it.linkedOcIds.isNotEmpty() } }
    val shownByWorld = remember(shownByTime, worldFilter, worldOptions) {
        val w = worldFilter ?: return@remember shownByTime
        val ids = worldOptions.firstOrNull { it.id == w }?.linkedOcIds?.toSet().orEmpty()
        if (ids.isEmpty()) shownByTime
        else shownByTime.filter { it.fromId in ids && it.toId in ids }
    }



    /*
     * 关系类型过滤。
     *
     * 空集 = 全部。多选而不是单选 —— 一段关系常常不止一个类型（宿敌 + 守护），
     * 单选会逼用户在每个类型之间来回切，只是想看「对峙的那几条线」而已。
     */
    val persistedTypeFilter = activeRelationView.typeFilter.toSet()
    val savedRelationPositions = activeRelationView.graphPos.ifEmpty {
        if (activeRelationView.id == DEFAULT_RELATION_GRAPH_VIEW_ID) {
            settings.graphPos
        } else {
            emptyMap()
        }
    }
    var typeFilter by remember(projectId) { mutableStateOf(persistedTypeFilter) }

    /* 设置是异步加载的。企划切换或同步完成后，把独立视图里的筛选带回画布。 */
    LaunchedEffect(projectId, relationViewSet.activeViewId, persistedTypeFilter, activeRelationView.worldId, activeRelationView.atStamp) {
        typeFilter = persistedTypeFilter
        worldFilter = activeRelationView.worldId
        atStamp = activeRelationView.atStamp
    }

    fun setTypeFilter(next: Set<String>) {
        val normalized = next.filter { it.isNotBlank() }.toSet()
        typeFilter = normalized
        vm.updateRelationGraphView(projectId) { it.copy(typeFilter = normalized.toList()) }
    }

    fun setWorldFilter(next: String?) {
        worldFilter = next
        vm.updateRelationGraphView(projectId) { it.copy(worldId = next) }
    }

    fun setAtStamp(next: Stamp?) {
        atStamp = next
        vm.updateRelationGraphView(projectId) { it.copy(atStamp = next) }
    }

    fun selectRelationView(id: String) {
        vm.selectRelationGraphView(projectId, id)
    }

    val shownByType = remember(shownByWorld, typeFilter) {
        if (typeFilter.isEmpty()) {
            shownByWorld
        } else {
            shownByWorld.filter { r -> r.typeList.any { it in typeFilter } }
        }
    }

    /*
     * 角色局部图：聚焦某人后只保留他一/两层邻居内的边与节点。
     * 邻接在已经过世界 / 类型 / 时刻筛选的图上算 —— 两组条件叠加，不互相清掉。
     */
    val focusScope = remember(shownByType, focusId, focusDepth) {
        val id = focusId?.takeIf { it.isNotBlank() } ?: return@remember emptySet()
        relationNeighborhood(shownByType, id, focusDepth)
    }
    val scopedRelations = remember(shownByType, focusScope) {
        if (focusScope.isEmpty()) shownByType
        else shownByType.filter { it.fromId in focusScope && it.toId in focusScope }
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
    /*
     * 选了时刻，节点也要变成那一刻的样子。
     *
     * 线其实一直是按时刻过滤的（relationActiveAt），但节点用的是「现在」的
     * 形态 —— 于是看 618 年的关系网，人的身份显示的是今天那个。角色页的
     * 时刻模式早就会 applyOverrides，这里一直漏着。
     *
     * 时刻为 null 时完全不碰 ocs：正常浏览不该多做一遍覆盖展开。
     */
    val posedOcs = remember(ocs, atStamp, timeline) { TimelineMath.castAt(ocs, timeline, atStamp) }
    val graphOcs = remember(posedOcs, scopedRelations, anyFilter, focusScope) {
        if (!anyFilter && focusScope.isEmpty()) {
            posedOcs
        } else {
            val keep = HashSet<String>()
            if (focusScope.isNotEmpty()) keep.addAll(focusScope)
            scopedRelations.forEach {
                keep.add(it.fromId)
                keep.add(it.toId)
            }
            posedOcs.filter { it.id in keep }
        }
    }
    /* 规模降级档位：边标签、提示语和列表切换都看它 */
    val density = remember(graphOcs.size, scopedRelations.size) {
        relationGraphDensity(graphOcs.size, scopedRelations.size)
    }
    /* 类型 → 样式（按企划覆盖 + 内置默认），画布与图例共用 */
    val typeStyles = remember(settings.relationTypeStyles, projectId, relations) {
        settings.relationTypeStyleMap(projectId, relations.flatMap { it.typeList })
    }

    /* 用变换后的：关系列表里的名字、定位也该是那一刻的 */
    val selectedOc = graphOcs.firstOrNull { it.id == selectedId }
    val shown = remember(scopedRelations, selectedOc?.id) {
        val id = selectedOc?.id
        if (id == null) scopedRelations else scopedRelations.filter { it.fromId == id || it.toId == id }
    }
    LaunchedEffect(selectedId, selectedOc?.id) {
        if (selectedId != null && selectedOc == null) {
            selectedId = null
            sheetOpen = false
        }
    }
    /* 聚焦的人被删掉或换了企划：自动松开聚焦，别停在一张空图上 */
    LaunchedEffect(focusId, ocs) {
        if (focusId != null && ocs.none { it.id == focusId }) focusId = null
    }
    val ocById = remember(posedOcs) { posedOcs.associateBy { it.id } }

    /* 导出图例：当前筛选结果里出现过的类型 → 颜色与线型（深浅由主题决定） */
    val isDarkTheme = com.whitemoon319.ocvault.ui.theme.LocalDarkTheme.current
    val exportLegend = remember(typeStyles, scopedRelations, isDarkTheme) {
        scopedRelations.flatMap { it.typeList }.filter { it.isNotBlank() }.distinct().map { type ->
            val style = typeStyles[type]
            val token = style?.colorToken?.takeIf { it.isNotBlank() }
                ?: com.whitemoon319.ocvault.data.model.defaultRelationColorToken(type)
            val line = style?.lineStyle?.takeIf { it.isNotBlank() }
                ?: com.whitemoon319.ocvault.data.model.defaultRelationLineStyle(type)
            Triple(type, relationTokenColor(token, isDarkTheme).toArgb(), line)
        }
    }
    val exportTitle = activeRelationView.name.ifBlank { tr(R.string.rel_view_default) } +
        " · " + tr(R.string.rel_export_counts, graphOcs.size, shown.size)
    val exportMeta = run {
        val parts = ArrayList<String>()
        if (typeFilter.isNotEmpty()) parts += typeFilter.joinToString("、")
        worldFilter?.let { id ->
            worldOptions.firstOrNull { it.id == id }?.title?.takeIf { it.isNotBlank() }?.let { parts += it }
        }
        atStamp?.let { st -> parts += stampText(timeline.eras, st) }
        focusId?.let { id ->
            val name = ocById[id]?.name?.ifBlank { tr(R.string.ed_untitled) } ?: id
            parts += tr(R.string.rel_focus_on, name) + " · " +
                tr(if (focusDepth == 1) R.string.rel_focus_depth_1 else R.string.rel_focus_depth_2)
        }
        if (parts.isEmpty()) tr(R.string.rel_export_no_filter) else parts.joinToString("  ·  ")
    }

    /* 悬浮底栏压在内容上的高度；触发胶囊和抽屉都要让开它 */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current

    /* 点了图中某个角色 → 直接把他相关的关系摊开，不用再点一次按钮 */
    LaunchedEffect(selectedOc?.id) {
        if (selectedOc != null) sheetOpen = true
    }

    /*
     * 外层再包一个 Box：抽屉和触发胶囊要盖在 Scaffold 的内容之上，
     * 而 Scaffold 的 content 槽里塞不下「浮在它自己外面」的东西。
     */
    Box(Modifier.fillMaxSize()) {
    /*
     * 悬浮底栏压在内容上的高度。
     *
     * 它要交给 Scaffold 的 contentWindowInsets：FAB 的位置是按「内容区底部」
     * 算的，content 不让位，FAB 就会贴到屏幕底、直接压在胶囊上（盖住右侧
     * 两个图标）。content 自己**不消费**这个 bottom —— 列表要一路铺到屏幕底，
     * 玻璃才有东西可透。
     */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current
    val barInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        barInset.roundToPx()
    }

        Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, barInsetPx),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = tr(R.string.rel_title),
                subtitle = when {
                    selectedOc != null -> tr(R.string.rel_selected, selectedOc.name.ifBlank { tr(R.string.ed_untitled) })
                    relations.isEmpty() -> tr(R.string.rel_empty)
                    else -> tr(R.string.rel_stats, ocs.size, relations.size)
                },
                actions = {
                    IconButton(onClick = { listMode = !listMode }) {
                        Icon(
                            if (listMode) Icons.Outlined.AccountTree else Icons.Outlined.ViewList,
                            contentDescription = tr(if (listMode) R.string.rel_show_graph else R.string.rel_show_list),
                        )
                    }
                    IconButton(onClick = { exportGraph(exportTitle, exportMeta, exportLegend) }) {
                        Icon(Icons.Outlined.Save, contentDescription = tr(R.string.rel_export))
                    }
                    IconButton(onClick = { resetTick++ }) {
                        Icon(Icons.Outlined.CenterFocusStrong, contentDescription = tr(R.string.rel_relayout))
                    }
                },
            )
        },
        floatingActionButton = {
            /*
             * 右下角一列：上面是「尽数交谊」，下面是「连之」。
             *
             * 原来「尽数交谊」是页面底部一块贴底的面板 —— 它和悬浮底栏上下
             * 相接，两块毛玻璃挤成一条，看着像同一个控件被切成两半。
             *
             * 挪进 FAB 槽而不是自己 align 到 BottomStart，是为了**底边对齐**：
             * FAB 槽的位置由 Scaffold 统一算（含 16dp 边距），手写 padding
             * 永远差那么几像素，两颗胶囊就会一高一低，看着就不齐。
             */
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (ocs.isNotEmpty()) {
                    RelationScopeButton(
                        relations = shown,
                        selectedName = selectedOc?.name,
                        onClick = { sheetOpen = true },
                    )
                }
                if (ocs.size >= 2) {
                    OcExtendedFab(
                        onClick = { showCreate = true },
                        icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        text = { Text(tr(R.string.rel_link), style = MaterialTheme.typography.titleSmall) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(
                    start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                    top = pad.calculateTopPadding(),
                    end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                )
                .fillMaxSize(),
        ) {
            if (ocs.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(64.dp))
                        Text(tr(R.string.rel_no_oc), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Spacing.tight))
                        Text(
                            tr(R.string.rel_need_two),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                /*
                 * 筛选条：一个按钮 = 一个维度，点开是下拉菜单。
                 *
                 * 原来是三排横向滚动的 chip（世界 / 类型 / 时刻），三个问题：
                 *   - 垂直吃掉约 150dp，关系图被挤得很小；
                 *   - chip 行是 horizontalScroll，值一多最后一个就被屏幕右缘硬切；
                 *   - 三排等宽并排，看起来像三套并列控件，实际是三个不同维度。
                 *
                 * 现在默认只占一行（约 40dp），选中的值直接写在按钮上，
                 * 不点开也知道当前筛的是什么；菜单是纵向列表，长名字不会被截断。
                 *
                 * 世界和类型是**与**关系（「唐这个国家里的人」∩「宿敌」），
                 * 所以必须是两个独立按钮，不能合成一个多选菜单。
                 *
                 * 加了「聚焦」和「清除」两颗后，窄屏一行放不下 —— 按 UI.md 的规矩
                 * 用 FlowRow 自动换行（硬塞还是会被右缘裁掉）。
                 */
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    /* ── 世界（单选） ── */
                    if (worldOptions.isNotEmpty()) {
                        Box {
                            OcAssistChip(
                                onClick = { worldMenu = true },
                                label = {
                                    val w = worldOptions.firstOrNull { it.id == worldFilter }
                                    Text(
                                        w?.title?.ifBlank { tr(R.string.ed_untitled) }
                                            ?: tr(R.string.rel_world_all),
                                        maxLines = 1,
                                    )
                                },
                                trailingIcon = {
                                    Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                                },
                            )
                            OcDropdownMenu(
                                expanded = worldMenu,
                                onDismissRequest = { worldMenu = false },
                            ) {
                                OcDropdownMenuItem(
                                    text = { Text(tr(R.string.rel_world_all)) },
                                    onClick = {
                                        setWorldFilter(null)
                                        worldMenu = false
                                    },
                                    leadingIcon = if (worldFilter == null) {
                                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    reserveIconSpace = true,
                                )
                                worldOptions.forEach { w ->
                                    OcDropdownMenuItem(
                                        text = {
                                            Text(w.title.ifBlank { tr(R.string.ed_untitled) })
                                        },
                                        onClick = {
                                            setWorldFilter(if (worldFilter == w.id) null else w.id)
                                            worldMenu = false
                                        },
                                        leadingIcon = if (worldFilter == w.id) {
                                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        reserveIconSpace = true,
                                    )
                                }
                            }
                        }
                    }

                    /* ── 类型（多选；菜单不自动关，可以连着点几个） ── */
                    Box {
                        OcAssistChip(
                            onClick = { typeMenu = true },
                            label = {
                                val txt = when {
                                    typeFilter.isEmpty() -> tr(R.string.filter_all)
                                    typeFilter.size == 1 -> typeFilter.first()
                                    else -> tr(R.string.filter_all) + " " + typeFilter.size
                                }
                                Text(txt, maxLines = 1)
                            },
                            trailingIcon = {
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                            },
                        )
                        OcDropdownMenu(
                            expanded = typeMenu,
                            onDismissRequest = { typeMenu = false },
                        ) {
                            OcDropdownMenuItem(
                                text = { Text(tr(R.string.filter_all)) },
                                onClick = {
                                    setTypeFilter(emptySet())
                                    typeMenu = false
                                },
                                leadingIcon = if (typeFilter.isEmpty()) {
                                    { Icon(Icons.Outlined.Check, contentDescription = null) }
                                } else {
                                    null
                                },
                                reserveIconSpace = true,
                            )
                            relationTypeOptions(
                                settings.relTypes,
                                relations.flatMap { it.typeList },
                            ).forEach { t ->
                                OcDropdownMenuItem(
                                    text = { Text(t) },
                                    onClick = {
                                        setTypeFilter(toggleRelationTypeFilter(typeFilter, t))
                                    },
                                    leadingIcon = if (t in typeFilter) {
                                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    reserveIconSpace = true,
                                )
                            }
                        }
                    }

                    /* ── 时刻（全部 / 选时刻） ── */
                    Box {
                        OcAssistChip(
                            onClick = { stampMenu = true },
                            label = {
                                val st = atStamp
                                Text(
                                    if (st == null) {
                                        tr(R.string.rel_at_all)
                                    } else {
                                        stampText(timeline.eras, st)
                                    },
                                    maxLines = 1,
                                )
                            },
                            trailingIcon = {
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null)
                            },
                        )
                        OcDropdownMenu(
                            expanded = stampMenu,
                            onDismissRequest = { stampMenu = false },
                        ) {
                            OcDropdownMenuItem(
                                text = { Text(tr(R.string.rel_at_all)) },
                                onClick = {
                                    setAtStamp(null)
                                    stampMenu = false
                                },
                                leadingIcon = if (atStamp == null) {
                                    { Icon(Icons.Outlined.Check, contentDescription = null) }
                                } else {
                                    null
                                },
                                reserveIconSpace = true,
                            )
                            OcDropdownMenuItem(
                                text = { Text(tr(R.string.rel_at_pick)) },
                                onClick = {
                                    stampMenu = false
                                    showStampPicker = true
                                },
                                reserveIconSpace = true,
                            )
                        }
                    }

                    /* ── 聚焦人物（角色局部图）：点开搜索选人，选中后只留邻居 ── */
                    OcAssistChip(
                        onClick = { showFocusPick = true },
                        label = {
                            val focusOc = focusId?.let { id -> ocById[id] }
                            Text(
                                if (focusOc != null) tr(R.string.rel_focus_on, focusOc.name.ifBlank { tr(R.string.ed_untitled) })
                                else tr(R.string.rel_focus),
                                maxLines = 1,
                            )
                        },
                    )
                    if (focusId != null) {
                        OcAssistChip(
                            onClick = { focusDepth = if (focusDepth == 1) 2 else 1 },
                            label = {
                                Text(
                                    tr(if (focusDepth == 1) R.string.rel_focus_depth_1 else R.string.rel_focus_depth_2),
                                    maxLines = 1,
                                )
                            },
                        )
                    }

                    /* ── 一键清除（有任何筛选时才出现） ── */
                    if (anyFilter || focusId != null) {
                        OcAssistChip(
                            onClick = {
                                setWorldFilter(null)
                                setTypeFilter(emptySet())
                                setAtStamp(null)
                                focusId = null
                            },
                            label = { Text(tr(R.string.filter_clear), maxLines = 1) },
                        )
                    }
                }
                RelationGraphViewControls(
                    views = relationViewSet.views,
                    activeViewId = relationViewSet.activeViewId,
                    onSelect = ::selectRelationView,
                    onCreate = { vm.createRelationGraphView(projectId, it) != null },
                    onRename = { id, name -> vm.renameRelationGraphView(projectId, id, name) },
                    onDuplicate = { vm.duplicateRelationGraphView(projectId, relationViewSet.activeViewId, it) != null },
                    onDelete = { id -> vm.deleteRelationGraphView(projectId, id) },
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
                Spacer(Modifier.height(Spacing.tight))
                RelationLegend(
                    relations = relations,
                    selectedTypes = typeFilter,
                    onToggleType = { type ->
                        setTypeFilter(toggleRelationTypeFilter(typeFilter, type))
                    },
                    typeStyles = typeStyles,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
                Spacer(Modifier.height(Spacing.tight))

                /*
                 * 大图降级提示：超过 100 节点或 300 条边时，图仍能看但已经过密。
                 * 与其让用户对着一张糊图猜，不如直说「切列表或缩小筛选」。
                 */
                if (!listMode && density == RelationGraphDensity.List) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            tr(R.string.rel_dense_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(tr(R.string.rel_show_list), onClick = { listMode = true })
                    }
                }

                /*
                 * 列表模式：与图共用同一份筛选结果（世界/类型/时刻/聚焦都生效）。
                 * 大图、窄屏或只要找一条关系时，列表比画布好读。
                 */
                if (listMode) {
                    if (shown.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(32.dp),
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
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.snug),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            items(shown, key = { it.id }) { rel ->
                                RelationRow(
                                    rel = rel,
                                    from = ocById[rel.fromId],
                                    to = ocById[rel.toId],
                                    onClick = { onOpen(rel.id) },
                                )
                            }
                        }
                    }
                } else if ((anyFilter || focusId != null) && graphOcs.isEmpty()) {
                    /*
                     * 筛选后一个端点都不剩时，别留一块空白 —— 那看起来像卡了。
                     * 说清楚「这是筛出来的」，比让人去猜强。
                     */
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
                    relations = scopedRelations,
                    selectedId = selectedId,
                    onSelect = { selectedId = if (selectedId == it) null else it },
                    resetTick = resetTick,
                    savedPositions = savedRelationPositions,
                    onPositions = { vm.saveRelationGraphPositions(projectId, it) },
                    onResetPositions = {
                        vm.clearRelationGraphPositions(projectId, ocs.map { it.id }.toSet())
                    },
                    sessionKey = "${settings.currentProjectId}:${relationViewSet.activeViewId}",
                    graphDensity = density,
                    typeStyles = typeStyles,
                    onBounds = { graphBounds = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                }
                /*
                 * 「全部关系」不再贴在页面底部 —— 它和悬浮底栏上下相接，
                 * 两块毛玻璃挤成一条，看着像同一个控件被切成了两半。
                 * 现在只留一颗悬浮胶囊，点开才有抽屉（见下面 RelationSheet）。
                 */
            }
        }
        }

        /*
         * 触发胶囊已经挪进 Scaffold 的 FAB 槽（见上），和「连之」竖排对齐。
         * 这里只剩抽屉本身。
         */
        RelationSheet(
            visible = sheetOpen,
            relations = shown,
            ocById = ocById,
            selectedName = selectedOc?.name,
            barInset = barInset,
            onDismiss = { sheetOpen = false },
            onOpen = onOpen,
        )
    }

    if (showStampPicker) {
        StampDialog(
            initial = atStamp,
            eras = timeline.eras,
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showStampPicker = false },
            onConfirm = { st ->
                showStampPicker = false
                setAtStamp(st)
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
        var activeSlot by remember { androidx.compose.runtime.mutableIntStateOf(if (newFrom == null) 1 else 2) }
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
            OcDialog(
                onDismissRequest = {
                    showCreate = false
                    newFrom = null
                    newTo = null
                    newDirection = RelationDirection.Directed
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
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = Spacing.tight).size(16.dp),
                            )
                            SlotBox(
                                index = 2,
                                oc = ocB,
                                active = activeSlot == 2,
                                modifier = Modifier.weight(1f),
                                onTap = { activeSlot = 2 },
                            )
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            tr(R.string.rel_pick_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            tr(R.string.rel_direction),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            listOf(
                                RelationDirection.Directed to R.string.rel_direction_directed,
                                RelationDirection.Mutual to R.string.rel_direction_mutual,
                                RelationDirection.Undirected to R.string.rel_direction_undirected,
                            ).forEach { (direction, label) ->
                                OcFilterChip(
                                    selected = newDirection == direction,
                                    onClick = { newDirection = direction },
                                    label = { Text(tr(label)) },
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.sm))
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr(R.string.rel_search_hint),

                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        Spacer(Modifier.height(Spacing.tight))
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
                                        .padding(horizontal = Spacing.tight, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OcAvatar(oc = oc, size = 28.dp, modifier = Modifier.clip(CircleShape))
                                    Spacer(Modifier.width(Spacing.snug))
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
                                        modifier = Modifier.padding(vertical = Spacing.md),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.rel_create), enabled = pickedA != null && pickedB != null,
                        onClick = {
                            val a = pickedA ?: return@TextButton
                            val b = pickedB ?: return@TextButton
                            showCreate = false
                            vm.createRelation(a, b, newDirection) { id -> onCreate(a, b, id) }
                            newFrom = null
                            newTo = null
                            newDirection = RelationDirection.Directed
                        },)
                },
                dismissButton = {
                    TextButton(tr(R.string.rel_cancel), onClick = {
                        showCreate = false
                        newFrom = null
                        newTo = null
                        newDirection = RelationDirection.Directed
                    })
                },
            )
        }
    }

    /*
     * 聚焦人物：搜索 + 选人。选中后关系图只画他的一层/两层邻居（局部图）；
     * 也可以在这里取消聚焦。搜索同时匹配名字与定位，人多了不用在菜单里翻。
     */
    if (showFocusPick) {
        var focusQuery by remember { mutableStateOf("") }
        val focusMatched = remember(ocs, focusQuery) {
            val q = focusQuery.trim()
            if (q.isEmpty()) ocs else ocs.filter { it.name.contains(q, true) || it.subtitle.contains(q, true) }
        }
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { showFocusPick = false },
                title = { Text(tr(R.string.rel_focus_title)) },
                text = {
                    Column {
                        TextField(
                            value = focusQuery,
                            onValueChange = { focusQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr(R.string.rel_focus_search),
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        if (focusId != null) {
                            TextButton(
                                tr(R.string.rel_focus_all),
                                onClick = {
                                    focusId = null
                                    showFocusPick = false
                                },
                                modifier = Modifier.padding(top = Spacing.tight),
                            )
                        }
                        Spacer(Modifier.height(Spacing.tight))
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(focusMatched, key = { it.id }) { oc ->
                                val picked = oc.id == focusId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.small)
                                        .background(
                                            if (picked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            focusId = oc.id
                                            showFocusPick = false
                                        }
                                        .padding(horizontal = Spacing.tight, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OcAvatar(oc = oc, size = 28.dp, modifier = Modifier.clip(CircleShape))
                                    Spacer(Modifier.width(Spacing.snug))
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
                                    if (picked) {
                                        Icon(
                                            Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                            if (focusMatched.isEmpty()) {
                                item {
                                    Text(
                                        tr(R.string.rel_search_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = Spacing.md),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.label_close), onClick = { showFocusPick = false })
                },
            )
        }
    }
}

