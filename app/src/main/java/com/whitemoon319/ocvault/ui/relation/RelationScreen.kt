package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.ui.VaultViewModel
import kotlin.math.sqrt
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelationScreen(
    vm: VaultViewModel,
    onOpen: (String) -> Unit,
    onCreate: (String, String, String) -> Unit,
) {
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val relations by vm.relations.collectAsStateWithLifecycle()

    var newFrom by remember { mutableStateOf<String?>(null) }
    var newTo by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("关系", style = MaterialTheme.typography.headlineMedium)
                        if (relations.isNotEmpty()) {
                            Text(
                                "${relations.size} 条连线",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
                    text = { Text("连线") },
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
                        Text("还没有角色", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "关系图需要至少两个人。先去「档案」建两个。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                GraphCanvas(
                    ocs = ocs,
                    relations = relations,
                    modifier = Modifier.fillMaxWidth().weight(0.52f),
                    onNodeTap = { ocId ->
                        // 点人 = 看他所有关系里最早的那条（没有就什么都不做）
                        relations.firstOrNull { it.fromId == ocId || it.toId == ocId }
                            ?.let { onOpen(it.id) }
                    },
                )

                Spacer(Modifier.height(4.dp))

                if (relations.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(0.4f), contentAlignment = Alignment.TopCenter) {
                        Text(
                            "点右下角「连线」，把两个人接起来。\n关系是双向的，可以分别写他怎么看她、她怎么看他。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(0.48f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 16.dp, end = 16.dp, bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(relations, key = { it.id }) { rel ->
                            RelationCard(
                                rel = rel,
                                fromName = ocs.firstOrNull { it.id == rel.fromId }?.name.orEmpty(),
                                toName = ocs.firstOrNull { it.id == rel.toId }?.name.orEmpty(),
                                onClick = { onOpen(rel.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        val pickedA = newFrom
        val pickedB = newTo
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("和谁有关？") },
            text = {
                Column {
                    Text("第一个", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Column {
                        ocs.forEach { oc ->
                            TextButton(onClick = { newFrom = oc.id }) {
                                Text(
                                    oc.name.ifBlank { "未命名" } + if (pickedA == oc.id) "  ←" else "",
                                    color = if (pickedA == oc.id) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("第二个", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(4.dp))
                    Column {
                        ocs.filter { it.id != pickedA }.forEach { oc ->
                            TextButton(onClick = { newTo = oc.id }) {
                                Text(
                                    oc.name.ifBlank { "未命名" } + if (pickedB == oc.id) "  ←" else "",
                                    color = if (pickedB == oc.id) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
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
                        showCreate = false
                        val a = pickedA ?: return@TextButton
                        val b = pickedB ?: return@TextButton
                        vm.createRelation(a, b) { id -> onCreate(a, b, id) }
                        newFrom = null
                        newTo = null
                    },
                ) { Text("建立") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreate = false
                    newFrom = null
                    newTo = null
                }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun RelationCard(
    rel: Relation,
    fromName: String,
    toName: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${fromName.ifBlank { "?" }} → ${toName.ifBlank { "?" }}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    rel.type + if (rel.note.isNotBlank()) " · ${rel.note}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 强度用小圆点表示，比数字直观
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(5) { i ->
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(
                                if (i < rel.intensity) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                                CircleShape,
                            )
                    )
                }
            }
        }
    }
}

/**
 * 力导向图。
 *
 * 不用第三方图库（GraphView 之类）的原因：那些库要么只画有向图、要么
 * 不支持「点人名跳转」，而这里一共就几十个节点，一百行迭代足够。
 *
 * 迭代次数固定 240 次、在 remember 里算一次，滑动时不再重算 —— 移动端
 * 每帧跑物理模拟会掉帧，而静态图完全够看。
 */
@Composable
private fun GraphCanvas(
    ocs: List<Oc>,
    relations: List<Relation>,
    modifier: Modifier = Modifier,
    onNodeTap: (String) -> Unit,
) {
    val density = LocalDensity.current
    val nameColor = MaterialTheme.colorScheme.onBackground.toArgb()
    val lineColor = MaterialTheme.colorScheme.outline
    val bg = MaterialTheme.colorScheme.surfaceVariant

    BoxWithConstraints(modifier) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }

        val nodeKey = ocs.joinToString { it.id + it.colorArgb }
        val edgeKey = relations.joinToString { "${it.fromId}>${it.toId}${it.type}${it.intensity}" }

        val positions = remember(nodeKey, edgeKey, w, h) {
            forceLayout(
                nodes = ocs.map { it.id },
                edges = relations.map { it.fromId to it.toId },
                width = w,
                height = h,
            )
        }

        val radius = with(density) { 15.dp.toPx() }
        val textSize = with(density) { 11.sp.toPx() }
        val textGap = with(density) { 13.dp.toPx() }

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(nodeKey, positions) {
                    detectTapGestures { tap ->
                        val hit = ocs.firstOrNull { oc ->
                            val p = positions[oc.id] ?: return@firstOrNull false
                            (tap - p).getDistance() <= radius * 1.8f
                        }
                        if (hit != null) onNodeTap(hit.id)
                    }
                }
        ) {
            // 底：淡淡的网格，让人感觉这是张图而不是散落的点
            val step = with(density) { 28.dp.toPx() }
            var x = 0f
            while (x < size.width) {
                drawLine(bg, Offset(x, 0f), Offset(x, size.height), 0.6f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(bg, Offset(0f, y), Offset(size.width, y), 0.6f)
                y += step
            }

            relations.forEach { rel ->
                val a = positions[rel.fromId] ?: return@forEach
                val b = positions[rel.toId] ?: return@forEach
                drawLine(
                    color = lineColor.copy(alpha = 0.25f + 0.1f * rel.intensity),
                    start = a,
                    end = b,
                    strokeWidth = with(density) { (1f + rel.intensity * 0.8f) },
                )
            }

            ocs.forEach { oc ->
                val p = positions[oc.id] ?: return@forEach
                val accent = Color(oc.colorArgb.toInt())
                drawCircle(color = accent.copy(alpha = 0.18f), radius = radius * 1.9f, center = p)
                drawCircle(color = accent, radius = radius, center = p)

                drawIntoCanvas { canvas ->
                    val paint = android.graphics.Paint().apply {
                        color = nameColor
                        // 右侧的 textSize 是外层那个 val（局部变量优先于 receiver），
                        // 左边必须写 this.，否则 K2 编译器把它当成给 val 赋值
                        this.textSize = textSize
                        textAlign = android.graphics.Paint.Align.CENTER
                        isAntiAlias = true
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                    val label = oc.name.ifBlank { "未命名" }
                    canvas.nativeCanvas.drawText(label, p.x, p.y + radius + textGap, paint)
                }
            }
        }
    }
}

/**
 * 简单力导向。
 *
 * 三步：节点互相排斥、有边的互相吸引、所有节点被拉向中心。
 * 初始位置用圆环，但每个点加一点随机抖动 —— 否则对称的初始状态
 * 会算出对称的结果，几个人会叠在一起。
 */
private fun forceLayout(
    nodes: List<String>,
    edges: List<Pair<String, String>>,
    width: Float,
    height: Float,
    iterations: Int = 240,
): Map<String, Offset> {
    if (nodes.isEmpty() || width <= 0f || height <= 0f) return emptyMap()
    val cx = width / 2f
    val cy = height / 2f
    val rnd = Random(0x5EED)

    val pos = HashMap<String, Offset>(nodes.size)
    nodes.forEachIndexed { i, id ->
        val angle = (2 * Math.PI * i / nodes.size).toFloat()
        val r = minOf(width, height) * 0.32f
        pos[id] = Offset(
            cx + r * kotlin.math.cos(angle) + rnd.nextFloat() * 12f - 6f,
            cy + r * kotlin.math.sin(angle) + rnd.nextFloat() * 12f - 6f,
        )
    }

    val idealEdge = minOf(width, height) * 0.34f
    val k = minOf(width, height) * 0.5f

    repeat(iterations) { iter ->
        val temp = (1f - iter.toFloat() / iterations) * (minOf(width, height) * 0.06f) + 0.5f
        val disp = HashMap<String, Offset>(nodes.size)
        nodes.forEach { disp[it] = Offset.Zero }

        // 斥力
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val a = nodes[i]
                val b = nodes[j]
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
            val f = (dist * dist) / k * 0.08f
            val ux = d.x / dist
            val uy = d.y / dist
            disp[a] = (disp[a] ?: Offset.Zero) - Offset(ux * f, uy * f)
            disp[b] = (disp[b] ?: Offset.Zero) + Offset(ux * f, uy * f)
        }

        // 向心力 + 落位
        nodes.forEach { id ->
            val p = pos.getValue(id)
            val d = disp.getValue(id)
            val toCenter = Offset(cx - p.x, cy - p.y) * 0.012f
            var step = d * 0.02f + toCenter
            val len = sqrt(step.x * step.x + step.y * step.y)
            if (len > temp) step = step * (temp / len)
            var next = p + step

            // 别让节点飞出画布
            next = Offset(
                next.x.coerceIn(radiusPad, width - radiusPad),
                next.y.coerceIn(radiusPad, height - radiusPad),
            )
            pos[id] = next
        }
    }
    return pos
}

private const val radiusPad = 40f