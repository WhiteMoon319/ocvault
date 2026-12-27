package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/**
 * 一张关系图视图的轻量配置。
 *
 * 关系事实仍然只存一份，视图只保存展示筛选。当前按企划保留一张默认视图，
 * 字段独立出来后可以继续扩展为多张专题图，而不会把筛选写回 Relation。
 */
@Serializable
data class RelationGraphView(
    val typeFilter: List<String> = emptyList(),
    /** 企划关系图的节点位置，key 为角色 id，value 为归一化 [x, y]。 */
    val graphPos: Map<String, List<Float>> = emptyMap(),
)

const val DEFAULT_RELATION_GRAPH_VIEW_ID = "default"

/**
 * 关系类型的视觉样式（按企划保存的覆盖项，空串 = 用内置默认）。
 *
 * - [colorToken]：主题令牌名（pink / amber / red / violet / teal / blue / gray），
 *   不存 ARGB —— 深色模式与无障碍要跟着主题走；
 * - [lineStyle]：线型（solid / dashed / dotted），与颜色、箭头一起构成
 *   多通道编码，色觉差异下仍能分辨。
 */
@Serializable
data class RelationTypeStyle(
    val colorToken: String = "",
    val lineStyle: String = "",
)

/** 全部可选的类型颜色令牌（与文档 §4.3 的分类表对应）。 */
val RELATION_COLOR_TOKENS = listOf("pink", "amber", "red", "violet", "teal", "blue", "gray")

/** 全部可选的线型。 */
val RELATION_LINE_STYLES = listOf("solid", "dashed", "dotted")

/** 内置分类默认色令牌：按类型名归类，未命中的给 gray。 */
fun defaultRelationColorToken(type: String): String = when {
    type.containsAnyOf("恋人", "暗恋", "挚友") -> "pink"
    type.containsAnyOf("亲属", "师徒") -> "amber"
    type.containsAnyOf("宿敌", "仇人", "对手", "敌对") -> "red"
    type.containsAnyOf("利用", "服从", "统治") -> "violet"
    type.containsAnyOf("守护", "同伴", "朋友") -> "teal"
    type.containsAnyOf("同组织", "同阵营", "阵营") -> "blue"
    else -> "gray"
}

/** 内置分类默认线型：权力与控制用长划线，结构性归属用点线，其余实线。 */
fun defaultRelationLineStyle(type: String): String = when {
    type.containsAnyOf("利用", "服从", "统治") -> "dashed"
    type.containsAnyOf("同组织", "同阵营", "阵营") -> "dotted"
    else -> "solid"
}

private fun String.containsAnyOf(vararg values: String): Boolean = values.any { contains(it) }

/** 取一个类型在当前企划的最终样式：用户覆盖优先，否则内置默认。 */
fun Settings.relationTypeStyle(projectId: String, type: String): RelationTypeStyle {
    val override = relationTypeStyles[projectId]?.get(type)
    return RelationTypeStyle(
        colorToken = override?.colorToken?.takeIf { it in RELATION_COLOR_TOKENS }
            ?: defaultRelationColorToken(type),
        lineStyle = override?.lineStyle?.takeIf { it in RELATION_LINE_STYLES }
            ?: defaultRelationLineStyle(type),
    )
}

/** 为当前企划算一张「类型名 → 样式」的表，绘制层直接用。 */
fun Settings.relationTypeStyleMap(projectId: String, types: Collection<String>): Map<String, RelationTypeStyle> =
    types.filter { it.isNotBlank() }.associateWith { relationTypeStyle(projectId, it) }

/** 可由作者命名的关系图视图。关系事实仍然只存在 Relation。 */
@Serializable
data class RelationGraphNamedView(
    val id: String,
    val name: String = "",
    val typeFilter: List<String> = emptyList(),
    val worldId: String? = null,
    val atStamp: Stamp? = null,
    val graphPos: Map<String, List<Float>> = emptyMap(),
)

fun RelationGraphNamedView.toLegacyView(): RelationGraphView = RelationGraphView(
    typeFilter = typeFilter,
    graphPos = graphPos,
)

/**
 * 独立保存的关系图视图（同步单元，kind = `relationView`）。
 *
 * 一张专题图一条记录；关系事实仍在 [Relation] 里，只保存一份。
 * 默认视图（[DEFAULT_RELATION_GRAPH_VIEW_ID]）不写库，由 Settings 的
 * 旧字段承载 —— 升级时不必为每个企划批量造一条默认记录。
 */
@Serializable
data class RelationView(
    val id: String = newId(),
    val projectId: String = "",
    val name: String = "",
    val typeFilter: List<String> = emptyList(),
    val worldId: String? = null,
    val atStamp: Stamp? = null,
    val graphPos: Map<String, List<Float>> = emptyMap(),
    /** 创建顺序用来稳定列表顺序；updatedAt 会随每次筛选保存变动，不适合排序。 */
    val createdAt: Long = nowMs(),
    val updatedAt: Long = nowMs(),
)

fun RelationGraphNamedView.toRelationView(projectId: String) = RelationView(
    id = id,
    projectId = projectId,
    name = name,
    typeFilter = typeFilter,
    worldId = worldId,
    atStamp = atStamp,
    graphPos = graphPos,
)

fun RelationView.toNamedView() = RelationGraphNamedView(
    id = id,
    name = name,
    typeFilter = typeFilter,
    worldId = worldId,
    atStamp = atStamp,
    graphPos = graphPos,
)

