package com.whitemoon319.ocvault.data.model

/**
 * 关系图的规模降级档位（见 docs/RELATIONS-DESIGN.md §6.3）。
 *
 * - [Full]：节点 ≤ 40 且连线 ≤ 100，全部边标签可见；
 * - [Compact]：节点 41–100 或连线 101–300，只给选中角色的边显示标签；
 * - [List]：节点 > 100 或连线 > 300，建议切到列表（图仍可按选中查看）。
 */
enum class RelationGraphDensity { Full, Compact, List }

fun relationGraphDensity(nodeCount: Int, edgeCount: Int): RelationGraphDensity = when {
    nodeCount > 100 || edgeCount > 300 -> RelationGraphDensity.List
    nodeCount > 40 || edgeCount > 100 -> RelationGraphDensity.Compact
    else -> RelationGraphDensity.Full
}

/**
 * 以 [focusId] 为中心的一层或两层邻居（含中心自己）。
 *
 * 只按无向连通性算：方向（单向/双向/无向）不影响「是否相邻」。
 * [depth] 收窄到 1..2 —— 再深就和全图没区别了。
 */
fun relationNeighborhood(
    relations: List<Relation>,
    focusId: String,
    depth: Int = 1,
): Set<String> {
    if (focusId.isBlank()) return emptySet()
    val adjacency = HashMap<String, MutableSet<String>>()
    relations.forEach { r ->
        if (r.fromId == r.toId) return@forEach
        adjacency.getOrPut(r.fromId) { mutableSetOf() } += r.toId
        adjacency.getOrPut(r.toId) { mutableSetOf() } += r.fromId
    }
    val seen = linkedSetOf(focusId)
    var frontier: Set<String> = setOf(focusId)
    repeat(depth.coerceIn(1, 2)) {
        val next = mutableSetOf<String>()
        frontier.forEach { id ->
            adjacency[id].orEmpty().forEach { neighbor ->
                if (seen.add(neighbor)) next += neighbor
            }
        }
        frontier = next
    }
    return seen
}
