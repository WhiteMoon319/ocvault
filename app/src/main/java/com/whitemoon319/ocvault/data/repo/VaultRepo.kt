package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.allTags
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.model.logId
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
import com.whitemoon319.ocvault.data.db.ItemVersionEntity
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.sync.MergeDecision
import com.whitemoon319.ocvault.data.sync.MergePolicy
import com.whitemoon319.ocvault.data.sync.PayloadDelta
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction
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
    private val versions = db.versions()

    private val json = Json {
        ignoreUnknownKeys = true   // 远端加了新字段，旧版本客户端不能崩
        encodeDefaults = true
        explicitNulls = false
    }

    /* --------------------------- 读 --------------------------- */

    /*
     * 所有 observe* 都带 flowOn(Dispatchers.Default)。
     *
     * ── 为什么必须加 ────────────────────────────────────────────────
     *
     * Room 的 Flow 只负责把「查询结果（ItemEntity 行）」发出来，真正的
     * JSON 解码、filter、sortedBy 都写在下面的 map 里 —— 而 map 跑在
     * **收集者的 context**上。ViewModel 用的是 viewModelScope，也就是
     * Dispatchers.Main.immediate。等于每次有人写库，几百条记录的
     * kotlinx.serialization 解码全在 UI 线程上跑。
     *
     * 更糟的是 oc_item 是单表：编辑一个角色的字段，Room 会对整表发
     * invalidation，于是六七个 observeKind 的 Flow 全部重新发射、
     * 全部重新解码 —— 而编辑页是 500ms 防抖自动保存，打字过程中
     * 一直在触发。这是「滑动卡、打字卡」最直接的来源。
     *
     * flowOn 把上游（包括 map 里的解码）挪到 Default 线程池，下游
     * stateIn 仍然在 Main 只做一次赋值，UI 拿到的还是同一份 List。
     */

    fun observeProjects(): Flow<List<Project>> =
        items.observeKind(uid, Kind.Project.wire).map { rows ->
            rows.mapNotNull { decodeProject(it) }.sortedBy { it.createdAt }
        }.flowOn(Dispatchers.Default)

    /**
     * 下面三个都按企划过滤。
     *
     * projectId 传 null 表示「不分企划」，只给统计用；UI 一律传具体 id。
     *
     * 过滤放在内存而不是 SQL：projectId 在 payload 的 JSON 里，拿它做
     * WHERE 得上 json_extract，索引全废。档案总量几百条，内存过滤更快
     * 也更不容易写错。
     */
    fun observeOcs(projectId: String?): Flow<List<Oc>> =
        items.observeKind(uid, Kind.Oc.wire).map { rows ->
            rows.mapNotNull { decodeOc(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeWorlds(projectId: String?): Flow<List<WorldEntry>> =
        items.observeKind(uid, Kind.World.wire).map { rows ->
            rows.mapNotNull { decodeWorld(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeArticles(projectId: String?): Flow<List<Article>> =
        items.observeKind(uid, Kind.Article.wire).map { rows ->
            rows.mapNotNull { decodeArticle(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeRelations(projectId: String?): Flow<List<Relation>> =
        items.observeKind(uid, Kind.Relation.wire).map { rows ->
            rows.mapNotNull { decodeRelation(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    /** 自定义题目。内置题库在 QuizBank 里，不进库 —— 进库就得处理「内置题被删了要不要恢复」 */
    fun observeCustomQuestions(): Flow<List<Question>> =
        items.observeKind(uid, Kind.Question.wire)
            .map { rows -> rows.mapNotNull { decodeQuestion(it) } }
            .flowOn(Dispatchers.Default)

    fun observeAnswers(): Flow<List<AnswerLog>> =
        items.observeKind(uid, Kind.Answer.wire).map { rows ->
            rows.mapNotNull { decodeAnswer(it) }.sortedByDescending { it.createdAt }
        }.flowOn(Dispatchers.Default)

    fun observeDirtyCount(): Flow<Int> =
        items.observeDirtyCount(uid).flowOn(Dispatchers.Default)

    fun observeOpenConflicts(): Flow<List<ConflictEntity>> =
        conflicts.observeOpen().flowOn(Dispatchers.Default)

    fun observeOpenConflictCount(): Flow<Int> =
        conflicts.observeOpenCount().flowOn(Dispatchers.Default)

    fun observeSyncState(): Flow<SyncStateEntity?> =
        syncState.observe(uid).flowOn(Dispatchers.Default)

    suspend fun getArticle(id: String): Article? =
        items.get(uid, id)?.takeIf { !it.deleted }?.let { decodeArticle(it) }

    suspend fun deleteArticle(id: String) = items.tombstone(uid, id, nowMs())

    suspend fun getOc(id: String): Oc? = items.get(uid, id)?.let { decodeOc(it) }

    suspend fun getRelation(id: String): Relation? = items.get(uid, id)?.let { decodeRelation(it) }

    suspend fun getWorld(id: String): WorldEntry? = items.get(uid, id)?.let { decodeWorld(it) }

    /* --------------------------- 写 --------------------------- */

    suspend fun saveProject(project: Project) {
        val next = project.copy(updatedAt = nowMs())
        write(next.id, Kind.Project, json.encodeToString(Project.serializer(), next))
    }

    suspend fun saveOc(oc: Oc) {
        val next = oc.copy(updatedAt = nowMs())
        write(next.id, Kind.Oc, json.encodeToString(Oc.serializer(), next))
    }

    /**
     * 存一篇正文。**不记版本**。
     *
     * ── 为什么这里要破例 ────────────────────────────────────────
     * 版本表是按「字段级增量」存的：角色改一个字段，只多存那个字段。
     * 但正文是**一个**字段 —— 每改一个字，diff 出来就是整篇。
     * 加上编辑页 800ms 防抖自动保存，写半小时能堆出几十份全文（上限 30 版），
     * 一句话：把库写爆。
     *
     * 所以文章走 `history = false`。真要留底，用「另存为」复制一篇，
     * 那是用户主动的动作，也是他能理解的语义。
     */
    suspend fun saveArticle(a: Article, countWords: Boolean = true) {
        /*
         * 先读一次旧值，只为了算「这次写了多少字」。
         *
         * 800ms 自动保存一次，所以这个多出来的读有代价 —— 但它是码字统计
         * 唯一准确的来源。靠「每天存一次总字数快照再相减」会在「昨天没打开
         * App」时算错，还得处理跨设备。
         */
        val prev = getArticle(a.id)
        val next = a.copy(updatedAt = nowMs())
        val written = write(
            next.id,
            Kind.Article,
            json.encodeToString(Article.serializer(), next),
            history = false,
        )
        if (!written) return
        /* 只记正增长；删改不扣（理由见 WritingLog 的注释）。副本不算 */
        if (!countWords) return
        val delta = next.wordCount - (prev?.wordCount ?: 0)
        if (delta > 0) addWritingWords(next.projectId, delta)
    }

    /* ------------------------ 写作统计 ------------------------ */

    /**
     * 给「今天」加字数。
     *
     * 一个企划一天一条：当天每次保存都要读旧值再加，所以是同一条记录上
     * 反复累加。没有并发问题 —— 所有写入都在同一个 viewModelScope 里，
     * 而 saveArticle 本身是一次一个 await 的。
     */
    private suspend fun addWritingWords(projectId: String, delta: Int) {
        if (projectId.isBlank() || delta <= 0) return
        val day = todayKey()
        val id = logId(projectId, day)
        val cur = getWritingLog(id)
        val next = (cur ?: WritingLog(id = id, projectId = projectId, day = day))
            .copy(words = (cur?.words ?: 0) + delta)
        write(id, Kind.WritingLog, json.encodeToString(WritingLog.serializer(), next))
    }

    private suspend fun getWritingLog(id: String): WritingLog? =
        rawItem(id)?.let { decodeWritingLog(it) }

    /** 某个企划的所有日统计，按日期升序 */
    fun observeWritingLogs(projectId: String): Flow<List<WritingLog>> =
        items.observeKind(uid, Kind.WritingLog.wire).map { rows ->
            rows.mapNotNull { decodeWritingLog(it) }
                .filter { it.projectId == projectId }
                .sortedBy { it.day }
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

    /* ── 时间轴 ─────────────────────────────────────────────────── */

    /**
     * 一个企划一条时间轴，id 由 projectId **派生**出来。
     *
     * 派生而不是「查一遍、找到属于这个企划的那条」：时间轴和企划是一对一的关系，
     * 让 id 本身表达它，就不会出现「同一个企划有两条时间轴」这种要在读取端去重的
     * 脏数据。也顺带获得了幂等 —— 重复保存永远是覆盖同一条。
     */
    private fun timelineId(projectId: String) = "timeline-$projectId"

    /**
     * 读一个企划的时间轴。没写过就返回一个空时间轴（带默认「公元」）。
     *
     * 读到空纪元表时补一个默认纪元：空 `eras` 会让所有「年」失去参照、所有计算
     * 返回 null，界面上就是一片空白 —— 与其让用户面对空白，不如给个默认起点。
     */
    suspend fun loadTimeline(projectId: String): Timeline {
        if (projectId.isBlank()) return Timeline()
        val loaded = items.get(uid, timelineId(projectId))?.let {
            runCatching { json.decodeFromString(Timeline.serializer(), it.payload) }.getOrNull()
        }
        val base = loaded ?: Timeline(projectId = projectId)
        return if (base.eras.isEmpty()) base.copy(eras = listOf(Timeline.DEFAULT_ERA)) else base
    }

    suspend fun saveTimeline(timeline: Timeline) {
        if (timeline.projectId.isBlank()) return
        val safe = if (timeline.eras.isEmpty()) {
            timeline.copy(eras = listOf(Timeline.DEFAULT_ERA))
        } else {
            timeline
        }
        write(timelineId(safe.projectId), Kind.Timeline, json.encodeToString(Timeline.serializer(), safe))
    }

    /*
     * ── 回收站 ───────────────────────────────────────────────────
     *
     * 删除一直是「打墓碑 + 等同步」，但 UI 里没有任何地方能看到墓碑，
     * 于是「删错了」这件事在体验上等价于永久丢失 —— 数据其实还在库里。
     */

    /** 墓碑列表。解出的是标题，不是整份 payload */
    fun observeTrash(): Flow<List<TrashItem>> =
        items.observeDeleted(uid)
            .map { rows -> rows.map { trashOf(it) } }
            .flowOn(Dispatchers.Default)

    /*
     * ── 整档导出 ───────────────────────────────────────────────
     *
     * 云同步是「同一份数据在两台设备之间对齐」，不是备份：账号没了、服务端
     * 没了，本地库也跟着没了；换设备时如果没等同步跑完，丢的就是全部内容。
     * 所以还得有一个「把东西整包带走」的出口。
     */

    /**
     * 物理删掉过期的本地墓碑，返回删了几条。
     *
     * ── 为什么可以删 ────────────────────────────────────────────
     *
     * 墓碑的作用只有一个：把「这条删了」传播给其他设备和未来的自己。
     * 一旦提交并推送成功（dirty = 0），服务端已经知道，本地这条就只剩占地方。
     *
     * 保留期和服务端一致（`OCService/src/sync.mjs` 的 `TOMBSTONE_DAYS = 30`）。
     * 服务端先清、客户端后清都没关系：谁先清掉，都不会让删除重新出现 ——
     * 除非一台设备离线超过保留期才回来（见服务端那段说明）。
     */
    suspend fun purgeOldTombstones(keepDays: Int = 30): Int {
        if (keepDays <= 0) return 0
        val cutoff = nowMs() - keepDays * 24L * 3600 * 1000
        return items.purgeTombstones(uid, cutoff)
    }

    /**
     * 把整个档案导成一个 JSON 字符串。
     *
     * ── 为什么导出的是 payload 原文 ────────────────────────────────
     *
     * payload 就是同步时传的那份 JSON，字段和语义跟服务端完全一致。
     * 如果重新序列化一遍领域对象，等于把「今天这份代码怎么理解这些字段」
     * 固化进备份：以后加了字段、改了默认值、删了字段，旧备份再读就缺东西。
     * 原文最忠实，而且导出文件本身就能被别的工具直接读。
     */
    suspend fun exportAll(): String = withContext(Dispatchers.IO) {
        val rows = items.listAll(uid)
        val arr = JsonArray(
            rows.map { e ->
                JsonObject(
                    linkedMapOf(
                        "kind" to JsonPrimitive(e.kind),
                        "id" to JsonPrimitive(e.id),
                        "rev" to JsonPrimitive(e.rev),
                        "updatedAt" to JsonPrimitive(e.clientUpdatedAt),
                        "payload" to (
                            runCatching { json.parseToJsonElement(e.payload) }.getOrNull()
                                ?: JsonObject(emptyMap())
                            ),
                    )
                )
            }
        )
        JsonObject(
            linkedMapOf(
                "app" to JsonPrimitive("ocvault"),
                /* 格式版本：以后格式变了，读的人能据此判断怎么解 */
                "format" to JsonPrimitive(1),
                "exportedAt" to JsonPrimitive(nowMs()),
                "count" to JsonPrimitive(rows.size),
                "items" to arr,
            )
        ).toString()
    }

    /**
     * 把一条墓碑压成列表能显示的样子。
     *
     * 不解整份 payload：回收站不需要字段内容，逐条反序列化整份记录等于白花 CPU。
     * 标题为空时**不在这里兜底成中文**（那是 UI 的事，Repo 没有 Context 也没有
     * 文风开关），留空字符串让界面用 `label_untitled` 之类的 key 补。
     */
    private fun trashOf(e: ItemEntity): TrashItem {
        val root = runCatching { json.parseToJsonElement(e.payload) as? JsonObject }.getOrNull()
        fun str(key: String): String = (root?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
        return when (e.kind) {
            Kind.Oc.wire -> TrashItem(e.id, e.kind, str("name"), str("subtitle"), e.updatedAt)
            Kind.World.wire -> TrashItem(e.id, e.kind, str("title"), str("category"), e.updatedAt)
            Kind.Project.wire -> TrashItem(e.id, e.kind, str("name"), str("summary"), e.updatedAt)
            Kind.Relation.wire -> TrashItem(e.id, e.kind, str("type"), "", e.updatedAt)
            Kind.Question.wire, Kind.QuestionQueue.wire ->
                TrashItem(e.id, e.kind, str("text"), "", e.updatedAt)
            Kind.Answer.wire -> TrashItem(e.id, e.kind, str("question"), str("text"), e.updatedAt)
            else -> TrashItem(e.id, e.kind, "", "", e.updatedAt)
        }
    }

    /**
     * 恢复一条已删记录。
     *
     * ── 为什么必须单独开一条路，不能走 save* ──────────────────────
     *
     * [write] 的第一句就是「墓碑一律拒写」，那是为了堵「删了又冒出来」的
     * 写入路径竞争。恢复是**唯一**合法的复活，所以必须显式绕开那道闸，
     * 并且两个字段都不能动：
     *
     * · **rev 保持不变**。服务端那次删除已经把 rev 自增过，本地 rev 与服务端
     *   一致，下次 push 的 baseRev 才对得上。把 rev 清零等于伪造一条新记录，
     *   服务端会判 rev 冲突，用户平白多一个冲突条。
     * · **dirty = true**。不置脏，同步器根本不会看这条记录一眼，界面恢复了、
     *   云端还是墓碑，换台设备又消失。
     *
     * 推送成功后服务端把 `deleted` 列改回 0 并再自增一次 rev；拉回来的
     * `rec.rev > prev.rev`，[applyRemote] 正常接受，不需要任何特判。
     */
    suspend fun restoreItem(id: String): Boolean = db.withTransaction {
        val cur = items.get(uid, id) ?: return@withTransaction false
        if (!cur.deleted) return@withTransaction true
        val ts = nowMs()
        items.upsert(cur.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts))
        true
    }

    /** 删除 = 墓碑。绝不留一个 DELETE 让人手滑 */
    suspend fun delete(id: String) = items.tombstone(uid, id, nowMs())

    /**
     * 题目的删除是例外：内置题不进库，自定义题删了就该消失。
     * 仍然打墓碑，只是列表查询已经过滤掉了。
     */
    suspend fun deleteQuestion(id: String) = items.tombstone(uid, id, nowMs())

    /** 删一条回答。和题库一样走墓碑，否则下次同步会把它从服务端又拉回来 */
    suspend fun deleteAnswer(id: String) = items.tombstone(uid, id, nowMs())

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

    /**
     * 用一份**合并后**的 payload 结束冲突。
     *
     * 和 [resolveConflict] 的区别：那个是「二选一」，这里的结果两边都不等于 ——
     * 作者逐字段挑过。
     *
     * 两个字段不能省：
     * - `rev = serverRev`：合并基于服务端那份，下次推送的 baseRev 必须对上它，
     *   否则一推又被判冲突。
     * - `dirty = true`：合并结果是**没推过**的新内容，必须让同步送上去。
     */
    suspend fun resolveConflictWith(conflict: ConflictEntity, payload: String) {
        val prev = items.get(uid, conflict.itemId) ?: run {
            conflicts.markResolved(conflict.id)
            return
        }
        items.upsert(
            prev.copy(
                rev = conflict.serverRev,
                serverSeq = conflict.serverSeq,
                payload = payload,
                dirty = true,
                updatedAt = nowMs(),
            )
        )
        conflicts.markResolved(conflict.id)
    }

    /* ------------------------- 企划 ------------------------- */

    suspend fun listProjects(): List<Project> =
        items.listKind(uid, Kind.Project.wire)
            .mapNotNull { decodeProject(it) }
            .sortedBy { it.createdAt }

    /** 一次性读全部世界条目（不订阅）。级联删除要拿全树 */
    suspend fun listWorlds(): List<WorldEntry> =
        items.listKind(uid, Kind.World.wire).mapNotNull { decodeWorld(it) }

    /**
     * 全局搜索：跨企划、跨类型。
     *
     * ── 为什么放在 Repo，而不是让 VM 去筛它那三个 Flow ──────────────
     *
     * VM 里 `ocs` / `worlds` / `relations` 都是**当前企划**的 Flow。搜索要的是
     * 全部 ——「我记得写过一条叫『血月』的设定，忘了在哪个企划」正是搜索存在的
     * 理由。所以这里一次性读全量（`listKind` 不订阅），解码放在 Default 线程，
     * 返回已排好序的命中；VM 只负责把关键词传下来、把结果发出去。
     *
     * 关键词为空返回空列表，不做「列出全部」：一屏几百条结果没有意义，
     * 而且那会让「搜索」退化成「又一份列表」。
     */
    suspend fun searchAll(keyword: String, limitPerKind: Int = 30): List<SearchHit> =
        withContext(Dispatchers.Default) {
            val q = keyword.trim()
            if (q.isEmpty()) return@withContext emptyList()

            val projectNames = listProjects().associate { it.id to it.name }
            fun proj(id: String) = projectNames[id].orEmpty()

            val ocRows = items.listKind(uid, Kind.Oc.wire).mapNotNull { decodeOc(it) }
            val ocNames = ocRows.associate { it.id to it.name }

            val ocHits = ocRows.asSequence()
                .mapNotNull { oc ->
                    val hitField = oc.fields.firstOrNull { it.value.contains(q, true) }
                    when {
                        oc.name.contains(q, true) ->
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId))
                        oc.subtitle.contains(q, true) ->
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId))
                        oc.tags.any { it.contains(q, true) } ->
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.tags.joinToString(" · "), proj(oc.projectId))
                        hitField != null ->
                            SearchHit(
                                oc.id, Kind.Oc.wire, oc.name,
                                "${hitField.name}：${clip(hitField.value, q)}",
                                proj(oc.projectId),
                            )
                        else -> null
                    }
                }
                .take(limitPerKind)
                .toList()

            val worldHits = items.listKind(uid, Kind.World.wire).mapNotNull { decodeWorld(it) }
                .asSequence()
                .mapNotNull { w ->
                    when {
                        w.title.contains(q, true) ->
                            SearchHit(w.id, Kind.World.wire, w.title, w.category, proj(w.projectId))
                        w.content.contains(q, true) ->
                            SearchHit(w.id, Kind.World.wire, w.title, clip(w.content, q), proj(w.projectId))
                        w.tags.any { it.contains(q, true) } ->
                            SearchHit(w.id, Kind.World.wire, w.title, w.tags.joinToString(" · "), proj(w.projectId))
                        else -> null
                    }
                }
                .take(limitPerKind)
                .toList()

            val relHits = items.listKind(uid, Kind.Relation.wire).mapNotNull { decodeRelation(it) }
                .asSequence()
                .mapNotNull { r ->
                    val a = ocNames[r.fromId].orEmpty()
                    val b = ocNames[r.toId].orEmpty()
                    /*
                     * 关系没有「标题」。用「甲 — 类型 → 乙」当标题：搜出来的
                     * 结果必须能一眼看出这是谁和谁，否则两行「宿敌」没法区分。
                     */
                    val title = if (a.isNotBlank() || b.isNotBlank()) {
                        "${a.ifBlank { "?" }} — ${r.type} → ${b.ifBlank { "?" }}"
                    } else {
                        r.type
                    }
                    when {
                        r.typeList.any { it.contains(q, true) } ->
                            SearchHit(r.id, Kind.Relation.wire, title, r.note, proj(r.projectId))
                        r.note.contains(q, true) ->
                            SearchHit(r.id, Kind.Relation.wire, title, clip(r.note, q), proj(r.projectId))
                        r.fromView.contains(q, true) || r.toView.contains(q, true) ->
                            SearchHit(
                                r.id, Kind.Relation.wire, title,
                                clip(if (r.fromView.contains(q, true)) r.fromView else r.toView, q),
                                proj(r.projectId),
                            )
                        else -> null
                    }
                }
                .take(limitPerKind)
                .toList()
            /*
             * 文章。原来 searchAll 只扫角色 / 世界 / 关系 —— 搜索结果里
             * 一篇文章都不出现，而文章恰恰是写得最多、最需要被找回来的东西。
             * 但它一出现就要考虑「正文可能很长」：预览必须用 clip() 取命中词
             * 前后一小截，整段塞进列表行会撑爆。
             */
            val articleHits = items.listKind(uid, Kind.Article.wire)
                .mapNotNull { decodeArticle(it) }
                .asSequence()
                .filter {
                    it.title.contains(q, true) ||
                        it.body.contains(q, true) ||
                        it.allTags.any { t -> t.contains(q, true) }
                }
                .map { a ->
                    SearchHit(
                        a.id,
                        Kind.Article.wire,
                        /* 标题空的时候拿正文开头顶上，否则搜索结果是一条空行 */
                        a.title.ifBlank { a.body.trim().take(16) },
                        clip(a.body, q),
                        proj(a.projectId),
                    )
                }
                .take(limitPerKind)
                .toList()
            ocHits + worldHits + relHits + articleHits
        }

    /** 取命中词前后各一小截，别把整段背景故事塞进列表 */
    private fun clip(text: String, q: String, radius: Int = 24): String {
        val at = text.indexOf(q, ignoreCase = true)
        if (at < 0) return text.take(radius * 2).replace('\n', ' ')
        val from = (at - radius).coerceAtLeast(0)
        val to = (at + q.length + radius).coerceAtMost(text.length)
        val body = text.substring(from, to).replace('\n', ' ')
        return (if (from > 0) "…" else "") + body + (if (to < text.length) "…" else "")
    }

    /**
     * 保证至少有一个企划，并顺手把「没有归属」的数据挂进去。
     *
     * 这是从「没有企划概念」的版本升级过来的唯一迁移动作。因为所有字段都在
     * payload 的 JSON 里、表结构一个字节没动，所以不需要 Room Migration，
     * 只要把老记录的 projectId 补上。
     *
     * 每次启动都跑一遍 —— 用户手动删光了企划、或者某条数据因为异常没有归属，
     * 都能自愈。
     */
    suspend fun ensureProjectScope(): String {
        var projects = listProjects()
        if (projects.isEmpty()) {
            val auto = Project(name = "我的企划", summary = "第一次打开时自动创建")
            saveProject(auto)
            projects = listOf(auto)
        }
        val pid = projects.first().id
        adoptOrphans(pid)
        return pid
    }

    /**
     * 把 projectId 为空的数据挂到指定企划下。
     *
     * ── 为什么先 count 一遍 ────────────────────────────────────
     *
     * 这件事只在「从没有企划概念的版本升级上来」时需要做一次。做完之后
     * 新写的数据都带 projectId，每次冷启动却还是会把几百条记录逐一
     * `decode` 一遍去找孤儿 —— 那是纯浪费，而且正好压在启动路径上。
     *
     * 先用一次 LIKE 数一下（只扫 TEXT，不解析 JSON），为 0 就直接返回。
     */
    private suspend fun adoptOrphans(projectId: String) {
        if (items.countOrphans(uid, Kind.Oc.wire) > 0) {
            items.listKind(uid, Kind.Oc.wire).forEach { e ->
                val oc = decodeOc(e) ?: return@forEach
                if (oc.projectId.isBlank()) saveOc(oc.copy(projectId = projectId))
            }
        }
        if (items.countOrphans(uid, Kind.World.wire) > 0) {
            items.listKind(uid, Kind.World.wire).forEach { e ->
                val w = decodeWorld(e) ?: return@forEach
                if (w.projectId.isBlank()) saveWorld(w.copy(projectId = projectId))
            }
        }
        if (items.countOrphans(uid, Kind.Relation.wire) > 0) {
            items.listKind(uid, Kind.Relation.wire).forEach { e ->
                val r = decodeRelation(e) ?: return@forEach
                if (r.projectId.isBlank()) saveRelation(r.copy(projectId = projectId))
            }
        }
    }

    /**
     * 删企划 = 把它下面的东西一起打墓碑。
     *
     * 只删企划本身会留下「孤儿角色」：它们在列表里看不见，但还占着库、
     * 将来还会被同步推上去。级联删更符合直觉，代价是 UI 必须二次确认。
     */
    suspend fun deleteProject(projectId: String) {
        items.listKind(uid, Kind.Oc.wire).forEach { e ->
            if (decodeOc(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.World.wire).forEach { e ->
            if (decodeWorld(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.Relation.wire).forEach { e ->
            if (decodeRelation(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        /*
         * 文章和写作统计也必须一起删。
         *
         * 原来这里只处理角色 / 世界 / 关系 —— 删掉一个企划之后，它名下的
         * 文章还在库里、还在同步，只是列表按 projectId 过滤看不到。那是
         * 一批永远够不着的孤儿记录：占空间、跟着 push 走、换设备也在，
         * 而且回收站里也翻不到（回收站按 kind 筛选后同样按企划显示）。
         */
        items.listKind(uid, Kind.Article.wire).forEach { e ->
            if (decodeArticle(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.WritingLog.wire).forEach { e ->
            if (decodeWritingLog(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.tombstone(uid, projectId, nowMs())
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

    /* ------------------------- 同步（M3） ------------------------- */

    /** 待推送的本地改动，按 updatedAt 升序 —— 先改的先推，冲突时行为更可预期 */
    suspend fun dirtyItems(): List<ItemEntity> = items.dirtyOf(uid)

    /** 取原始行（不解码成领域对象）。同步层要的是 payload 字符串本身 */
    suspend fun rawItem(id: String): ItemEntity? = items.get(uid, id)

    /**
     * 推送被判冲突，但两边内容其实一样 —— 直接对齐 rev，不当冲突记。
     *
     * ── 这种「假冲突」怎么来的 ────────────────────────────────
     *
     * 服务端判冲突只看 `baseRev !== 当前 rev`，不看内容。而请求可能**已经送达
     * 服务端并被处理、只是响应在回程丢了**（超时、切网、进程被杀）：
     *
     *   push(baseRev=1, 内容X) → 服务端 rev 变 2、存下 X → 响应丢失
     *   重试 push(baseRev=1, 内容X) → 服务端 rev=2 ≠ 1 → 判冲突
     *
     * 此时服务端存的就是客户端这份内容。用户打开冲突列表，看到两个一模一样的
     * 版本互相「冲突」，还得点一次「保留哪份」——选哪个结果都一样。
     *
     * 判据用扁平 map 而不是字符串：同一份数据在不同次序列化里键序可能不同，
     * 字符串比会漏掉真正相同的两份。
     */
    suspend fun adoptIfSameContent(local: ItemEntity, server: SyncRecord): Boolean {
        if (local.deleted != server.deleted) return false
        val a = PayloadDelta.flat(local.payload)
        val b = PayloadDelta.flat(server.payload.toString())
        if (a.isEmpty() && b.isEmpty()) return false
        if (a != b) return false
        items.upsert(
            local.copy(rev = server.rev, serverSeq = server.serverSeq, dirty = false)
        )
        return true
    }

    /**
     * 清掉「两边内容其实一样」的历史冲突。
     *
     * 修复之前，服务端只看 rev 判冲突，客户端也不复查内容 —— 一批假冲突已经
     * 记在用户库里了。用户升级后如果还得手动逐条点「保留哪份」，等于没修好。
     *
     * 同步开始时跑一次，幂等。
     */
    suspend fun purgeIdenticalConflicts(): Int {
        var n = 0
        conflicts.listOpen().forEach { c ->
            val a = PayloadDelta.flat(c.localPayload)
            val b = PayloadDelta.flat(c.serverPayload)
            if (a.isNotEmpty() && a == b) {
                conflicts.markResolved(c.id)
                n++
            }
        }
        return n
    }

    /** 推送成功：回填服务端分配的 rev / serverSeq，并退出 dirty 队列 */
    suspend fun markPushed(id: String, rev: Int, serverSeq: Long) {
        val prev = items.get(uid, id) ?: return
        items.upsert(prev.copy(rev = rev, serverSeq = serverSeq, dirty = false))
    }

    /**
     * 把服务端的一条变更落到本地。返回 true 表示本地数据真的变了。
     *
     * 三种情况刻意不覆盖：
     *
     * 1. **本地有未推改动（dirty）** —— 覆盖会把作者刚写的东西吃掉。
     *    留着，等推送时由服务端判冲突，两份都能被看见。
     * 2. **服务端 rev 不比本地大** —— 说明这条已经在本地了（多半是自己
     *    刚推上去的回音），只推进 serverSeq 让游标能往前走。
     * 3. 本地没有 → 直接落，dirty = false。
     *
     * 注意情形 1 和 2 也要推进 serverSeq：游标不前进，下次 pull 又会拿到
     * 同一条，同步会卡在原地反复空转。
     */
    /**
     * 把一条远端记录落到本地。
     *
     * 「谁赢」的规则全部在 [MergePolicy.decide] 里 —— 这里只负责按决定写库。
     * 原来四个 if 散在这个函数里，每个都是某次「删了又冒出来」之后补的。
     */
    suspend fun applyRemote(rec: SyncRecord): Boolean = db.withTransaction {
        /*
         * 读 + 判 + 写必须在同一个事务里。
         *
         * 分开做的话有时间窗：读完 prev、判定「本地不 dirty，可以覆盖」，
         * 然后在这个判断和 upsert 之间，用户编辑触发的那次 saveArticle
         * 抢先写进来（dirty = true）—— 紧接着这次覆盖就把它抹掉，而且不报错。
         * 丢的是最多 800ms 的输入，用户只会觉得「刚打的字没了」。
         *
         * [write] 早就这么干了（墓碑检查在事务内二次确认），这里补上同一道保障。
         * Room 的写事务是串行的，事务内 get 到的 dirty 和随后的 upsert 之间
         * 插不进第三条写。
         */
        val remotePayload = rec.payload.toString()
        val prev = items.get(uid, rec.id)

        when (MergePolicy.decide(prev, rec)) {
            MergeDecision.Insert -> {
                items.upsert(
                    ItemEntity(
                        ownerUid = uid,
                        id = rec.id,
                        kind = rec.kind,
                        rev = rec.rev,
                        serverSeq = rec.serverSeq,
                        deleted = rec.deleted,
                        payload = remotePayload,
                        clientUpdatedAt = rec.clientUpdatedAt,
                        updatedAt = rec.updatedAt,
                        dirty = false,
                    )
                )
                true
            }

            /*
             * 保留本地：内容一个字不动，只把游标位置推过去。
             *
             * serverSeq 必须推进，否则这条会被反复拉下来、每轮都走一次同样的
             * 判断。但只「推进」不「覆盖」—— 乱序到达时远端的 seq 可能比本地
             * 还小，退回去会让游标倒退。
             */
            is MergeDecision.KeepLocal -> {
                if (prev != null && rec.serverSeq > prev.serverSeq) {
                    items.upsert(prev.copy(serverSeq = rec.serverSeq))
                }
                false
            }

            MergeDecision.TakeRemote -> {
                val base = prev
                if (base == null) {
                    false
                } else {
                    items.upsert(
                        base.copy(
                            kind = rec.kind,
                            rev = rec.rev,
                            serverSeq = rec.serverSeq,
                            deleted = rec.deleted,
                            payload = remotePayload,
                            clientUpdatedAt = rec.clientUpdatedAt,
                            updatedAt = rec.updatedAt,
                            dirty = false,
                        )
                    )
                    true
                }
            }
        }
    }

    /**
     * 记一次冲突。
     *
     * 本地行会被置成 `dirty = false`：否则每次同步都会撞上同一个冲突，
     * 用户的冲突列表会无限膨胀。本地那份并没有丢 —— 它躺在
     * [ConflictEntity.localPayload] 里，等作者自己选。
     */
    suspend fun recordConflict(local: ItemEntity, server: SyncRecord) {
        conflicts.insert(
            ConflictEntity(
                id = "${local.id}@${server.rev}",
                itemId = local.id,
                kind = local.kind,
                localPayload = local.payload,
                serverPayload = server.payload.toString(),
                serverRev = server.rev,
                serverSeq = server.serverSeq,
                createdAt = nowMs(),
                resolved = false,
            )
        )
        items.upsert(local.copy(dirty = false))
    }

    suspend fun syncCursor(): Long = syncState.get(uid)?.since ?: 0L

    /** 拉完一批后推进游标。since 必须单调递增，回退会导致重复拉 */
    suspend fun savePulled(since: Long, at: Long) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(
            prev.copy(
                since = maxOf(prev.since, since),
                lastPullAt = at,
                lastError = "",
            )
        )
    }

    suspend fun savePushed(at: Long) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(prev.copy(lastPushAt = at, lastError = ""))
    }

    /** 同步失败只记一句话，不抛给 UI —— 离线是常态，不是错误状态 */
    suspend fun saveSyncError(message: String) {
        val prev = syncState.get(uid) ?: SyncStateEntity(ownerUid = uid)
        syncState.upsert(prev.copy(lastError = message.take(300)))
    }

    suspend fun clearResolvedConflicts() = conflicts.clearResolved()

    /**
     * 「都留」：本地版本另存成一条新记录，原条目采用服务端版本。
     *
     * 通用做法 —— 只改 JSON 里的 `id`，再给标题加个「（副本）」后缀，
     * 其余字段原样保留。这条规则对六种 kind 都成立，不必为每种实体
     * 写一遍拷贝逻辑，也不会因为将来加了新 kind 就漏掉。
     *
     * 副本走 `dirty = true`、`rev = 0`，下次同步作为全新记录推上去，
     * 服务端会分配 rev=1，和原条目互不相干。
     *
     * 为什么必须「都留」而不是二选一：作者可能上午改了弱点、下午改了
     * 年龄，两台设备各自同步了其中一半。让他二选一，等于逼他放弃另一半。
     */
    suspend fun keepBothConflicts(conflict: ConflictEntity) {
        val obj = runCatching {
            json.parseToJsonElement(conflict.localPayload) as? JsonObject
        }.getOrNull()

        if (obj != null) {
            val copyId = newId()
            val map = obj.toMutableMap()
            map["id"] = JsonPrimitive(copyId)

            /*
             * 标题加后缀。不加的话列表里会并排出现两条一模一样的记录，
             * 作者根本分不出哪条是副本，也就失去了「都留」的意义。
             */
            val nameKey = when {
                map["name"] != null -> "name"
                map["title"] != null -> "title"
                else -> null
            }
            if (nameKey != null) {
                val base = (map[nameKey] as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (base.isNotBlank()) map[nameKey] = JsonPrimitive("$base（副本）")
            }

            items.upsert(
                ItemEntity(
                    ownerUid = uid,
                    id = copyId,
                    kind = conflict.kind,
                    rev = 0,
                    serverSeq = 0,
                    deleted = false,
                    payload = JsonObject(map).toString(),
                    clientUpdatedAt = nowMs(),
                    updatedAt = nowMs(),
                    dirty = true,
                )
            )
        }

        /* 原条目采用服务端的版本 */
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
        conflicts.markResolved(conflict.id)
    }

    /* ------------------------- 版本历史（M3） ------------------------- */

    /** 给 UI 显示的一行历史 */
    data class VersionInfo(
        val seq: Int,
        val serverRev: Int,
        val createdAt: Long,
        /** 这一版动了几处（set + del 的路径数）。锚点是完整 map 的大小 */
        val changed: Int,
        val anchor: Boolean,
    )

    /** 版本列表，新的在前 */
    suspend fun versionHistory(itemId: String): List<VersionInfo> =
        versions.list(uid, itemId).map { v ->
            val changed = if (v.anchor) {
                PayloadDelta.decodeAnchor(v.data).size
            } else {
                val p = PayloadDelta.decodePatch(v.data)
                p.set.size + p.del.size
            }
            VersionInfo(
                seq = v.seq,
                serverRev = v.serverRev,
                createdAt = v.createdAt,
                changed = changed,
                anchor = v.anchor,
            )
        }.reversed()

    /** 某一版还原出来的完整 payload。null = 历史缺失 */
    suspend fun payloadAt(itemId: String, seq: Int): String? =
        replay(versions.list(uid, itemId), seq)?.second

    /**
     * 回滚到某一版。
     *
     * 回滚**本身也是一次编辑**：记一条新历史、把条目标成 dirty。
     * 不做「擦掉中间历史」式的回滚 —— 历史应当只增不减，否则
     * 「我刚才到底滚到哪一版了」就永远说不清。
     */
    suspend fun restoreVersion(itemId: String, seq: Int): Boolean {
        val chain = versions.list(uid, itemId)
        val target = replay(chain, seq)?.second ?: return false
        val prev = items.get(uid, itemId) ?: return false
        if (prev.payload == target) return true

        recordVersion(itemId, prev.rev, prev.payload, target)
        items.upsert(
            prev.copy(
                payload = target,
                dirty = true,
                updatedAt = nowMs(),
            )
        )
        return true
    }

    /** 记一版。只在 [write] 检测到内容真的变了时调用 */
    private suspend fun recordVersion(
        itemId: String,
        serverRev: Int,
        prevPayload: String?,
        newPayload: String,
    ) {
        val last = versions.last(uid, itemId)
        val seq = (last?.seq ?: 0) + 1
        val newMap = PayloadDelta.flat(newPayload)

        /*
         * 锚点只有两种情况：这是第一条历史，或者上一篇根本不存在（首次保存）。
         * 其余一律存增量 —— 一条增量通常几百字节，完整 payload 有 1-3KB，
         * 差一个数量级。
         */
        val anchor = last == null || prevPayload == null
        val data = if (anchor) {
            PayloadDelta.encodeAnchor(newMap)
        } else {
            PayloadDelta.encodePatch(
                PayloadDelta.diff(PayloadDelta.flat(prevPayload), newMap)
            )
        }

        versions.upsert(
            ItemVersionEntity(
                ownerUid = uid,
                itemId = itemId,
                seq = seq,
                serverRev = serverRev,
                anchor = anchor,
                data = data,
                template = if (anchor) newPayload else "",
                createdAt = nowMs(),
            )
        )
        trimHistory(itemId)
    }

    /**
     * 修剪历史。
     *
     * 坑在锚点：删掉第一版之后剩下的全是「相对上一版」的增量，
     * 但它们的上一版已经没了 —— 整条链断掉，之后所有版本都还原不出来。
     *
     * 所以删之前先把新首条的内容算出来，删完立刻把它重写成锚点。
     * 顺序反了就是永久性数据损坏。
     */
    private suspend fun trimHistory(itemId: String) {
        val all = versions.list(uid, itemId)
        val keep = ItemVersionEntity.MAX_VERSIONS_PER_ITEM
        if (all.size <= keep) return

        val dropCount = all.size - keep
        val dropped = all.take(dropCount)
        val remaining = all.drop(dropCount)
        if (remaining.isEmpty()) return

        val promoted = if (remaining.first().anchor) {
            null
        } else {
            replay(all, remaining.first().seq)?.let { (map, payload) ->
                remaining.first().copy(
                    anchor = true,
                    data = PayloadDelta.encodeAnchor(map),
                    template = payload,
                )
            }
        }

        versions.dropThrough(uid, itemId, dropped.last().seq)
        promoted?.let { versions.upsert(it) }
    }

    /**
     * 从链首走到 [targetSeq]，返回 (扁平 map, 完整 payload)。
     *
     * 走链的代价：最多 30 次 map 合并。一次历史列表顶多调用两三次，
     * 完全够用 —— 比维护「相对锚点的累积 delta」简单得多。
     */
    private fun replay(
        chain: List<ItemVersionEntity>,
        targetSeq: Int,
    ): Pair<Map<String, String>, String>? {
        var map: Map<String, String>? = null
        var template = ""

        for (v in chain) {
            if (v.seq > targetSeq) break
            val cur = map
            map = when {
                v.anchor -> {
                    template = v.template
                    PayloadDelta.decodeAnchor(v.data)
                }

                cur != null -> PayloadDelta.apply(cur, PayloadDelta.decodePatch(v.data))

                // 锚点已不在链里（数据损坏 / 极老版本），后面全部无法还原
                else -> null
            }
        }

        val m = map ?: return null
        return m to PayloadDelta.rebuild(template, m)
    }

    /* ------------------------- 内部 ------------------------- */

    /**
     * [history] = 要不要进版本表。默认 true；文章传 false（理由见 [saveArticle]）。
     *
     * 返回值 = 这次到底写进去了没有。墓碑拦截和事务内的二次检查都会让它
     * 返回 false —— 调用方靠这个判断「要不要顺手记一笔字数」（见 [saveArticle]）。
     */
    private suspend fun write(
        id: String,
        kind: Kind,
        payload: String,
        history: Boolean = true,
    ): Boolean {
        val prev = items.get(uid, id)

        /*
         * 已经打了墓碑的记录，拒绝写入。
         *
         * ── 这是在修一个真实 bug：「删了之后瞬间再冒出来」 ──────────
         *
         * 删除按钮按下后，编辑页立刻 onBack()，而 deleteOc 和
         * onDispose 里的「最后一道保险保存」是两个独立的协程 —— 谁先落库
         * 取决于调度。如果保存后到，write 会把 deleted 写回 false，
         * 记录当场复活。
         *
         * 堵在 write 这一层而不是只改调用方：删除路径不止一条
         * （delete / deleteProject 级联 / deleteQuestion），而且任何
         * 迟到的防抖保存都会走这里。漏一条就继续冒。
         *
         * 代价：目前没有「恢复已删记录」的功能，所以这个拒绝不会挡住
         * 任何正常写入。将来真要做还原，得单独开一条恢复路径，
         * 而不是让普通的 save 把墓碑冲掉。
         */
        if (prev?.deleted == true) return false

        val ts = nowMs()

        /*
         * 真正的写入包在一个数据库事务里，事务内再查一次墓碑。
         *
         * 上面那句 `if (prev?.deleted == true) return` 只是一次快速失败 ——
         * 它读到的 prev 是**几微秒之前**的快照，而读和写之间还隔着记版本、
         * 算时间戳这些 IO。用户的删除完全可能恰好落在这中间：那一刻判断
         * 已经过时，upsert 就把墓碑冲掉了。这才是「删了又冒出来」的真身 ——
         * 不是谁的逻辑写错，是两条写入路径交错。
         *
         * Room 的写事务是串行的：事务内 get 到的 deleted 和随后的 upsert
         * 之间不可能插进一条 tombstone。
         */
        val written = db.withTransaction {
            if (items.get(uid, id)?.deleted == true) {
                false
            } else {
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
                true
            }
        }

        /*
         * 历史只在两件事同时成立时记：真的写进去了，且内容确实变了。
         *
         * 顺序不能反。先记版本再写，遇到墓碑被拦下时就会留下一条指向
         * 「一次没有发生的改动」的版本 —— 历史里凭空多出一版，点开跟上一版
         * 一模一样。
         */
        if (history && written && prev?.payload != payload) {
            recordVersion(id, prev?.rev ?: 0, prev?.payload, payload)
        }
        return written
    }

    /*
     * 反序列化一律 runCatching。
     *
     * 一条坏数据不该让整页打不开 —— 最坏情况是「这个人显示不出来」，
     * 而不是「App 一进列表就闪退」。真出问题时在 Logcat 里能看见是哪条。
     */
    private fun decodeOc(e: ItemEntity): Oc? =
        runCatching { json.decodeFromString(Oc.serializer(), e.payload) }.getOrNull()

    private fun decodeProject(e: ItemEntity): Project? =
        runCatching { json.decodeFromString(Project.serializer(), e.payload) }.getOrNull()

    private fun decodeArticle(e: ItemEntity): Article? =
        runCatching { json.decodeFromString(Article.serializer(), e.payload) }.getOrNull()

    private fun decodeWritingLog(e: ItemEntity): WritingLog? =
        runCatching { json.decodeFromString(WritingLog.serializer(), e.payload) }.getOrNull()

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

/**
 * 回收站里的一行。
 *
 * `title` / `subtitle` 可能是空字符串 —— 空标题不是错误（新建之后没填名字就删掉
 * 也很常见），显示时由界面用 i18n key 兜底。Repo 不碰文案：它没有 Resource，
 * 也不知道用户开关的是白话还是雅言。
 */
data class TrashItem(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val at: Long,
)

/**
 * 一条搜索命中。
 *
 * `kind` 决定点进去跳到哪个编辑页；`title` 是列表主文案（关系没有标题，用
 * 「甲 — 类型 → 乙」拼）；`snippet` 是命中片段，已经裁到 ~50 字。
 *
 * 三样东西都在 Repo 里算好，UI 只负责摆：把「主标题 + 一行说明 + 一个类型标签」
 * 这种排版逻辑复制三遍（角色/设定/关系各一份）是 bug 的温床。
 */
data class SearchHit(
    val id: String,
    val kind: String,
    val title: String,
    val snippet: String,
    val project: String,
)