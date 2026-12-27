package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.DEFAULT_RELATION_GRAPH_VIEW_ID
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.RelationGraphNamedView
import com.whitemoon319.ocvault.data.model.RelationView
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.activeRelationGraphViewId
import com.whitemoon319.ocvault.data.model.defaultRelationGraphView
import com.whitemoon319.ocvault.data.model.extractLegacyRelationViews
import com.whitemoon319.ocvault.data.model.toNamedView
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Reuses the activity flows and sends preference edits through the existing settings writer. */
internal class RelationGraphEditor(
    private val repo: VaultRepo,
    private val scope: CoroutineScope,
    private val preferences: StateFlow<Settings>,
    private val currentProjectId: StateFlow<String>,
    private val ocs: StateFlow<List<Oc>>,
    private val relationViews: StateFlow<List<RelationView>>,
    private val commitSettings: (Settings) -> Unit,
) {
    /**
     * 存关系图的节点位置。
     *
     * 传**归一化**的 `[rx, ry]`（0..1），不是像素 —— 理由见 `Settings.graphPos`。
     * 写入是**按 id 合并**，不是整体替换；清空走 `clearGraphPositions()`。
     *
     * 没有做防抖：拖动只在**松手时**存一次（`onDragEnd`），一次手势一次写入，
     * 频率和换一个字段值同级。如果哪天改成拖动过程中实时存，就必须加防抖 ——
     * 否则一次拖动会打上百次数据库。
     */
    fun saveGraphPositions(pos: Map<String, List<Float>>) {
        /*
         * 合并，不替换。
         *
         * 交上来的 map 只含**当次画面里的节点**（可能是筛过类型 / 世界之后
         * 的子集），而 `graphPos` 全局只有一张表。原来整体替换的后果是：
         *   · 在企划 B 里拖一下 → 企划 A 的构图被一并抹掉，切回去就回默认图
         *   · 筛着「宿敌」拖一下 → 同企划其他节点的位置也没了
         * 节点 id 是 UUID、全局唯一，按 id 合并永远不会串企划。
         *
         * 合并的代价是条目会随删角色慢慢留下孤儿；几十个 String 而已，
         * 不值得为它多一次写入。真嫌脏可以在删角色时顺手清，那是另一个改动。
         */
        val merged = preferences.value.graphPos + pos
        /* 内容没变就不写：用户只是点了一下节点（没拖），不该产生一次数据库写入 + 一次同步 */
        if (merged == preferences.value.graphPos) return
        val next = preferences.value.copy(graphPos = merged)
        commitSettings(next)
    }

    /**
     * 清掉**当前企划**的构图（「重排」按钮走这条）。
     *
     * 不能清整张表，否则重排企划 A 会把企划 B 摆好的图一起毁掉 ——
     * 这正是上一个版本的老毛病换了地方犯。
     */
    fun clearGraphPositions() {
        val mine = ocs.value.map { it.id }.toSet()
        val left = preferences.value.graphPos.filterKeys { it !in mine }
        if (left == preferences.value.graphPos) return
        val next = preferences.value.copy(graphPos = left)
        commitSettings(next)
    }

    /* ═══════════ 关系图视图：默认视图在 Settings，专题图是独立记录 ═══════════ */

    /** 当前企划上次使用的视图 id；视图记录被删或状态未到时回退默认。 */
    private fun activeRelationGraphViewId(projectId: String): String {
        val ids = relationViews.value.filter { it.projectId == projectId }.mapTo(HashSet()) { it.id }
        return preferences.value.activeRelationGraphViewId(projectId, ids)
    }

    /** 写回默认视图配置（同时维护旧 relationGraphViews 镜像与 active id）。 */
    private fun saveDefaultRelationGraphView(
        projectId: String,
        view: RelationGraphNamedView,
        activeViewId: String,
    ) {
        val current = preferences.value
        val next = current.withDefaultGraphView(projectId, view, activeViewId)
        if (next !== current) commitSettings(next)
    }

    /** 只切换 active，不改视图内容。 */
    private fun setActiveRelationGraphView(projectId: String, viewId: String) {
        saveDefaultRelationGraphView(projectId, preferences.value.defaultRelationGraphView(projectId), viewId)
    }

    private fun relationViewNameTaken(projectId: String, name: String, excludingId: String? = null): Boolean {
        val normalized = name.trim()
        return normalized.isNotEmpty() && relationViews.value.any {
            it.projectId == projectId && it.id != excludingId &&
                it.name.trim().equals(normalized, ignoreCase = true)
        }
    }

    /** 保存当前活动视图的节点位置。记录走事务原子更新，默认视图仍写 Settings。 */
    fun saveRelationGraphPositions(projectId: String, viewId: String, positions: Map<String, List<Float>>) {
        if (projectId.isBlank()) return
        if (currentProjectId.value != projectId || activeRelationGraphViewId(projectId) != viewId) return
        val members = ocs.value.filter { it.projectId == projectId }.mapTo(hashSetOf()) { it.id }
        val normalized = positions.mapNotNull { (id, value) ->
            if (id.isBlank() || id !in members || value.size < 2 || !value[0].isFinite() || !value[1].isFinite()) null
            else id to listOf(value[0].coerceIn(0f, 1f), value[1].coerceIn(0f, 1f))
        }.toMap()
        if (normalized.isEmpty()) return
        if (viewId == DEFAULT_RELATION_GRAPH_VIEW_ID) {
            val current = preferences.value
            val next = current.saveDefaultPositions(projectId, members, normalized)
            if (next !== current) commitSettings(next)
        } else {
            scope.launch {
                repo.updateRelationView(viewId) { view -> view.editPositions(projectId, viewId) { it + normalized } }
            }
        }
    }

    /** 清掉当前活动视图里指定节点的位置，其他视图与节点不受影响。 */
    fun clearRelationGraphPositions(projectId: String, viewId: String, ocIds: Set<String>) {
        if (projectId.isBlank() || ocIds.isEmpty()) return
        if (currentProjectId.value != projectId || activeRelationGraphViewId(projectId) != viewId) return
        val ids = ocs.value.filter { it.projectId == projectId && it.id in ocIds }.mapTo(hashSetOf()) { it.id }
        if (ids.isEmpty()) return
        if (viewId == DEFAULT_RELATION_GRAPH_VIEW_ID) {
            val current = preferences.value
            val next = current.clearDefaultPositions(projectId, ids)
            if (next !== current) commitSettings(next)
        } else {
            scope.launch {
                repo.updateRelationView(viewId) { view -> view.editPositions(projectId, viewId) { it - ids } }
            }
        }
    }

    /** 更新当前活动视图的筛选（类型/世界/时刻）。视图记录走事务读改写，连续操作不互相覆盖。 */
    fun updateRelationGraphView(
        projectId: String,
        transform: (RelationGraphNamedView) -> RelationGraphNamedView,
    ) {
        if (projectId.isBlank()) return
        val active = activeRelationGraphViewId(projectId)
        if (active == DEFAULT_RELATION_GRAPH_VIEW_ID) {
            val current = preferences.value.defaultRelationGraphView(projectId)
            val raw = transform(current)
            val next = raw.copy(
                id = DEFAULT_RELATION_GRAPH_VIEW_ID,
                typeFilter = raw.typeFilter.distinct().filter { it.isNotBlank() },
            )
            if (next == current) return
            saveDefaultRelationGraphView(projectId, next, DEFAULT_RELATION_GRAPH_VIEW_ID)
        } else {
            scope.launch {
                repo.updateRelationView(active) { view ->
                    val next = transform(view.toNamedView())
                    view.copy(
                        typeFilter = next.typeFilter.distinct().filter { it.isNotBlank() },
                        worldId = next.worldId,
                        atStamp = next.atStamp,
                        graphPos = next.graphPos,
                    )
                }
            }
        }
    }

    /** 创建并切换到新的专题图。返回 null 表示名称无效或重复。 */
    fun createRelationGraphView(projectId: String, name: String): String? {
        val trimmed = name.trim()
        if (projectId.isBlank() || trimmed.isBlank()) return null
        if (relationViewNameTaken(projectId, trimmed)) return null
        val view = RelationView(projectId = projectId, name = trimmed)
        scope.launch {
            repo.saveRelationView(view)
            setActiveRelationGraphView(projectId, view.id)
        }
        return view.id
    }

    /**
     * 复制当前视图（默认视图或任一条记录）：筛选、世界范围、时刻和布局全部继承，
     * 关系数据不复制；副本保存后自动切换过去。
     */
    fun duplicateRelationGraphView(projectId: String, viewId: String, name: String): String? {
        val trimmed = name.trim()
        if (projectId.isBlank() || trimmed.isBlank()) return null
        if (relationViewNameTaken(projectId, trimmed)) return null
        val source = if (viewId == DEFAULT_RELATION_GRAPH_VIEW_ID) {
            preferences.value.defaultRelationGraphView(projectId)
        } else {
            relationViews.value.firstOrNull { it.projectId == projectId && it.id == viewId }?.toNamedView() ?: return null
        }
        val copy = RelationView(
            projectId = projectId,
            name = trimmed,
            typeFilter = source.typeFilter,
            worldId = source.worldId,
            atStamp = source.atStamp,
            graphPos = source.graphPos,
        )
        scope.launch {
            repo.saveRelationView(copy)
            setActiveRelationGraphView(projectId, copy.id)
        }
        return copy.id
    }

    /** 切换当前企划的活动视图；不存在的记录 id 一律忽略。 */
    fun selectRelationGraphView(projectId: String, viewId: String) {
        if (projectId.isBlank()) return
        val known = viewId == DEFAULT_RELATION_GRAPH_VIEW_ID ||
            relationViews.value.any { it.projectId == projectId && it.id == viewId }
        if (known) setActiveRelationGraphView(projectId, viewId)
    }

    /** 重命名专题图；名称必须非空且不与同企划其他专题图重复。 */
    fun renameRelationGraphView(projectId: String, viewId: String, name: String): Boolean {
        val trimmed = name.trim()
        if (projectId.isBlank() || trimmed.isBlank() || viewId == DEFAULT_RELATION_GRAPH_VIEW_ID) return false
        val view = relationViews.value.firstOrNull { it.projectId == projectId && it.id == viewId } ?: return false
        if (relationViewNameTaken(projectId, trimmed, excludingId = viewId)) return false
        if (view.name == trimmed) return true
        scope.launch { repo.updateRelationView(viewId) { it.copy(name = trimmed) } }
        return true
    }

    /** 删除专题图：只删视图配置（墓碑），不删任何 Relation；正在看的视图删后回默认。 */
    fun deleteRelationGraphView(projectId: String, viewId: String): Boolean {
        if (projectId.isBlank() || viewId == DEFAULT_RELATION_GRAPH_VIEW_ID) return false
        val exists = relationViews.value.any { it.projectId == projectId && it.id == viewId }
        if (!exists) return false
        if (activeRelationGraphViewId(projectId) == viewId) {
            setActiveRelationGraphView(projectId, DEFAULT_RELATION_GRAPH_VIEW_ID)
        }
        scope.launch { repo.delete(viewId) }
        return true
    }

    /**
     * 把 Settings 里遗留的命名视图迁成独立 RelationView 记录。
     * 幂等：记录已存在（含墓碑）的 id 不再新建；没有命名视图时不动库。
     */
    suspend fun migrateRelationGraphViews(settings: Settings): Settings {
        val namedIds = settings.relationGraphViewSets.values
            .flatMap { it.views }
            .map { it.id }
            .filter { it.isNotBlank() && it != DEFAULT_RELATION_GRAPH_VIEW_ID }
        if (namedIds.isEmpty()) return settings
        val existing = namedIds.filterTo(HashSet()) { repo.rawItem(it) != null }
        val (next, records) = settings.extractLegacyRelationViews(existing)
        records.forEach { repo.saveRelationView(it) }
        if (next != settings) repo.saveSettings(next)
        return next
    }
}
