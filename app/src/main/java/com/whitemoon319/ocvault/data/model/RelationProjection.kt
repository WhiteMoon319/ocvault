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
 * 同一对端点的关系组。
 *
 * 关系允许同一对角色之间有多条（「恋人」和「宿敌」并存）。直接按每条关系
 * 画一条直线，它们会完全重叠成一条 —— 只看得见最后画的那条。绘制层按组
 * 做平行偏移，最多同时画 [MAX_PARALLEL] 条，其余折叠成「+N」。
 */
data class RelationEdgeGroup(
    val key: Pair<String, String>,
    val relations: List<Relation>,
) {
    val hiddenCount: Int get() = (relations.size - MAX_PARALLEL).coerceAtLeast(0)

    companion object {
        const val MAX_PARALLEL = 3
    }
}

/**
 * 把关系按端点对分组：from/to 互换视为同一组（画在同一对节点之间）。
 * 组内按关系 id 稳定排序，绘制时的偏移顺序不随列表顺序抖动。
 */
fun groupRelationEdges(relations: List<Relation>): List<RelationEdgeGroup> {
    val groups = LinkedHashMap<Pair<String, String>, MutableList<Relation>>()
    relations.forEach { rel ->
        if (rel.fromId == rel.toId) return@forEach
        val key = if (rel.fromId <= rel.toId) rel.fromId to rel.toId else rel.toId to rel.fromId
        groups.getOrPut(key) { mutableListOf() } += rel
    }
    return groups.map { (key, list) -> RelationEdgeGroup(key, list.sortedBy { it.id }) }
}

/**
 * 第 [index] 条（可见 [count] 条）平行边的垂直偏移倍数：
 * 2 条 → ±0.5；3 条 → -1 / 0 / +1。绘制层乘以统一的像素步长。
 */
fun parallelEdgeOffset(index: Int, count: Int): Float {
    if (count <= 1) return 0f
    val visible = count.coerceAtMost(RelationEdgeGroup.MAX_PARALLEL)
    return index - (visible - 1) / 2f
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
