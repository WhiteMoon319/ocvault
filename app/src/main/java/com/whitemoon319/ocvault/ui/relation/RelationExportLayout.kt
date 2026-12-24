package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.whitemoon319.ocvault.data.model.Relation
import kotlin.math.ceil

internal const val EXPORT_MARGIN = 24f
internal const val LEGEND_GAP = 20f
internal const val LEGEND_ROW = 24f

internal data class RelationPage(
    val width: Float,
    val height: Float,
    val header: Float,
    val footerTop: Float,
    val translation: Offset,
    val legend: List<Offset>,
) {
    // 单张 ARGB_8888 位图最多 36 MiB，小图限制放大倍率。
    val scale = minOf(7f, 3072f / maxOf(width, height))
    val pixelWidth = ceil(width * scale).toInt().coerceIn(1, 3072)
    val pixelHeight = ceil(height * scale).toInt().coerceIn(1, 3072)
}

/** 与手机窗口无关。测量时已包含头像、下方两行文字和胶囊的完整外框。 */
internal fun relationPage(
    bounds: List<Rect>, hasFilters: Boolean, legendWidths: List<Float>,
): RelationPage {
    val left = bounds.minOf { it.left }
    val top = bounds.minOf { it.top }
    val right = bounds.maxOf { it.right }
    val bottom = bounds.maxOf { it.bottom }
    val contentWidth = maxOf(300f, right - left, legendWidths.maxOrNull() ?: 0f)
    val width = contentWidth + 2 * EXPORT_MARGIN
    val header = if (hasFilters) 66f else 46f
    val footerTop = header + 2 * EXPORT_MARGIN + bottom - top
    val legend = mutableListOf<Offset>()
    var first = 0
    var rows = 0
    while (first < legendWidths.size) {
        var used = legendWidths[first]
        var end = first + 1
        while (end < legendWidths.size && used + LEGEND_GAP + legendWidths[end] <= contentWidth) {
            used += LEGEND_GAP + legendWidths[end++]
        }
        var x = (width - used) / 2f
        val y = footerTop + 10f + (rows + 0.5f) * LEGEND_ROW
        for (i in first until end) {
            legend += Offset(x, y)
            x += legendWidths[i] + LEGEND_GAP
        }
        first = end
        rows++
    }
    return RelationPage(
        width, footerTop + if (rows == 0) 0f else 20f + rows * LEGEND_ROW,
        header, footerTop, Offset((width - (right - left)) / 2f - left, header + EXPORT_MARGIN - top), legend,
    )
}

/** 短边留出头像、姓名、方向和标签的空间。全图只使用一个倍率，不移动单独的节点。 */
internal fun exportSpacing(centers: Map<String, Offset>, relations: List<Relation>): Float {
    var shortest = 136f
    for (edge in relations) {
        val a = centers[edge.fromId] ?: continue
        val b = centers[edge.toId] ?: continue
        val distance = (b - a).getDistance()
        if (distance > 0.01f) shortest = minOf(shortest, distance)
    }
    // 局部重叠不应让整张大图的文字缩小到看不清。
    return (136f / shortest).coerceAtMost(3f)
}
