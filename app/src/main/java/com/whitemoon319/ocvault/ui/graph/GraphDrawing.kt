package com.whitemoon319.ocvault.ui.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Shared direction vocabulary for world links and OC relations.
 *
 * The data models keep their own domain fields because a world link has
 * evidence and ownership rules that an OC relation does not have. Drawing
 * should still use one direction contract so the arrow symbols do not drift.
 */
internal enum class GraphEdgeDirection {
    Forward,
    Reverse,
    Mutual,
    None,
}

/** Draw one line and its optional arrowheads in a shared visual language. */
internal fun DrawScope.drawGraphEdge(
    start: Offset,
    end: Offset,
    direction: GraphEdgeDirection,
    color: Color,
    strokeWidth: Float,
    arrowLength: Float = 8f,
    arrowWidth: Float = 4f,
    arrowPosition: Float = 0.72f,
) {
    drawLine(color = color, start = start, end = end, strokeWidth = strokeWidth)
    graphArrowheads(start, end, direction, arrowLength, arrowWidth, arrowPosition).forEach { arrow ->
        drawLine(color = color, start = arrow.tip, end = arrow.left, strokeWidth = strokeWidth)
        drawLine(color = color, start = arrow.tip, end = arrow.right, strokeWidth = strokeWidth)
    }
}
