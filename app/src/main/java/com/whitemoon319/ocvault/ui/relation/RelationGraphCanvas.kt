package com.whitemoon319.ocvault.ui.relation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Surface
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TopAppBar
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
import androidx.compose.ui.draw.shadow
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
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationGraphDensity
import com.whitemoon319.ocvault.data.model.RelationEdgeGroup
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.groupRelationEdges
import com.whitemoon319.ocvault.data.model.parallelEdgeOffset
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
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.graph.GraphEdgeDirection
import com.whitemoon319.ocvault.ui.graph.drawGraphEdge

/*
 * 关系图这块「画布」：节点框（SlotBox）、可拖动缩放的手绘图区（GraphArea）、
 * 右侧的关系面板（RelationPanel）与列表行（RelationRow）。
 *
 * 从 RelationScreen.kt 搬出来的。画布本身是个独立的东西 —— 它需要
 * 「谁、谁跟谁、位置、筛选」这四样入口，不关心页面顶栏长什么样。
 */

/* ------------------------------ 画布 ------------------------------ */

@Composable
internal fun GraphArea(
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
    /** 规模降级：Compact/List 时只给选中节点的边显示标签（见 relationGraphDensity） */
    graphDensity: RelationGraphDensity = RelationGraphDensity.Full,
    /** 关系类型 → 视觉样式（颜色令牌 / 线型）。缺省时退回内置默认。 */
    typeStyles: Map<String, RelationTypeStyle> = emptyMap(),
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
    val isDark = com.whitemoon319.ocvault.ui.theme.LocalDarkTheme.current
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

    /* 同一对端点的多条关系成组：绘制层做平行偏移，最多画三条、其余折叠成 +N */
    val edgeGroups = remember(relations) { groupRelationEdges(relations) }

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

        LaunchedEffect(w, h) { userPos.clear() }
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
                if (v.size < 2 || !v[0].isFinite() || !v[1].isFinite()) null
                else id to Offset(v[0].coerceIn(0f, 1f) * w, v[1].coerceIn(0f, 1f) * h)
            }.toMap()
        }
        /*
         * 聚类引力：同一个标签下的角色互相靠近。
         *
         * 只用**第一个**标签做归属。一个角色挂两个标签时，如果两个组
         * 都拉它，它会被扯在中间，而且两簇都变形 —— 取第一个，规则简单、
         * 用户也能预料（标签顺序是他自己排的）。
         *
         * 为什么不用世界条目：那份数据更准（阵营），但 GraphArea 拿不到
         * worlds。标签是现成的，而且是作者自己打的，效果差不多。
         */
        val tags = remember(ocs) { ocs.map { oc -> oc.tags.firstOrNull { it.isNotBlank() }?.trim() } }
        val base: Map<String, Offset> = when {
            w <= 0f || h <= 0f -> emptyMap()
            ocs.all { pinned.containsKey(it.id) } -> pinned
            else -> {
                var layout by remember(idKey, edgeKey, w, h, pinned, tags, minGap) {
                    mutableStateOf<Map<String, Offset>?>(null)
                }
                LaunchedEffect(idKey, edgeKey, w, h, pinned, tags, minGap) {
                    layout = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val byTag = HashMap<String, MutableList<String>>()
                        ocs.forEachIndexed { i, oc ->
                            tags[i]?.let { byTag.getOrPut(it) { ArrayList() } += oc.id }
                        }
                        val affinity = byTag.values.flatMap { list ->
                            list.flatMapIndexed { i, a -> list.drop(i + 1).map { b -> a to b } }
                        }
                        forceLayout(ocs.map { it.id }, relations.map { it.fromId to it.toId },
                            w, h, minGap, pinned, affinity)
                    }
                }
                layout ?: return@BoxWithConstraints
            }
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

        val transformState = rememberTransformableState { _, zoom, panChange, _ ->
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
                val textPx = with(density) { 10.sp.toPx() }
                val padX = with(density) { 7.dp.toPx() }
                val padY = with(density) { 3.dp.toPx() }

                edgeGroups.forEach { group ->
                    val visible = group.relations.take(RelationEdgeGroup.MAX_PARALLEL)
                    visible.forEachIndexed { index, rel ->
                        val a = base[rel.fromId] ?: return@forEachIndexed
                        val b = base[rel.toId] ?: return@forEachIndexed
                        val pa = userPos[rel.fromId] ?: a
                        val pb = userPos[rel.toId] ?: b

                        /*
                         * 平行边：整条线沿法线方向平移一个步长（2 条 ±半步，3 条 -1/0/+1）。
                         * 端点跟着一起移，箭头仍指向原方向。没有偏移的话，同一对端点的
                         * 多条关系会完全重叠成一条，只看得见最后画的那条。
                         */
                        val dx = pb.x - pa.x
                        val dy = pb.y - pa.y
                        val len = kotlin.math.hypot(dx, dy)
                        val shift = if (visible.size > 1 && len > 0.01f) {
                            parallelEdgeOffset(index, visible.size) * with(density) { 8.dp.toPx() }
                        } else 0f
                        val nx = if (len > 0.01f) -dy / len * shift else 0f
                        val ny = if (len > 0.01f) dx / len * shift else 0f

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
                        val ax = pa.x + nx
                        val ay = pa.y + ny
                        val bx = pb.x + nx
                        val by = pb.y + ny

                        val touching = selectedId == null ||
                            selectedId == rel.fromId || selectedId == rel.toId
                        val alpha = if (touching) 1f else 0.16f
                        val color = if (selectedId != null && touching) {
                            primary
                        } else {
                            relationTypeColor(rel.typeList, isDark, typeStyles)
                        }
                        val lineEffect = relationLineEffect(
                            rel.typeList.firstOrNull { it.isNotBlank() }
                                ?.let { relationLineStyleOf(it, typeStyles) }
                                ?: "solid",
                        )

                        drawGraphEdge(
                            start = Offset(ax, ay),
                            end = Offset(bx, by),
                            direction = when (rel.direction) {
                                RelationDirection.Directed -> GraphEdgeDirection.Forward
                                RelationDirection.Mutual -> GraphEdgeDirection.Mutual
                                RelationDirection.Undirected -> GraphEdgeDirection.None
                            },
                            color = color.copy(alpha = alpha * 0.85f),
                            strokeWidth = (1f + rel.intensity * 0.7f),
                            arrowLength = with(density) { 7.dp.toPx() },
                            arrowWidth = with(density) { 3.8.dp.toPx() },
                            pathEffect = lineEffect,
                        )

                        /*
                         * 关系名挂在中点，垫一个胶囊底色，压在线上也读得清。
                         * 规模降级（Compact / List）时，没选中的边一律不画标签 ——
                         * 几十个胶囊叠在一起，图会变成一团字。
                         *
                         * 同组多条时只给第一条挂标签并把条数并进去（如「朋友 +1」）：
                         * 平行线间距放不下两个胶囊，其余条的完整类型在底部列表里看。
                         */
                        val showLabel = when (graphDensity) {
                            RelationGraphDensity.Full -> true
                            RelationGraphDensity.Compact, RelationGraphDensity.List ->
                                selectedId != null && touching
                        }
                        val label = when {
                            index != 0 -> ""
                            group.relations.size > 1 -> "${rel.type} +${group.relations.size - 1}"
                            else -> rel.type
                        }
                        if (showLabel && label.isNotBlank()) {
                            val midX = (ax + bx) / 2f
                            val midY = (ay + by) / 2f
                            // 复用外部那个 Paint，只改属性，不 new
                            labelPaint.color = labelColor
                            labelPaint.textSize = textPx
                            labelPaint.alpha = (alpha * 255).toInt()
                            val tw = labelPaint.measureText(label)
                            val bw = tw + padX * 2
                            val bh = textPx + padY * 2
                            drawRoundRect(
                                color = chipBg.copy(alpha = if (touching) 0.95f else 0.5f),
                                topLeft = Offset(midX - bw / 2, midY - bh / 2),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(bh / 2),
                            )
                            drawIntoCanvas { canvas ->
                                canvas.nativeCanvas.drawText(label, midX, midY + textPx * 0.36f, labelPaint)
                            }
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
                        .pointerInput(oc.id, base, w, h) {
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
                    Spacer(Modifier.height(Spacing.xs))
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
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
