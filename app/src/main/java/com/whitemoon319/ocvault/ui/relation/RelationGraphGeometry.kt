package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.geometry.Offset
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationEdgeGroup
import com.whitemoon319.ocvault.data.model.groupRelationEdges
import com.whitemoon319.ocvault.data.model.parallelEdgeOffset
import com.whitemoon319.ocvault.ui.graph.GraphEdgeDirection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

internal const val AVATAR_RADIUS = 24f
internal const val SELECTED_RADIUS = 28f

/** 持久化和拖动使用节点框的中心。选中时只扩大半径，圆心不跟着移动。 */
internal fun avatarCenter(node: Offset, nodeHeight: Float, unit: Float) =
    Offset(node.x, node.y - nodeHeight / 2f + AVATAR_RADIUS * unit)

internal data class RelationStroke(
    val relation: Relation,
    val direction: GraphEdgeDirection,
    val shift: Float,
    val label: String,
    val groupKey: Pair<String, String>? = null,
)

/** 反向边的法线也反向，需抵消一次，否则两条相反的关系会叠在同一侧。 */
internal fun relationStrokes(relations: List<Relation>): List<RelationStroke> =
    groupRelationEdges(relations).flatMap { group ->
        val count = group.relations.size.coerceAtMost(RelationEdgeGroup.MAX_PARALLEL)
        group.relations.take(count).mapIndexed { i, rel ->
            RelationStroke(
                rel,
                when (rel.direction) {
                    RelationDirection.Directed -> GraphEdgeDirection.Forward
                    RelationDirection.Mutual -> GraphEdgeDirection.Mutual
                    RelationDirection.Undirected -> GraphEdgeDirection.None
                },
                parallelEdgeOffset(i, count) * if (rel.fromId == group.key.first) 8f else -8f,
                when {
                    i != 0 -> ""
                    group.relations.size > 1 -> "${rel.type} +${group.relations.size - 1}"
                    else -> rel.type
                },
                group.key.takeIf { i == 0 && group.relations.size > 1 },
            )
        }
    }

internal data class RelationSegment(val start: Offset, val end: Offset) {
    val middle get() = (start + end) / 2f

    /** 两端留出箭头的长度。短线把标签移到旁边，避免盖住方向。 */
    fun labelFits(width: Float, height: Float, unit: Float) =
        abs(end.x - start.x) >= width + 20f * unit || abs(end.y - start.y) >= height + 20f * unit

    fun labelSide(width: Float, height: Float, unit: Float): Offset =
        if (abs(end.x - start.x) > abs(end.y - start.y)) Offset(0f, -height / 2f - 6f * unit)
        else Offset(width / 2f + 6f * unit, 0f)
}

/** 所有长度同单位。圆周留出空隙，朝下的线还要越过姓名与身份文字。 */
internal fun relationSegment(
    a: Offset, b: Offset, shift: Float,
    radiusA: Float, radiusB: Float, gap: Float,
    captionA: Float, captionB: Float, captionBottom: Float,
): RelationSegment? {
    val length = hypot(b.x - a.x, b.y - a.y)
    if (length <= 0.01f || !length.isFinite()) return null
    val u = (b - a) / length
    val normal = Offset(-u.y * shift, u.x * shift)
    fun trim(radius: Float, dir: Offset, halfWidth: Float): Float {
        val r = radius + gap
        val circle = sqrt((r * r - shift * shift).coerceAtLeast(0f))
        if (dir.y <= 0f || halfWidth <= 0f) return circle
        val top = maxOf(circle, (radius - normal.y) / dir.y)
        val bottom = (captionBottom - normal.y) / dir.y
        if (abs(dir.x) < 0.0001f) return if (abs(normal.x) <= halfWidth) maxOf(circle, bottom) else circle
        val left = (-halfWidth - normal.x) / dir.x
        val right = (halfWidth - normal.x) / dir.x
        val exit = minOf(bottom, maxOf(left, right))
        return if (exit >= maxOf(top, minOf(left, right))) exit else circle
    }
    val from = trim(radiusA, u, captionA)
    val to = trim(radiusB, -u, captionB)
    if (from + to >= length) return null
    return RelationSegment(a + normal + u * from, b + normal - u * to)
}
