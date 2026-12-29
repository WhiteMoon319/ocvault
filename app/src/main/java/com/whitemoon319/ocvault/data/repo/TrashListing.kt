package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.time.TimeTrack
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 墓碑列表。解出的是标题，不是整份 payload */
internal fun VaultReader.observeTrash(): Flow<List<TrashItem>> =
    items.observeDeleted(uid)
        .map { rows ->
            val emptyHeads = rows.filter { it.kind == Kind.TimeTrack.wire && it.payload == "{}" }
                .mapTo(hashSetOf()) { it.id }
            val groups = deletedChats(rows) + deletedGroupChats(rows)
            val grouped = groups.values.flatten().mapTo(hashSetOf()) { it.id }
            // Resolve only referenced people, including names still present in local tombstones.
            val bonds = rows.filter { it.kind == Kind.Relation.wire && it.payload != "{}" }
                .mapNotNull(::decodeRelation).associateBy { it.id }
            val people = bonds.values.flatMap { listOf(it.fromId, it.toId) }.distinct().chunked(48)
                .flatMap { items.getByIds(uid, it) }.filter { it.kind == Kind.Oc.wire && it.payload != "{}" }
                .mapNotNull(::decodeOc).associateBy { it.id }
            rows.filterNot { it.payload == "{}" || it.id in grouped || it.kind == Kind.TimeTrack.wire || it.kind == Kind.GroupLine.wire || it.kind == Kind.CountryReigns.wire }.map { row ->
                val bond = bonds[row.id]
                val item = if (bond == null) trashOf(row) else TrashItem(row.id, row.kind, bond.type,
                    relationTrashLabel(bond, people), row.updatedAt)
                if (row.kind == Kind.Project.wire && TimeTrack.key(row.id) in emptyHeads) {
                    item.copy(missingTrack = true)
                } else groups[row.id]?.let { turns ->
                    item.copy(turnIds = turns.mapTo(mutableSetOf()) { it.id })
                } ?: item
            }
        }
        .flowOn(Dispatchers.Default)

/**
 * 把一条墓碑压成列表能显示的样子。
 *
 * 不解整份 payload：回收站不需要字段内容，逐条反序列化整份记录等于白花 CPU。
 * 标题为空时**不在这里兜底成中文**（那是 UI 的事，Repo 没有 Context 也没有
 * 文风开关），留空字符串让界面用 `label_untitled` 之类的 key 补。
 */
private fun VaultReader.trashOf(e: ItemEntity): TrashItem {
    val root = runCatching { json.parseToJsonElement(e.payload) as? JsonObject }.getOrNull()
    fun str(key: String): String = (root?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    return when (e.kind) {
        Kind.Oc.wire -> TrashItem(e.id, e.kind, str("name"), str("subtitle"), e.updatedAt)
        Kind.World.wire -> TrashItem(e.id, e.kind, str("title"), str("category"), e.updatedAt)
        Kind.Project.wire -> TrashItem(e.id, e.kind, str("name"), str("summary"), e.updatedAt)
        Kind.Relation.wire -> TrashItem(e.id, e.kind, str("type"), "", e.updatedAt)
        Kind.RelationView.wire -> TrashItem(e.id, e.kind, str("name"), "", e.updatedAt)
        Kind.Question.wire, Kind.QuestionQueue.wire ->
            TrashItem(e.id, e.kind, str("text"), "", e.updatedAt)
        Kind.Answer.wire -> TrashItem(e.id, e.kind, str("questionText"), str("answer"), e.updatedAt)
        Kind.Article.wire -> TrashItem(e.id, e.kind, str("title"), str("book"), e.updatedAt)
        Kind.WorldFile.wire -> TrashItem(e.id, e.kind, str("name"), "", e.updatedAt)
        Kind.WorldNote.wire -> TrashItem(e.id, e.kind, str("label"), str("text").take(80), e.updatedAt)
        Kind.Knowledge.wire -> TrashItem(e.id, e.kind, decodeNote(e)?.fact?.text.orEmpty(), "", e.updatedAt)
        Kind.GroupRoom.wire -> TrashItem(e.id, e.kind, str("title"), "", e.updatedAt)
        Kind.RoleplaySession.wire -> {
            val name = ((root?.get("persona") as? JsonObject)?.get("name") as? JsonPrimitive)?.content.orEmpty()
            val title = str("title")
            TrashItem(e.id, e.kind, title.ifBlank { name }, if (title.isBlank()) "" else name, e.updatedAt)
        }
        Kind.RoleplayTurn.wire -> TrashItem(e.id, e.kind, str("input").take(80), "", e.updatedAt)
        else -> TrashItem(e.id, e.kind, "", "", e.updatedAt)
    }
}

/**
 * 回收站里的一行。
 *
 * `title` / `subtitle` 可能是空字符串 —— 空标题不是错误（新建之后没填名字就删掉
 * 也很常见），显示时由界面用 i18n key 兜底。Repo 不碰文案：它没有 Resource，
 * 也不知道用户开关的是白话还是雅言。
 */
internal fun relationTrashLabel(bond: Relation, people: Map<String, Oc>): String {
    fun label(id: String) = people[id]?.takeIf { it.projectId == bond.projectId }?.name
        ?.takeIf { it.isNotBlank() } ?: "#$id"
    return "${label(bond.fromId)} · ${label(bond.toId)} · #${bond.id.take(8)}"
}

data class TrashItem(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val at: Long,
    val turnIds: Set<String> = emptySet(),
    val missingTrack: Boolean = false,
)
