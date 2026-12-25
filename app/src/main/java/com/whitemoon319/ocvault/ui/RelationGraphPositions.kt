package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.*

/** 旧版全局坐标只用于默认图；首次在筛选后拖动也要保留同企划未显示的人物。 */
internal fun Settings.withDefaultGraphView(
    projectId: String, view: RelationGraphNamedView, activeViewId: String,
    clearLegacyIds: Set<String> = emptySet(),
): Settings {
    if (projectId.isBlank()) return this
    val normalized = view.copy(
        id = DEFAULT_RELATION_GRAPH_VIEW_ID,
        typeFilter = view.typeFilter.distinct().filter { it.isNotBlank() },
    )
    val legacy = normalized.toLegacyView()
    val set = RelationGraphViewSet(activeViewId = activeViewId, views = listOf(normalized))
    val fallback = if (clearLegacyIds.isEmpty()) graphPos else graphPos - clearLegacyIds
    if (relationGraphViewSets[projectId] == set && relationGraphViews[projectId] == legacy &&
        graphPos == fallback) return this
    return copy(
        graphPos = fallback,
        relationGraphViews = relationGraphViews + (projectId to legacy),
        relationGraphViewSets = relationGraphViewSets + (projectId to set),
    )
}

internal fun Settings.saveDefaultPositions(
    projectId: String, members: Set<String>, positions: Map<String, List<Float>>,
): Settings {
    val current = defaultRelationGraphView(projectId)
    val saved = current.graphPos.ifEmpty { graphPos.filterKeys { it in members } }
    val merged = saved + positions
    if (current.graphPos == merged) return this
    return withDefaultGraphView(projectId, current.copy(graphPos = merged), DEFAULT_RELATION_GRAPH_VIEW_ID)
}

internal fun Settings.clearDefaultPositions(projectId: String, ids: Set<String>): Settings {
    val current = defaultRelationGraphView(projectId)
    val left = current.graphPos - ids
    if (left == current.graphPos && ids.none { it in graphPos }) return this
    return withDefaultGraphView(projectId, current.copy(graphPos = left), DEFAULT_RELATION_GRAPH_VIEW_ID, ids)
}

/** 专题图由仓库在事务内读取最新记录。即使视图已切换，也绝不能写入别的记录。 */
internal fun RelationView.editPositions(
    project: String, view: String, change: (Map<String, List<Float>>) -> Map<String, List<Float>>,
): RelationView {
    if (projectId != project || id != view || id == DEFAULT_RELATION_GRAPH_VIEW_ID) return this
    val next = change(graphPos)
    return if (next == graphPos) this else copy(graphPos = next)
}