@Serializable
data class RelationGraphViewSet(
    val activeViewId: String = DEFAULT_RELATION_GRAPH_VIEW_ID,
    val views: List<RelationGraphNamedView> = emptyList(),
) {
    fun hasName(name: String, excludingId: String? = null): Boolean {
        val normalized = name.trim()
        return normalized.isNotEmpty() && views.any {
            it.id != excludingId && it.name.trim().equals(normalized, ignoreCase = true)
        }
    }

    /**
     * 复制视图时建议的默认名称：原名 + 后缀；已被占用就依次追加 2、3…
     *
     * 只负责起一个能直接保存的名字，不替代非空/去重校验。
     * 没有这层，用户每复制一次都要自己起名，复制就不算轻量操作。
     */
    fun suggestCopyName(base: String, suffix: String): String {
        val root = base.trim() + suffix
        if (!hasName(root)) return root
        var n = 2
        while (hasName("$root$n")) n++
        return "$root$n"
    }

    fun normalized(): RelationGraphViewSet {
        val unique = LinkedHashMap<String, RelationGraphNamedView>()
        views.forEach { view ->
            if (view.id.isNotBlank()) unique.putIfAbsent(view.id, view)
        }
        if (DEFAULT_RELATION_GRAPH_VIEW_ID !in unique) {
            unique[DEFAULT_RELATION_GRAPH_VIEW_ID] = RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID)
        }
        val active = activeViewId.takeIf { it in unique } ?: DEFAULT_RELATION_GRAPH_VIEW_ID
        return copy(activeViewId = active, views = unique.values.toList())
    }
}

/** 从旧版按企划单视图设置迁移到命名视图时使用。 */
fun Settings.relationGraphViewSet(projectId: String): RelationGraphViewSet {
    val stored = relationGraphViewSets[projectId]
    if (stored != null) return stored.normalized()
    val legacy = relationGraphViews[projectId]
    return RelationGraphViewSet(
        views = listOf(
            RelationGraphNamedView(
                id = DEFAULT_RELATION_GRAPH_VIEW_ID,
                typeFilter = legacy?.typeFilter.orEmpty(),
                graphPos = legacy?.graphPos.orEmpty(),
            ),
        ),
    )
}

/**
 * 默认关系图（id = default）的配置。
 *
 * 迁移后 Settings 只承载默认视图；还没迁移的旧集合里本来就带 default，
 * 所以两种状态读的是同一个入口。
 */
fun Settings.defaultRelationGraphView(projectId: String): RelationGraphNamedView {
    relationGraphViewSets[projectId]?.views
        ?.firstOrNull { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }
        ?.let { return it }
    val legacy = relationGraphViews[projectId]
    return RelationGraphNamedView(
        id = DEFAULT_RELATION_GRAPH_VIEW_ID,
        typeFilter = legacy?.typeFilter.orEmpty(),
        graphPos = legacy?.graphPos.orEmpty(),
    )
}

/** 上次使用的视图 id；指向已删除或未知的记录时回退默认视图。 */
fun Settings.activeRelationGraphViewId(projectId: String, recordIds: Set<String>): String {
    val stored = relationGraphViewSets[projectId]?.activeViewId ?: return DEFAULT_RELATION_GRAPH_VIEW_ID
    return if (stored == DEFAULT_RELATION_GRAPH_VIEW_ID || stored in recordIds) {
        stored
    } else {
        DEFAULT_RELATION_GRAPH_VIEW_ID
    }
}

/**
 * 把 Settings 里的旧命名视图提取为独立的 [RelationView] 记录。
 *
 * 纯计算：不碰数据库；[existingIds] 是本地已有记录（含墓碑）的 id 集合 ——
 * 已经存在的不再生成，避免「迁移—删除—又迁移回来」。
 *
 * 返回清理后的 Settings 与待保存的记录：
 * - `relationGraphViewSets` 只留下默认视图与 activeViewId（active 可能是记录 id，
 *   旧客户端的 normalized() 会把它当成无效值回退到默认，不会崩）；
 * - 旧 `relationGraphViews` 镜像原样保留。
 */
fun Settings.extractLegacyRelationViews(
    existingIds: Set<String>,
): Pair<Settings, List<RelationView>> {
    if (relationGraphViewSets.isEmpty()) return this to emptyList()
    val records = mutableListOf<RelationView>()
    val keptSets = LinkedHashMap<String, RelationGraphViewSet>()
    var changed = false
    val base = nowMs()
    relationGraphViewSets.forEach { (projectId, raw) ->
        /*
         * 只有默认视图（没有专题图）时不碰 normalized()：
         * activeViewId 可能指向一条独立记录，normalized() 会把它当无效值退回默认，
         * 那样每次重跑迁移都会把上次选的视图悄悄切回默认。
         */
        if (raw.views.none { it.id != DEFAULT_RELATION_GRAPH_VIEW_ID }) {
            keptSets[projectId] = raw
            return@forEach
        }
        val set = raw.normalized()
        val named = set.views.filter { it.id != DEFAULT_RELATION_GRAPH_VIEW_ID }
        named.forEach { view ->
            if (view.id !in existingIds) {
                /* createdAt 依次 +1，保持旧集合里的排列顺序 */
                records += view.toRelationView(projectId).copy(createdAt = base + records.size)
            }
        }
        val defaultView = set.views.first { it.id == DEFAULT_RELATION_GRAPH_VIEW_ID }
        val active = set.activeViewId.takeIf { it == DEFAULT_RELATION_GRAPH_VIEW_ID || named.any { n -> n.id == it } }
            ?: DEFAULT_RELATION_GRAPH_VIEW_ID
        keptSets[projectId] = RelationGraphViewSet(activeViewId = active, views = listOf(defaultView))
        changed = true
    }
    return (if (changed) copy(relationGraphViewSets = keptSets) else this) to records
}
