package com.whitemoon319.ocvault.ui.relation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import com.whitemoon319.ocvault.data.AvatarStore
import com.whitemoon319.ocvault.data.initialOf
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.ui.graph.graphArrowheads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 只在画布已有有效布局时可用。坐标取自拖动层，尚未应用浏览用的缩放和平移。 */
internal class RelationExportState {
    var snapshot by mutableStateOf<(() -> Map<String, Offset>)?>(null)
}

internal data class RelationExport(
    val title: String,
    val counts: String,
    val filters: String,
    val unnamed: String,
    val people: List<Oc>,
    val relations: List<Relation>,
    val styles: Map<String, RelationTypeStyle>,
    val centers: Map<String, Offset>,
)

internal suspend fun exportRelationPng(ctx: Context, graph: RelationExport): Boolean = withContext(Dispatchers.IO) {
    try {
        val bitmap = RelationPngRenderer(graph).render(ctx)
        try {
            Log.i("RelExport", "PNG ${bitmap.width}x${bitmap.height} nodes=${graph.people.size} edges=${graph.relations.size}")
            savePng(ctx, bitmap)
        } finally {
            bitmap.recycle()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("RelExport", "Render/save failed", e)
        false
    } catch (e: OutOfMemoryError) {
        Log.e("RelExport", "Insufficient memory to render PNG", e)
        false
    }
}

/** 单位为逻辑像素。先量文字和所有图元，再分配一张位图。导出始终使用浅色纸面。 */
internal class RelationPngRenderer(private val graph: RelationExport) {
    private val ink = 0xFF20332F.toInt()
    private val muted = 0xFF536762.toInt()
    private val divider = 0xFFD9E4E0.toInt()
    private val title = type(17f, ink, Typeface.create(Typeface.SERIF, Typeface.BOLD))
    private val meta = type(10.5f, muted)
    private val name = type(12f, ink, Typeface.DEFAULT_BOLD)
    private val role = type(9.5f, muted)
    private val label = type(10.5f, ink)
    private val initial = type(20f, Color.WHITE, Typeface.DEFAULT_BOLD)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val dashed = DashPathEffect(floatArrayOf(5f, 4f), 0f)
    private val dotted = DashPathEffect(floatArrayOf(0.5f, 3f), 0f)

    private fun type(size: Float, argb: Int, font: Typeface = Typeface.DEFAULT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = size
            color = argb
            typeface = font
        }

    private fun TextPaint.fit(value: String, width: Float) = TextUtils.ellipsize(
        value.replace('\n', ' ').replace('\r', ' '), this, width, TextUtils.TruncateAt.END,
    ).toString()

    private fun Canvas.text(value: String, x: Float, y: Float, font: TextPaint, align: Paint.Align = Paint.Align.CENTER) {
        font.textAlign = align
        drawText(value, x, y - (font.ascent() + font.descent()) / 2f, font)
    }

    private data class Node(val oc: Oc, val center: Offset, val name: String, val role: String, val caption: Float) {
        val bounds: Rect get() {
            val halfWidth = maxOf(AVATAR_RADIUS + 1f, caption)
            return Rect(center.x - halfWidth, center.y - 25f, center.x + halfWidth, center.y + if (role.isBlank()) 47f else 61f)
        }
    }

    private data class Edge(val stroke: RelationStroke, val segment: RelationSegment, val color: Int)
    private data class Badge(val text: String, val center: Offset, val box: Rect, val color: Int)

    private fun legendColor(type: String) = relationTypeColor(listOf(type), false, graph.styles).toArgb()

    private fun style(type: String, color: Int, weight: Float) {
        line.color = color
        line.strokeWidth = weight
        line.pathEffect = when (relationLineStyleOf(type, graph.styles)) {
            "dashed" -> dashed
            "dotted" -> dotted
            else -> null
        }
    }

    fun render(ctx: Context): Bitmap {
        val spacing = exportSpacing(graph.centers, graph.relations)
        val nodes = graph.people.associate { oc ->
            val center = graph.centers.getValue(oc.id) * spacing
            require(center.x.isFinite() && center.y.isFinite())
            val title = name.fit(oc.name.ifBlank { graph.unnamed }, 88f)
            val subtitle = role.fit(oc.role, 88f)
            val caption = maxOf(name.measureText(title), role.measureText(subtitle)) / 2f + 3f
            oc.id to Node(oc, center, title, subtitle, caption)
        }
        val bounds = nodes.values.map { it.bounds }.toMutableList()
        val badges = mutableListOf<Badge>()
        val edges = relationStrokes(graph.relations).mapNotNull { stroke ->
            val a = nodes[stroke.relation.fromId] ?: return@mapNotNull null
            val b = nodes[stroke.relation.toId] ?: return@mapNotNull null
            val segment = relationSegment(
                a.center, b.center, stroke.shift, AVATAR_RADIUS, AVATAR_RADIUS,
                5f, a.caption, b.caption, 62f,
            ) ?: return@mapNotNull null
            val color = relationTypeColor(stroke.relation.typeList, false, graph.styles).toArgb()
            if (stroke.label.isNotBlank()) {
                val text = label.fit(stroke.label, 112f)
                val half = label.measureText(text) / 2f + 8f
                // 短边把标签让到线旁，保留两端的箭头。优先选择不盖住节点和已有标签的位置。
                val fits = segment.labelFits(2f * half, 20f, 1f)
                val step = segment.labelSide(2f * half, 20f, 1f)
                val options = if (fits) listOf(0f, 1f, -1f) else listOf(1f, -1f)
                val badge = options.map { amount ->
                    val p = segment.middle + step * amount
                    Badge(text, p, Rect(p.x - half, p.y - 10f, p.x + half, p.y + 10f), color)
                }.firstOrNull { candidate -> bounds.none { it.overlaps(candidate.box) } }
                if (badge != null) {
                    badges += badge
                    bounds += badge.box
                }
            }
            Edge(stroke, segment, color)
        }
        val legend = graph.relations.flatMap { it.typeList }.filter { it.isNotBlank() }.distinct()
        val legendNames = legend.map { meta.fit(it, 220f) }
        val page = relationPage(bounds, graph.filters.isNotBlank(), legendNames.map { 38f + meta.measureText(it) })
        val bitmap = createBitmap(page.pixelWidth, page.pixelHeight)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.scale(page.scale, page.scale)
            canvas.header(page)
            canvas.save()
            canvas.translate(page.translation.x, page.translation.y)
            edges.forEach { canvas.edge(it) }
            badges.forEach { canvas.badge(it) }
            nodes.values.forEach { canvas.node(ctx, it) }
            canvas.restore()
            if (legend.isNotEmpty()) canvas.rule(page, page.footerTop)
            legend.forEachIndexed { i, type ->
                val (x, y) = page.legend[i]
                style(type, legendColor(type), 1.4f)
                canvas.drawLine(x, y, x + 30f, y, line)
                canvas.text(legendNames[i], x + 38f, y, meta, Paint.Align.LEFT)
            }
            return bitmap
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        }
    }

    private fun Canvas.rule(page: RelationPage, y: Float) {
        paint.color = divider
        paint.strokeWidth = 0.65f
        drawLine(EXPORT_MARGIN, y, page.width - EXPORT_MARGIN, y, paint)
    }

    private fun Canvas.header(page: RelationPage) {
        val available = page.width - 2f * EXPORT_MARGIN
        val counts = meta.fit(graph.counts, available * 0.56f)
        val heading = title.fit(graph.title, available - meta.measureText(counts) - 12f)
        text(heading, EXPORT_MARGIN, 23f, title, Paint.Align.LEFT)
        text(counts, page.width - EXPORT_MARGIN, 23f, meta, Paint.Align.RIGHT)
        if (graph.filters.isNotBlank()) text(meta.fit(graph.filters, available), EXPORT_MARGIN, 48f, meta, Paint.Align.LEFT)
        rule(page, page.header)
    }

    private fun Canvas.edge(edge: Edge) {
        val (start, end) = edge.segment
        val rel = edge.stroke.relation
        style(rel.typeList.firstOrNull { it.isNotBlank() }.orEmpty(), edge.color, 0.8f + rel.intensity.coerceIn(0, 5) * 0.2f)
        drawLine(start.x, start.y, end.x, end.y, line)
        line.pathEffect = null
        val size = minOf(7f, (end - start).getDistance() * 0.3f)
        graphArrowheads(start, end, edge.stroke.direction, size, size * 0.54f, 1f).forEach { head ->
            drawLine(head.tip.x, head.tip.y, head.left.x, head.left.y, line)
            drawLine(head.tip.x, head.tip.y, head.right.x, head.right.y, line)
        }
    }

    private fun Canvas.badge(badge: Badge) {
        val box = badge.box
        paint.color = ColorUtils.blendARGB(Color.WHITE, badge.color, 0.12f)
        drawRoundRect(box.left, box.top, box.right, box.bottom, 10f, 10f, paint)
        label.color = ColorUtils.blendARGB(badge.color, ink, 0.48f)
        text(badge.text, badge.center.x, badge.center.y, label)
    }

    private fun Canvas.node(ctx: Context, node: Node) {
        val (x, y) = node.center
        val oc = node.oc
        val radius = AVATAR_RADIUS - 2f
        val accent = oc.colorArgb.normalizedAccent().toInt()
        paint.color = ColorUtils.blendARGB(accent, divider, 0.6f)
        drawCircle(x, y, AVATAR_RADIUS + 0.6f, paint)
        paint.color = Color.WHITE
        drawCircle(x, y, AVATAR_RADIUS, paint)
        val bitmap = AvatarStore.load(ctx, oc.avatar)?.asAndroidBitmap()
        if (bitmap == null) {
            paint.color = accent
            drawCircle(x, y, radius, paint)
            initial.color = if (ColorUtils.calculateLuminance(accent) > 0.179) Color.BLACK else Color.WHITE
            text(initialOf(oc.name), x, y, initial)
        } else {
            save()
            clipPath(Path().apply { addCircle(x, y, radius, Path.Direction.CW) })
            val scale = radius / minOf(bitmap.width, bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            drawBitmap(bitmap, null, RectF(x - w, y - h, x + w, y + h), paint)
            restore()
        }
        text(node.name, x, y + 38f, name)
        if (node.role.isNotBlank()) text(node.role, x, y + 53f, role)
    }
}
