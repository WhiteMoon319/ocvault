package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * 本地仓库。
 *
 * M1 阶段没有任何网络，所以这里就是「唯一真相」。M2 接同步时，
 * 写路径不用改 —— 每次写入都把 dirty 置 true、rev 保持原值，
 * 同步器只需要扫 dirty 行。
 *
 * ── 一条铁律 ────────────────────────────────────────────────────
 *
 * 先写本地，再谈同步。所有 save* 都不 await 网络、不检查登录态、
 * 不因为「离线」拒绝调用。飞行模式下能写完一整天，是底线不是加分项。
 */
class VaultRepo(
    private val db: AppDb,
    val uid: String = LOCAL_UID,
) {
    private val items = db.items()
    private val conflicts = db.conflicts()
    private val syncState = db.syncState()

    private val json = Json {
        ignoreUnknownKeys = true   // 远端加了新字段，旧版本客户端不能崩
        encodeDefaults = true
        explicitNulls = false
    }

    /* --------------------------- 读 --------------------------- */

    fun observeOcs(): Flow<List<Oc>> =
        items.observeKind(uid, Kind.Oc.wire).map { rows -> rows.mapNotNull { decodeOc(it) } }

    fun observeWorlds(): Flow<List<WorldEntry>> =
        items.observeKind(uid, Kind.World.wire).map { rows -> rows.mapNotNull { decodeWorld(it) } }

    fun observeRelations(): Flow<List<Relation>> =
        items.observeKind(uid, Kind.Relation.wire).map { rows -> rows.mapNotNull { decodeRelation(it) } }

    /** 自定义题目。内置题库在 QuizBank 里，不进库 —— 进库就得处理「内置题被删了要不要恢复」 */
    fun observeCustomQuestions(): Flow<List<Question>> =
        items.observeKind(uid, Kind.Question.wire).map { rows -> rows.mapNotNull { decodeQuestion(it) } }

    fun observeAnswers(): Flow<List<AnswerLog>> =
        items.observeKind(uid, Kind.Answer.wire).map { rows ->
            rows.mapNotNull { decodeAnswer(it) }.sortedByDescending { it.createdAt }
        }

    fun observeDirtyCount(): Flow<Int> = items.observeDirtyCount(uid)

    fun observeOpenConflicts(): Flow<List<ConflictEntity>> = conflicts.observeOpen()

    fun observeOpenConflictCount(): Flow<Int> = conflicts.observeOpenCount()

    fun observeSyncState(): Flow<SyncStateEntity?> = syncState.observe(uid)

    suspend fun getOc(id: String): Oc? = items.get(uid, id)?.let { decodeOc(it) }

    suspend fun getRelation(id: String): Relation? = items.get(uid, id)?.let { decodeRelation(it) }

    suspend fun getWorld(id: String): WorldEntry? = items.get(uid, id)?.let { decodeWorld(it) }

    /* --------------------------- 写 --------------------------- */

    suspend fun saveOc(oc: Oc) {
        val next = oc.copy(updatedAt = nowMs())
        write(next.id, Kind.Oc, json.encodeToString(Oc.serializer(), next))
    }

    suspend fun saveWorld(entry: WorldEntry) {
        val next = entry.copy(updatedAt = nowMs())
        write(next.id, Kind.World, json.encodeToString(WorldEntry.serializer(), next))
    }

    suspend fun saveRelation(relation: Relation) {
        val next = relation.copy(updatedAt = nowMs())
        write(next.id, Kind.Relation, json.encodeToString(Relation.serializer(), next))
    }

    suspend fun saveQuestion(question: Question) {
        write(question.id, Kind.Question, json.encodeToString(Question.serializer(), question))
    }

    suspend fun saveAnswer(answer: AnswerLog) {
        write(answer.id, Kind.Answer, json.encodeToString(AnswerLog.serializer(), answer))
    }

    suspend fun saveSettings(settings: Settings) {
        write(SETTINGS_ID, Kind.Setting, json.encodeToString(Settings.serializer(), settings))
    }

    suspend fun loadSettings(): Settings =
        items.get(uid, SETTINGS_ID)?.let {
            runCatching { json.decodeFromString(Settings.serializer(), it.payload) }.getOrNull()
        } ?: Settings(ownerUid = uid)

    /** 删除 = 墓碑。绝不留一个 DELETE 让人手滑 */
    suspend fun delete(id: String) = items.tombstone(uid, id, nowMs())

    /**
     * 题目的删除是例外：内置题不进库，自定义题删了就该消失。
     * 仍然打墓碑，只是列表查询已经过滤掉了。
     */
    suspend fun deleteQuestion(id: String) = items.tombstone(uid, id, nowMs())

    /** 冲突处置：留本地版本（覆盖服务端）或留服务端版本（丢弃本地改动） */
    suspend fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean) {
        if (keepLocal) {
            // 保留本地 payload，但把 rev 抬到服务端之上，下次推送才不会又被判冲突
            val prev = items.get(uid, conflict.itemId)
            if (prev != null) {
                items.upsert(
                    prev.copy(
                        rev = conflict.serverRev,
                        payload = conflict.localPayload,
                        dirty = true,
                        updatedAt = nowMs(),
                    )
                )
            }
        } else {
            val prev = items.get(uid, conflict.itemId)
            if (prev != null) {
                items.upsert(
                    prev.copy(
                        rev = conflict.serverRev,
                        serverSeq = conflict.serverSeq,
                        payload = conflict.serverPayload,
                        dirty = false,
                        updatedAt = nowMs(),
                    )
                )
            }
        }
        conflicts.markResolved(conflict.id)
    }

    /* ------------------------- 每日一问 ------------------------- */

    /** 今天已经答过的记录（可能为空） */
    suspend fun answersOn(date: String): List<AnswerLog> =
        items.listKind(uid, Kind.Answer.wire)
            .mapNotNull { decodeAnswer(it) }
            .filter { it.date == date }
            .sortedBy { it.createdAt }

    /**
     * 记一次活跃。连续天数只认「昨天也来过」，中间断一天就归 1 ——
     * 这里刻意不做「补签」，断签就是断了，数字才诚实。
     */
    suspend fun touchActiveDay(): Settings {
        val s = loadSettings()
        val today = todayKey()
        if (s.lastActiveDate == today) return s

        val yesterday = java.time.LocalDate.now().minusDays(1).toString()
        val streak = if (s.lastActiveDate == yesterday) s.streak + 1 else 1
        val next = s.copy(lastActiveDate = today, streak = streak)
        saveSettings(next)
        return next
    }

    /* ------------------------- 内部 ------------------------- */

    private suspend fun write(id: String, kind: Kind, payload: String) {
        val prev = items.get(uid, id)
        val ts = nowMs()
        items.upsert(
            ItemEntity(
                ownerUid = uid,
                id = id,
                kind = kind.wire,
                // rev 在 M1 永远是 0；推送成功后由同步器回填服务端的值
                rev = prev?.rev ?: 0,
                serverSeq = prev?.serverSeq ?: 0,
                deleted = false,
                payload = payload,
                clientUpdatedAt = ts,
                updatedAt = ts,
                dirty = true,
            )
        )
    }

    /*
     * 反序列化一律 runCatching。
     *
     * 一条坏数据不该让整页打不开 —— 最坏情况是「这个人显示不出来」，
     * 而不是「App 一进列表就闪退」。真出问题时在 Logcat 里能看见是哪条。
     */
    private fun decodeOc(e: ItemEntity): Oc? =
        runCatching { json.decodeFromString(Oc.serializer(), e.payload) }.getOrNull()

    private fun decodeWorld(e: ItemEntity): WorldEntry? =
        runCatching { json.decodeFromString(WorldEntry.serializer(), e.payload) }.getOrNull()

    private fun decodeRelation(e: ItemEntity): Relation? =
        runCatching { json.decodeFromString(Relation.serializer(), e.payload) }.getOrNull()

    private fun decodeQuestion(e: ItemEntity): Question? =
        runCatching { json.decodeFromString(Question.serializer(), e.payload) }.getOrNull()

    private fun decodeAnswer(e: ItemEntity): AnswerLog? =
        runCatching { json.decodeFromString(AnswerLog.serializer(), e.payload) }.getOrNull()

    companion object {
        /** M1 用固定 ownerUid；M2 登录后换成真实 user.id */
        const val LOCAL_UID = "local"
        const val SETTINGS_ID = "settings"
    }
}