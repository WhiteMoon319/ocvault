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

/*
 * 关系图这块「画布」：节点框（SlotBox）、可拖动缩放的手绘图区（GraphArea）、
 * 右侧的关系面板（RelationPanel）与列表行（RelationRow）。
 *
 * 从 RelationScreen.kt 搬出来的。画布本身是个独立的东西 —— 它需要
 * 「谁、谁跟谁、位置、筛选」这四样入口，不关心页面顶栏长什么样。
 */

/**
 * 关系的一端：空着是个框，点了就成「当前在填的那一端」（粗边 + 主色）。
 *
 * 里面有人时带头像和名字，没人时只剩「① 其一 / ② 其二」的灰字 ——
 * 这两种状态必须一眼能分开，否则「还没选」会和「选了个没名字的人」混在一起。
 */
@Composable
internal fun SlotBox(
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
            .padding(horizontal = Spacing.sm, vertical = Spacing.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (oc != null) {
            OcAvatar(oc = oc, size = 22.dp, modifier = Modifier.clip(CircleShape))
            Spacer(Modifier.width(Spacing.tight))
        } else {
            Text(
                if (index == 1) "①" else "②",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(Spacing.xs))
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

/* ------------------------- 关系抽屉：触发按钮 + 面板 ------------------------- */

/**
 * 「全部关系 (N)」的触发胶囊。
 *
 * 原来是常驻在页面最底部的贴底面板 —— 它和悬浮底栏上下直接相接，
 * 两块毛玻璃挤成一条，看起来像同一个控件被切成了两半，谁也不像悬浮的。
 *
 * 改成「一颗浮起来的胶囊 + 点开才有抽屉」之后：
 *   · 平时只占一行高度，图区（关系网）完整露出来；
 *   · 真正要看清单时才有面板，而且面板盖在底栏之上、自带圆角与阴影，
 *     层次是「内容 < 胶囊 < 抽屉 < 底栏」里最清楚的一种。
 */
@Composable
internal fun RelationScopeButton(
    relations: List<Relation>,
    selectedName: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = modifier
            .shadow(6.dp, CircleShape)
            .clickable { onClick() },
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.listHorizontal, vertical = Spacing.listItemVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                if (selectedName != null) {
                    tr(R.string.rel_scope_one, selectedName.ifBlank { tr(R.string.ed_untitled) }, relations.size)
                } else {
                    tr(R.string.rel_scope_all, relations.size)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Outlined.ExpandLess,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 从底部升起的「全部关系」抽屉。
 *
 * 底部留 `barInset` 让给悬浮底栏：抽屉自己的底边停在胶囊上沿以上，
 * 于是两块玻璃之间有明确的间隔，不再互相压。
 */
@Composable
internal fun RelationSheet(
    visible: Boolean,
    relations: List<Relation>,
    ocById: Map<String, Oc>,
    selectedName: String?,
    barInset: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                /* 四角圆角：它是一张浮起来的卡片，不是贴底的抽屉 */
                shape = RoundedCornerShape(Radius.card),
                tonalElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    /* 整张卡片停在胶囊上方 —— 白色底面不能铺到屏幕底，
                       否则底栏会像一张贴纸粘在抽屉下沿 */
                    .padding(start = Spacing.md, end = Spacing.md, bottom = barInset)
                    .shadow(16.dp, RoundedCornerShape(Radius.card)),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth(),
                ) {
                    /* 抓手：告诉用户这块能往下拖/关 */
                    Box(
                        Modifier
                            .padding(top = Spacing.snug)
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.xl, end = Spacing.sm, top = Spacing.snug, bottom = Spacing.tight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (selectedName != null) {
                                tr(R.string.rel_scope_one, selectedName.ifBlank { tr(R.string.ed_untitled) }, relations.size)
                            } else {
                                tr(R.string.rel_scope_all, relations.size)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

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
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                            contentPadding = PaddingValues(
                                start = Spacing.lg,
                                end = Spacing.lg,
                                bottom = Spacing.lg,
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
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
}

@Composable
internal fun RelationRow(rel: Relation, from: Oc?, to: Oc?, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(Spacing.snug),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (from != null) OcAvatar(from, size = 28.dp)
            Column(Modifier.weight(1f).padding(horizontal = Spacing.snug)) {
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
