package com.whitemoon319.ocvault.ui.relation

import com.whitemoon319.ocvault.data.model.Relation

/**
 * 关系类型的候选列表 = 内置 + 用户自定义 + 数据里实际用过的。
 *
 * 三个来源都要，少一个就出事：
 *
 *  - **内置**（[Relation.TYPES]）：不然「朋友」「师徒」这些也得用户自己加一遍
 *  - **自定义**（`Settings.relTypes`）：用户起的名字，是收藏，不随数据消失
 *  - **实际用过的**：处理「历史数据里有非标准类型」的情况。如果某个类型
 *    只存在于旧记录里、没进过自定义列表，那它一旦被取消勾选就再也选不回来了 ——
 *    只能在候选里显示它，才能救回来。
 *
 * 用 LinkedHashSet 而不是 `distinct()`：要**保序**。内置在前、自定义居中、
 * 捡回来的旧类型在最后，这个顺序本身就是信息。
 */
internal fun relationTypeOptions(
    custom: List<String>,
    used: Collection<String> = emptyList(),
): List<String> {
    val out = LinkedHashSet<String>(Relation.TYPES.size + custom.size + used.size)
    out.addAll(Relation.TYPES)
    custom.forEach { if (it.isNotBlank()) out.add(it) }
    used.forEach { if (it.isNotBlank()) out.add(it) }
    return out.toList()
}