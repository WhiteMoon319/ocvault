package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationView
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldNote
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.normalized
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** A single reader per vault keeps decoding and unreadable-row reporting consistent across queries. */
internal class VaultReader(db: AppDb, val uid: String, val json: Json) {
    val items = db.items()
    private val _unreadable = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val unreadable: kotlinx.coroutines.flow.StateFlow<String?> = _unreadable

    private fun reportUnreadable(e: ItemEntity) {
        _unreadable.value = "${e.kind} / ${e.id}"
    }

    // v2 合并时 payload.updatedAt 保持基准值，展示排序应读取外层时间。
    fun decodeOc(e: ItemEntity): Oc? =
        runCatching { json.decodeFromString(Oc.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeProject(e: ItemEntity): Project? =
        runCatching { json.decodeFromString(Project.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeArticle(e: ItemEntity): Article? =
        runCatching { json.decodeFromString(Article.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeWritingLog(e: ItemEntity): WritingLog? =
        runCatching { json.decodeFromString(WritingLog.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeWorld(e: ItemEntity): WorldEntry? =
        runCatching { json.decodeFromString(WorldEntry.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeRelation(e: ItemEntity): Relation? =
        runCatching { json.decodeFromString(Relation.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeRelationView(e: ItemEntity): RelationView? =
        runCatching {
            // Old clients could omit createdAt. A fresh nowMs() on every read defeats preview equality.
            val fields = json.parseToJsonElement(e.payload) as JsonObject
            val view = json.decodeFromJsonElement(RelationView.serializer(), fields)
            view.copy(createdAt = if ("createdAt" in fields) view.createdAt else e.clientUpdatedAt,
                updatedAt = e.clientUpdatedAt)
        }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeQuestion(e: ItemEntity): Question? =
        runCatching { json.decodeFromString(Question.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun decodeAnswer(e: ItemEntity): AnswerLog? =
        runCatching { json.decodeFromString(AnswerLog.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    fun reigns(row: ItemEntity): CountryReigns? = runCatching {
        json.decodeFromString(CountryReigns.serializer(), row.payload)
    }.getOrNull()?.takeIf { row.kind == Kind.CountryReigns.wire && it.id == row.id && it.validIdentity() }

    fun worldNote(row: ItemEntity): WorldNote? =
        runCatching { json.decodeFromString(WorldNote.serializer(), row.payload) }
            .onFailure { reportUnreadable(row) }.getOrNull()?.takeIf { it.id == row.id && it.validShape() }

    fun decodeNote(row: ItemEntity): KnowledgeNote? =
        runCatching { json.decodeFromString(KnowledgeNote.serializer(), row.payload).normalized() }.getOrNull()

    suspend fun listProjects(): List<Project> =
        items.listKind(uid, Kind.Project.wire)
            .mapNotNull { decodeProject(it) }
            .sortedBy { it.createdAt }

    /** 一次性读全部世界条目（不订阅）。级联删除要拿全树 */
    suspend fun listWorlds(): List<WorldEntry> =
        items.listKind(uid, Kind.World.wire).mapNotNull { decodeWorld(it) }
}
