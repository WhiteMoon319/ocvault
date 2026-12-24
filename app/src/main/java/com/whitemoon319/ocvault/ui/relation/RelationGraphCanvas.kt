package com.whitemoon319.ocvault.ui.relation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationGraphDensity
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.graph.drawGraphEdge
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlin.math.roundToInt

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
    onGroup: (Pair<String, String>) -> Unit,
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
    exportState: RelationExportState,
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
    val strokes = remember(relations) { relationStrokes(relations) }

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

    BoxWithConstraints(modifier) {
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

        // 点击导出时才复制当前坐标，不让拖动的每一帧都触发顶栏重组。
        val unit = density.density
        DisposableEffect(exportState, base, unit, nodeH, idKey) {
            exportState.snapshot = {
                ocs.associate { oc ->
                    val node = userPos[oc.id] ?: base.getValue(oc.id)
                    oc.id to avatarCenter(node, nodeH, unit) / unit
                }
            }
            onDispose { exportState.snapshot = null }
        }
        val unnamed = tr(R.string.ed_untitled)
        val captionStyle = MaterialTheme.typography.labelSmall
        val captionBottom = with(density) {
            (SELECTED_RADIUS + 2f) * unit + Spacing.xs.toPx() + 2f * captionStyle.lineHeight.toPx()
        }
        val captionWidths = remember(ocs, unnamed, captionStyle, density) {
            val paint = android.graphics.Paint().apply {
                textSize = with(density) { captionStyle.fontSize.toPx() }
            }
            ocs.associate { oc ->
                val width = maxOf(paint.measureText(oc.name.ifBlank { unnamed }), paint.measureText(oc.role))
                oc.id to (width.coerceAtMost(nodeW) / 2f + 3f * unit)
            }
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
            // Hit regions are in the same transformed coordinate space as the drawn captions.
            val captions = remember(strokes) { mutableListOf<Pair<Rect, Pair<String, String>>>() }
            Canvas(Modifier.fillMaxSize().pointerInput(strokes, onGroup) {
                detectTapGestures { point ->
                    captions.lastOrNull { (bounds, _) -> bounds.contains(point) }?.let { onGroup(it.second) }
                }
            }) {
                captions.clear()
                val textPx = with(density) { 10.sp.toPx() }
                val padX = with(density) { 7.dp.toPx() }
                val padY = with(density) { 3.dp.toPx() }

                strokes.forEach { stroke ->
                    val rel = stroke.relation
                    val pa = userPos[rel.fromId] ?: base[rel.fromId] ?: return@forEach
                    val pb = userPos[rel.toId] ?: base[rel.toId] ?: return@forEach
                    val edge = relationSegment(
                        avatarCenter(pa, nodeH, unit), avatarCenter(pb, nodeH, unit), stroke.shift * unit,
                        (if (selectedId == rel.fromId) SELECTED_RADIUS else AVATAR_RADIUS) * unit,
                        (if (selectedId == rel.toId) SELECTED_RADIUS else AVATAR_RADIUS) * unit,
                        4f * unit,
                        captionWidths[rel.fromId] ?: return@forEach,
                        captionWidths[rel.toId] ?: return@forEach,
                        captionBottom,
                    ) ?: return@forEach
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

                    val arrowSize = minOf(7f * unit, (edge.end - edge.start).getDistance() * 0.3f)
                    drawGraphEdge(
                        start = edge.start,
                        end = edge.end,
                        direction = stroke.direction,
                        arrowPosition = 1f,
                        color = color.copy(alpha = alpha * 0.85f),
                        strokeWidth = (1f + rel.intensity * 0.7f),
                        arrowLength = arrowSize,
                        arrowWidth = arrowSize * 0.54f,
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
                    val label = stroke.label
                    if (showLabel && label.isNotBlank()) {
                        // 复用外部那个 Paint，只改属性，不 new
                        labelPaint.color = labelColor
                        labelPaint.textSize = textPx
                        labelPaint.alpha = (alpha * 255).toInt()
                        val tw = labelPaint.measureText(label)
                        val bw = tw + padX * 2
                        val bh = textPx + padY * 2
                        val (midX, midY) = if (edge.labelFits(bw, bh, unit)) edge.middle
                        else edge.middle + edge.labelSide(bw, bh, unit)
                        stroke.groupKey?.let { key ->
                            val center = Offset(midX, midY)
                            val hit = Size(maxOf(bw, 40.dp.toPx()), maxOf(bh, 36.dp.toPx()))
                            captions += Rect(center - Offset(hit.width / 2, hit.height / 2), hit) to key
                        }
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

            /* ---------------- 节点 ---------------- */
            ocs.forEach { oc ->
                val p = userPos[oc.id] ?: base[oc.id] ?: Offset(w / 2f, h / 2f)
                val isSel = selectedId == oc.id
                // 邻接表 O(1) 查找，不再每帧遍历全部关系
                val related = selectedId != null &&
                    neighbors[selectedId]?.contains(oc.id) == true
                val dim = selectedId != null && !isSel && !related
                val alpha by animateFloatAsState(if (dim) 0.3f else 1f, label = "nodeAlpha")

                val radius = if (isSel) SELECTED_RADIUS else AVATAR_RADIUS
                Column(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (p.x - nodeW / 2f).roundToInt(),
                                (avatarCenter(p, nodeH, unit).y - radius * unit).roundToInt(),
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
                        size = (radius * 2).dp,
                        ring = true,
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        text = oc.name.ifBlank { unnamed },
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
