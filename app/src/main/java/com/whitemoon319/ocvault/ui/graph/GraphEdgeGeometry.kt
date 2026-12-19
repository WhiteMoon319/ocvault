package com.whitemoon319.ocvault.ui.graph

import androidx.compose.ui.geometry.Offset
import kotlin.math.sqrt

/** One V-shaped arrowhead, represented by its tip and the two base corners. */
internal data class GraphArrowhead(
    val tip: Offset,
    val left: Offset,
    val right: Offset,
)

/**
 * Pure geometry for graph arrows. Keeping this separate from DrawScope makes
 * direction behaviour testable on the JVM and keeps world/OC rendering equal.
 */
internal fun graphArrowheads(
    start: Offset,
    end: Offset,
    direction: GraphEdgeDirection,
    arrowLength: Float = 8f,
    arrowWidth: Float = 4f,
    arrowPosition: Float = 0.72f,
): List<GraphArrowhead> {
    if (direction == GraphEdgeDirection.None) return emptyList()
    val dx = end.x - start.x
    val dy = end.y - start.y
    val length = sqrt(dx * dx + dy * dy)
    if (length < 1f) return emptyList()
    val ux = dx / length
    val uy = dy / length

    fun arrowAt(position: Float, sign: Float): GraphArrowhead {
        val tip = Offset(start.x + dx * position, start.y + dy * position)
        val directionX = ux * sign
        val directionY = uy * sign
        val normalX = -directionY
        val normalY = directionX
        val base = Offset(
            tip.x - directionX * arrowLength,
            tip.y - directionY * arrowLength,
        )
        return GraphArrowhead(
            tip = tip,
            left = Offset(base.x + normalX * arrowWidth, base.y + normalY * arrowWidth),
            right = Offset(base.x - normalX * arrowWidth, base.y - normalY * arrowWidth),
        )
    }

    return when (direction) {
        GraphEdgeDirection.Forward -> listOf(arrowAt(arrowPosition, 1f))
        GraphEdgeDirection.Reverse -> listOf(arrowAt(1f - arrowPosition, -1f))
        GraphEdgeDirection.Mutual -> listOf(
            arrowAt(arrowPosition, 1f),
            arrowAt(1f - arrowPosition, -1f),
        )
        GraphEdgeDirection.None -> emptyList()
    }
}
