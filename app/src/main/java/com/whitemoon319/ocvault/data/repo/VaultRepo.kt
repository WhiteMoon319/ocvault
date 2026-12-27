package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ConflictPreview
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.DayOrderChange
import com.whitemoon319.ocvault.data.model.PendingEdit
import com.whitemoon319.ocvault.data.model.SceneIndex
import com.whitemoon319.ocvault.data.model.inVolume
import com.whitemoon319.ocvault.data.model.directory
import com.whitemoon319.ocvault.data.model.work
import com.whitemoon319.ocvault.data.model.allTags
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.connects
import com.whitemoon319.ocvault.data.model.TypeCatalog
import com.whitemoon319.ocvault.data.model.TypePlan
import com.whitemoon319.ocvault.data.model.BondIndex
import com.whitemoon319.ocvault.data.model.DialogueLink
import com.whitemoon319.ocvault.data.model.DialogueSource
import com.whitemoon319.ocvault.data.model.addLink
import com.whitemoon319.ocvault.data.model.withoutLink
import kotlinx.coroutines.flow.distinctUntilChanged
import com.whitemoon319.ocvault.data.model.EventLinks
import com.whitemoon319.ocvault.data.model.invalidatedBonds
import com.whitemoon319.ocvault.data.model.matchedDetail
import com.whitemoon319.ocvault.data.model.sourcesUnchanged
import com.whitemoon319.ocvault.data.model.RelationView
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.ReignIndex
import com.whitemoon319.ocvault.data.model.reignsId
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.DateChange
import com.whitemoon319.ocvault.data.model.DateResult
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.replaceWorkEvent
import com.whitemoon319.ocvault.data.model.withSource
import com.whitemoon319.ocvault.data.model.editWork
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.WorldPacket
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.roleplay.ArchiveRead
import com.whitemoon319.ocvault.data.roleplay.CharacterArchive
import com.whitemoon319.ocvault.data.roleplay.CharacterSource
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.roleplay.authorCasting
import com.whitemoon319.ocvault.data.roleplay.ruleKey
import com.whitemoon319.ocvault.data.roleplay.normalized
import com.whitemoon319.ocvault.data.roleplay.validFor
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.matchingSection
import com.whitemoon319.ocvault.data.model.mergeWorldDraft
import com.whitemoon319.ocvault.data.model.sectionInUse
import com.whitemoon319.ocvault.data.model.WorldTree
import com.whitemoon319.ocvault.data.model.WorldIndex
import com.whitemoon319.ocvault.data.model.evidenceHash
import com.whitemoon319.ocvault.data.model.WorldNote
import com.whitemoon319.ocvault.data.model.TargetKind
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.model.logId
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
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
    internal val syncStore = SyncStore(db, uid)
    internal val groups = GroupStore(db, uid, ::appendChapter) { id, kind, payload ->
        write(id, kind, payload, history = false)
    }
    internal val roleplay = RoleplayStore(db, uid) { id, kind, payload ->
        write(id, kind, payload, history = false)
    }
    val versionStore = VersionHistory(db, uid, syncStore)

    private val json = Json {
        ignoreUnknownKeys = true   // 远端加了新字段，旧版本客户端不能崩
        encodeDefaults = true
        explicitNulls = false
    }

    internal val worldFiles = WorldFiles(db, uid, json, { file, recovering ->
        val tree = WorldTree(listWorlds().filter { it.projectId == file.projectId })
        liveProject(file.projectId) && (tree.rootById[file.ownerId] != file.rootId) == recovering &&
            !conflicts.hasOpen(file.rootId) && !conflicts.hasOpen(file.ownerId)
    }) { id, kind, payload -> write(id, kind, payload, history = false) }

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

    /** 关系图视图记录。按创建时间排序，顺序不随编辑筛选而变化。 */
    fun observeRelationViews(projectId: String? = null): Flow<List<RelationView>> =
        items.observeKind(uid, Kind.RelationView.wire).map { rows ->
            rows.mapNotNull { decodeRelationView(it) }
                .filter { projectId == null || it.projectId == projectId }
                .sortedWith(compareBy({ it.createdAt }, { it.id }))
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

    fun observeOpenConflicts(): Flow<List<ConflictPreview>> =
        conflicts.observeOpen(uid).distinctUntilChanged().flowOn(Dispatchers.Default)

    fun observeOpenConflictCount(): Flow<Int> =
        conflicts.observeOpenCount().flowOn(Dispatchers.Default)

    fun observeSyncState(): Flow<SyncStateEntity?> =
        syncState.observe(uid).flowOn(Dispatchers.Default)

    suspend fun getArticle(id: String): Article? =
        items.get(uid, id)?.takeIf { !it.deleted && it.kind == Kind.Article.wire }?.let { decodeArticle(it) }

    internal suspend fun editDirectory(projectId: String, edit: (Project) -> Project?): Boolean = db.withTransaction {
        if (conflicts.hasOpen(projectId)) return@withTransaction false
        val project = items.get(uid, projectId)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(::decodeProject) ?: return@withTransaction false
        val next = edit(project) ?: return@withTransaction false
        if (next != project) saveProject(next)
        true
    }

    private suspend fun validLinks(next: Article, previous: Article? = null): Boolean {
        val pid = next.projectId
        val project = items.get(uid, pid)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(::decodeProject) ?: return false
        if (next.workId != null && next.workId != previous?.workId &&
            (project.work(next.workId) == null || conflicts.hasOpen(pid))) return false
        if (next.eventId != null && next.eventId != previous?.eventId &&
            (conflicts.hasOpen(timelineId(pid)) || loadTimeline(pid).events.none { it.id == next.eventId })) return false
        if (next.scenes != previous?.scenes.orEmpty()) {
            if (conflicts.hasOpen(pid) || next.scenes.any { it.id.isBlank() || it.title.isBlank() } ||
                next.scenes.distinctBy { it.id }.size != next.scenes.size) return false
            val before = previous?.scenes.orEmpty().associateBy { it.id }
            var axis: SceneIndex? = null
            for (scene in next.scenes) {
                val old = before[scene.id]
                val event = scene.eventId
                if (event != null && event != old?.eventId) {
                    val sources = axis ?: SceneIndex(editableTimeline(pid) ?: return false).also { axis = it }
                    if (!sources.has(event)) return false
                }
                val who = scene.viewpointId
                if (who != null && who != old?.viewpointId) {
                    val oc = items.get(uid, who)?.takeIf { !it.deleted && it.kind == Kind.Oc.wire }?.let(::decodeOc)
                    if (oc?.projectId != pid || oc.id != who || conflicts.hasOpen(who)) return false
                }
                val quote = scene.quote
                if (quote != null && quote != old?.quote &&
                    authorQuotes(items, pid, quote).none { it.source == quote }) return false
            }
        }
        for (id in next.linkedOcIds - previous?.linkedOcIds.orEmpty().toSet()) {
            val oc = items.get(uid, id)?.takeIf { !it.deleted && it.kind == Kind.Oc.wire }?.let(::decodeOc)
            if (oc?.projectId != pid) return false
        }
        return true
    }

    private suspend fun atEndOfVolume(draft: Article): Article {
        val last = items.listKind(uid, Kind.Article.wire).asSequence().mapNotNull(::decodeArticle)
            .filter { it.id != draft.id && it.inVolume(draft.projectId, draft.workId, draft.book) }
            .maxOfOrNull { it.order } ?: -1
        return draft.copy(order = last + 1)
    }

    internal suspend fun appendChapter(draft: Article): Boolean = db.withTransaction {
        if (items.get(uid, draft.id) != null || !validLinks(draft)) return@withTransaction false
        saveArticle(atEndOfVolume(draft), countWords = false)
        true
    }

    // A recovery copy may contain dangling references. Preserve them for repair, but
    // never create a chapter under a deleted project or overwrite an existing item.
    internal suspend fun appendArticleCopy(draft: Article): Boolean = db.withTransaction {
        val project = items.get(uid, draft.projectId)
        if (project == null || project.deleted || project.kind != Kind.Project.wire ||
            items.get(uid, draft.id) != null) return@withTransaction false
        saveArticle(atEndOfVolume(draft), countWords = false)
        getArticle(draft.id) != null
    }

    internal suspend fun changeVolume(
        projectId: String, from: String, to: String, workId: String?, expectedIds: Set<String>,
    ): Boolean = db.withTransaction {
        if (projectId.isBlank() || from.isBlank() || from == to || conflicts.hasOpen(projectId)) return@withTransaction false
        val project = items.get(uid, projectId)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(::decodeProject) ?: return@withTransaction false
        if (workId != null && project.work(workId) == null) return@withTransaction false
        val chapters = items.listKind(uid, Kind.Article.wire).mapNotNull(::decodeArticle)
            .filter { it.projectId == projectId && it.workId == workId }
        val directory = project.directory(workId, chapters)
        if (directory.none { it.name == from } || directory.any { it.name == to }) return@withTransaction false
        val affected = volumeChanges(chapters, from, to)
        if (affected.map { it.id }.toSet() != expectedIds || affected.any { conflicts.hasOpen(it.id) })
            return@withTransaction false
        affected.forEach { saveArticle(it, countWords = false) }
        val next = project.changeVolume(from, to, workId)
        if (project != next) saveProject(next)
        true
    }

    internal suspend fun reorderArticles(expected: List<Article>, ids: List<String>): Boolean = db.withTransaction {
        val first = expected.firstOrNull() ?: return@withTransaction false
        if (!liveProject(first.projectId)) return@withTransaction false
        val articles = items.listKind(uid, Kind.Article.wire).mapNotNull(::decodeArticle)
        val changed = checkedReorder(articles, expected, ids) ?: return@withTransaction false
        if ((expected + changed).any { conflicts.hasOpen(it.id) }) return@withTransaction false
        for (article in changed) saveArticle(article, countWords = false)
        true
    }

    internal suspend fun updateChapter(
        expected: Article, next: Article, fromEditor: Boolean = false,
    ): Article? = db.withTransaction {
        val current = getArticle(expected.id) ?: return@withTransaction null
        if (expected.id != next.id || expected.projectId != next.projectId ||
            current != expected || conflicts.hasOpen(expected.id)) return@withTransaction null
        if (!validLinks(next, expected)) return@withTransaction null
        val moved = next.workId != expected.workId || next.book != expected.book
        val saved = if (moved) atEndOfVolume(next) else next
        saveArticle(saved, countWords = fromEditor)
        getArticle(saved.id)
    }

    internal suspend fun trashDraft(expected: Article, draft: Article): Boolean = db.withTransaction {
        val saved = updateChapter(expected, draft, fromEditor = true) ?: return@withTransaction false
        items.tombstone(uid, saved.id, nowMs())
        true
    }

    internal suspend fun createWorkOc(pid: String, workId: String): String? = db.withTransaction {
        val blank = Oc.blank(pid).copy(name = "")
        if (!editDirectory(pid) { project ->
                project.work(workId) ?: return@editDirectory null
                project.editWork(workId) { it.withSource(false, blank.id, true) }
                    .takeIf { blank.id in it.work(workId)?.ocIds.orEmpty() }
            }) return@withTransaction null
        saveOc(blank)
        blank.id
    }

    suspend fun getOc(id: String): Oc? = items.get(uid, id)?.let { decodeOc(it) }

    suspend fun getRelation(id: String): Relation? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.Relation.wire }?.let(::decodeRelation)?.takeIf { it.id == id }

    suspend fun getWorld(id: String): WorldEntry? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.World.wire }?.let(::decodeWorld)?.takeIf { it.id == id }

    /* --------------------------- 写 --------------------------- */

    suspend fun saveProject(project: Project) {
        val next = project.copy(updatedAt = nowMs())
        write(next.id, Kind.Project, json.encodeToString(Project.serializer(), next))
    }

    // Only explicit visibility edits and era migration own these rules.
    suspend fun saveOc(oc: Oc) = db.withTransaction {
        val current = items.get(uid, oc.id)
        if (current == null) writeOc(oc)
        else if (!current.deleted && current.kind == Kind.Oc.wire) {
            val stored = decodeOc(current) ?: return@withTransaction
            writeOc(oc.withStoredVisibility(stored))
        }
    }

    private suspend fun writeOc(oc: Oc) {
        val next = oc.copy(updatedAt = nowMs())
        write(next.id, Kind.Oc, json.encodeToString(Oc.serializer(), next))
    }

    internal suspend fun changeVisibility(
        expected: CharacterArchive, at: SliceAnchor, key: String, rule: PlayVisibility,
    ): Boolean = db.withTransaction {
        val current = CharacterSource(db, uid).current(expected.project.id, expected.subject.id)
        if (current !is ArchiveRead.Ready || current.archive != expected) return@withTransaction false
        val cast = expected.authorCasting(at) ?: return@withTransaction false
        if (cast.options.none { it.ruleKey == key } ||
            !SliceClock(expected.timeline.eras, at).valid(rule.from, rule.until) ||
            (rule.partnerId != null && cast.contacts.none { it.id == rule.partnerId })) return@withTransaction false
        // Archive projections deliberately omit the avatar and gallery. Edit the original row.
        val original = getOc(expected.subject.id) ?: return@withTransaction false
        val rules = if (rule == PlayVisibility()) original.playVisibility - key
            else original.playVisibility + (key to rule)
        writeOc(original.copy(playVisibility = rules))
        true
    }

    internal val bodyArchive = BodyArchive(db, this)

    /** 正文独立留存每日终稿与里程碑，避免把每次自动保存写进字段增量表。 */
    suspend fun saveArticle(a: Article, countWords: Boolean = true) = db.withTransaction {
        /*
         * 读旧值以保留旧稿并计算「这次写了多少字」。
         *
         * 800ms 自动保存一次，所以这个多出来的读有代价 —— 但它是码字统计
         * 唯一准确的来源。靠「每天存一次总字数快照再相减」会在「昨天没打开
         * App」时算错，还得处理跨设备。
         */
        val prev = getArticle(a.id)
        if (prev != null && a.copy(updatedAt = prev.updatedAt) == prev) return@withTransaction
        val next = a.copy(updatedAt = nowMs())
        val written = write(
            next.id,
            Kind.Article,
            json.encodeToString(Article.serializer(), next),
            history = false,
        )
        if (!written) return@withTransaction
        bodyArchive.record(prev, next)
        /* 只记正增长；删改不扣（理由见 WritingLog 的注释）。副本不算 */
        if (!countWords) return@withTransaction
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

    private suspend fun liveProject(id: String): Boolean {
        val row = items.get(uid, id) ?: return false
        return !row.deleted && row.kind == Kind.Project.wire && !conflicts.hasOpen(id)
    }

    internal suspend fun createWorld(entry: WorldEntry): Boolean = db.withTransaction {
        if (!liveProject(entry.projectId) || items.get(uid, entry.id) != null) return@withTransaction false
        val parent = entry.parentId
        if (parent != null && (getWorld(parent)?.projectId != entry.projectId || conflicts.hasOpen(parent)))
            return@withTransaction false
        saveWorld(entry)
        true
    }

    internal suspend fun editWorld(base: WorldEntry, draft: WorldEntry): Boolean = db.withTransaction {
        val live = getWorld(base.id) ?: return@withTransaction false
        if (!liveProject(live.projectId) || conflicts.hasOpen(live.id)) return@withTransaction false
        val next = live.mergeWorldDraft(base, draft) ?: return@withTransaction false
        if (!validWorldChange(live, next)) return@withTransaction false
        if (next != live) saveWorld(next)
        true
    }

    internal suspend fun restoreWorldVersion(id: String, seq: Int, expected: String): Boolean = db.withTransaction {
        val live = getWorld(id) ?: return@withTransaction false
        if (!liveProject(live.projectId) || conflicts.hasOpen(id)) return@withTransaction false
        val raw = versionStore.payloadAt(id, seq) ?: return@withTransaction false
        val next = runCatching { json.decodeFromString(WorldEntry.serializer(), raw) }.getOrNull()
            ?: return@withTransaction false
        if (!validWorldChange(live, next)) return@withTransaction false
        // A pre-section version has no sections field. Write an explicit empty list so that
        // the server can distinguish deliberate restoration from an outdated serializer.
        if (live.sections.isNotEmpty() && next.sections.isEmpty() && "sections" !in
            (json.parseToJsonElement(raw) as JsonObject)) {
            val row = items.get(uid, id) ?: return@withTransaction false
            if (!row.canRestoreFromPreview(expected)) return@withTransaction false
            return@withTransaction write(id, Kind.World, json.encodeToString(WorldEntry.serializer(), next))
        }
        versionStore.restoreVersion(id, seq, expected)
    }

    private suspend fun validWorldChange(live: WorldEntry, next: WorldEntry): Boolean {
        if (next.id != live.id || next.projectId != live.projectId) return false
        if (next.founded != live.founded || next.ended != live.ended) {
            val eras = editableTimeline(live.projectId)?.eras ?: return false
            if (!SliceClock(eras, SliceAnchor(Stamp(year=1))).valid(next.founded, next.ended)) return false
        }
        if (next.parentId != live.parentId) {
            val tree = WorldTree(listWorlds().filter { it.projectId == live.projectId })
            if (tree.leavesRoot(live.id, next.parentId) && tree.hasLinkedMaterial(live.id,
                    items.listKind(uid, Kind.WorldNote.wire).mapNotNull(::worldNote),
                    items.listKind(uid, Kind.WorldFile.wire).mapNotNull(worldFiles::decode))) return false
            if (!tree.canMove(live.id, next.parentId) ||
                (next.parentId != null && conflicts.hasOpen(next.parentId))) return false
        }
        val removed = live.sections.map { it.key } - next.sections.map { it.key }.toSet()
        if (removed.isNotEmpty()) {
            val timeline = editableTimeline(live.projectId) ?: return false
            if (removed.any { timeline.sectionInUse(live.id, it) }) return false
        }
        return true
    }

    private fun reigns(row: ItemEntity): CountryReigns? = runCatching {
        json.decodeFromString(CountryReigns.serializer(), row.payload)
    }.getOrNull()?.takeIf { row.kind == Kind.CountryReigns.wire && it.id == row.id && it.validIdentity() }

    internal fun observeReigns() = items.observeKind(uid, Kind.CountryReigns.wire).map { rows ->
        rows.mapNotNull(::reigns)
    }.flowOn(Dispatchers.Default)

    /** Reject stale editors, including an offline first creation overtaken by another device. */
    internal suspend fun saveReigns(expected: CountryReigns?, next: CountryReigns, axis: Timeline): Boolean =
        db.withTransaction {
            val pid = next.projectId
            if (!next.validIdentity() || pid != axis.projectId || !liveProject(pid) ||
                getWorld(next.countryId)?.projectId != pid || conflicts.hasOpen(next.countryId) ||
                conflicts.hasOpen(next.id)) return@withTransaction false
            val row = items.get(uid, next.id)
            if (row != null && (row.deleted || expected == null || reigns(row) != expected) ||
                row == null && expected != null) return@withTransaction false
            val live = editableTimeline(pid) ?: return@withTransaction false
            if (live.eras != axis.eras) return@withTransaction false
            val index = ReignIndex(next, live.eras)
            if (!index.canSaveOver(expected)) return@withTransaction false
            val previous = expected?.periods.orEmpty().associateBy { it.id }
            val events = live.events.associateBy { it.id }
            for (period in next.periods) {
                val old = previous[period.id]
                if (period == old) continue
                if (period in index.invalid) return@withTransaction false
                if ((period.sourceId != old?.sourceId || period.start != old?.start) &&
                    period.sourceChanged(events, live.eras)) return@withTransaction false
                val ruler = period.rulerId
                if (ruler != null && ruler != old?.rulerId) {
                    val person = items.get(uid, ruler) ?: return@withTransaction false
                    if (person.deleted || person.kind != Kind.Oc.wire || conflicts.hasOpen(ruler) ||
                        decodeOc(person)?.projectId != pid) return@withTransaction false
                }
            }
            write(next.id, Kind.CountryReigns,
                json.encodeToString(CountryReigns.serializer(), next.copy(updatedAt = nowMs())), history = false)
        }

    private suspend fun editableTimeline(pid: String): Timeline? {
        val tid = timelineId(pid)
        if (conflicts.hasOpen(tid)) return null
        val row = items.get(uid, tid) ?: return Timeline(projectId = pid)
        if (row.deleted || row.kind != Kind.Timeline.wire) return null
        return runCatching { json.decodeFromString(Timeline.serializer(), row.payload) }.getOrNull()
            ?.takeIf { it.projectId == pid && it.eras.isNotEmpty() }
    }

    private suspend fun livePair(r: Relation): Boolean {
        if (r.fromId == r.toId || !liveProject(r.projectId)) return false
        for (id in listOf(r.fromId, r.toId)) {
            val row = items.get(uid, id) ?: return false
            if (row.deleted || row.kind != Kind.Oc.wire || conflicts.hasOpen(id)) return false
            val person = decodeOc(row) ?: return false
            if (person.id != id || person.projectId != r.projectId) return false
        }
        return true
    }

    internal suspend fun createRelation(r: Relation, firstForPair: Boolean = false): Boolean = db.withTransaction {
        // The empty-state shortcut must not race a retry, rotation or a sync. The graph still allows parallel edges.
        if (firstForPair && items.listKind(uid, Kind.Relation.wire).any { row ->
                val other = decodeRelation(row)
                other?.projectId == r.projectId && other.connects(r.fromId, r.toId)
            }) return@withTransaction false
        if (r.dialogueLinks.isNotEmpty() || r.id.isBlank() || items.get(uid, r.id) != null || conflicts.hasOpen(r.id) || !livePair(r))
            return@withTransaction false
        val axis = editableTimeline(r.projectId) ?: return@withTransaction false
        if (BondIndex(axis).history(r).issue != null) return@withTransaction false
        saveRelation(r)
        true
    }

    // A missing person must not prevent deliberately removing a dangling link.
    internal suspend fun deleteRelation(expected: Relation): Boolean = db.withTransaction {
        if (conflicts.hasOpen(expected.id) || !liveProject(expected.projectId) || getRelation(expected.id) != expected)
            return@withTransaction false
        delete(expected.id)
        true
    }

    internal suspend fun updateRelation(expected: Relation, draft: Relation, shown: Timeline): Relation? =
        db.withTransaction {
            val pid = draft.projectId
            if (draft.dialogueLinks != expected.dialogueLinks || draft.id != expected.id ||
                pid != expected.projectId || draft.fromId != expected.fromId ||
                draft.toId != expected.toId || !livePair(draft) || conflicts.hasOpen(draft.id) ||
                getRelation(draft.id) != expected) return@withTransaction null
            val live = editableTimeline(pid) ?: return@withTransaction null
            if (!expected.sourcesUnchanged(shown, live) || !draft.sourcesUnchanged(shown, live))
                return@withTransaction null
            val index = BondIndex(live)
            // Old invalid links remain repairable; a valid record must never become invalid by editing.
            if (index.history(draft).issue != null && index.history(expected).issue == null) return@withTransaction null
            saveRelation(draft)
            getRelation(draft.id)
        }

    /** Version previews are untrusted: recheck endpoints, the relation revision and source dates. */
    internal suspend fun restoreRelationVersion(
        expected: Relation, seq: Int, preview: String, shown: Timeline,
    ): Relation? = db.withTransaction {
        val id = expected.id
        if (getRelation(id) != expected || conflicts.hasOpen(id) || !livePair(expected)) return@withTransaction null
        val raw = versionStore.payloadAt(id, seq) ?: return@withTransaction null
        val target = runCatching { json.decodeFromString(Relation.serializer(), raw) }.getOrNull()
            ?: return@withTransaction null
        val axis = editableTimeline(expected.projectId) ?: return@withTransaction null
        if (target.id != id || target.projectId != expected.projectId || target.fromId != expected.fromId ||
            target.toId != expected.toId || !target.sourcesUnchanged(shown, axis) ||
            BondIndex(axis).history(target).issue != null) return@withTransaction null
        // Restoring a past phase must neither undo a withdrawal nor drop newer author links.
        if (target.dialogueLinks != expected.dialogueLinks) {
            if (items.get(uid, id)?.canRestoreFromPreview(preview) != true) return@withTransaction null
            saveRelation(target.copy(dialogueLinks = expected.dialogueLinks))
        } else if (!versionStore.restoreVersion(id, seq, preview)) return@withTransaction null
        getRelation(id)
    }

    private suspend fun liveQuoteTarget(r: Relation) = !conflicts.hasOpen(r.id) && livePair(r) && getRelation(r.id) == r

    internal fun observeWritingQuotes(pid: String, source: DialogueSource? = null) =
        db.invalidationTracker.createFlow("oc_item", "oc_conflict").map {
            db.withTransaction {
                if (!liveProject(pid)) emptyList() else authorQuotes(items, pid, source)
                    .filter { source == null || it.source == source }
            }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    internal fun observeQuotes(request: QuoteRequest) = db.invalidationTracker.createFlow("oc_item", "oc_conflict").map {
        db.withTransaction {
            val r = request.relation
            if (!liveQuoteTarget(r)) return@withTransaction QuoteShelf(false)
            val live = editableTimeline(r.projectId)
            if (live == null || !request.accepts(live)) return@withTransaction QuoteShelf(true)
            QuoteShelf(true, favorites(items, r))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    internal suspend fun linkQuote(request: QuoteRequest, quote: FavoriteQuote, side: String): Boolean = db.withTransaction {
        val r = request.relation
        val target = request.target ?: return@withTransaction false
        if (!liveQuoteTarget(r)) return@withTransaction false
        val live = editableTimeline(r.projectId) ?: return@withTransaction false
        if (!request.accepts(live) || quote !in favorites(items, r, quote.source)) return@withTransaction false
        val next = r.addLink(target, side, quote.source) ?: return@withTransaction false
        saveRelation(next)
        true
    }

    /** Missing source, phase or date must never trap a reference. No chat is read or changed. */
    internal suspend fun unlinkQuote(r: Relation, link: DialogueLink): Boolean = db.withTransaction {
        if (!liveQuoteTarget(r)) return@withTransaction false
        val next = r.withoutLink(link) ?: return@withTransaction false
        saveRelation(next)
        true
    }

    suspend fun saveRelation(relation: Relation) {
        val next = relation.copy(updatedAt = nowMs())
        write(next.id, Kind.Relation, json.encodeToString(Relation.serializer(), next))
    }

    suspend fun getRelationView(id: String): RelationView? =
        items.get(uid, id)
            ?.takeIf { !it.deleted && it.kind == Kind.RelationView.wire }
            ?.let(::decodeRelationView)

    /**
     * 保存一条关系图视图。不写版本历史 —— 视图配置不是正文，筛选每点一次
     * 记一版只会把版本列表淹没。
     */
    suspend fun saveRelationView(view: RelationView) {
        val next = view.copy(updatedAt = nowMs())
        write(next.id, Kind.RelationView, json.encodeToString(RelationView.serializer(), next), history = false)
    }

    /**
     * 读-改-写放在同一事务里，连续筛选操作不会互相覆盖。
     * 视图已删除（墓碑）或不存在时返回 false。
     */
    internal suspend fun updateRelationView(id: String, transform: (RelationView) -> RelationView): Boolean =
        db.withTransaction {
            val current = getRelationView(id) ?: return@withTransaction false
            val next = transform(current).copy(
                id = current.id,
                projectId = current.projectId,
                createdAt = current.createdAt,
            )
            /* updatedAt 由外层时间决定；比较前抹平，避免「只有时间变了」也写库 */
            if (next.copy(updatedAt = current.updatedAt) == current) return@withTransaction true
            write(
                id,
                Kind.RelationView,
                json.encodeToString(RelationView.serializer(), next.copy(updatedAt = nowMs())),
                history = false,
            )
        }

    suspend fun saveQuestion(question: Question) {
        write(question.id, Kind.Question, json.encodeToString(Question.serializer(), question))
    }

    /** Check the destination in the same transaction as a new answer, including after sync. */
    internal suspend fun recordAnswer(answer: AnswerLog): Boolean = db.withTransaction {
        if (answer.projectId.isNotBlank()) {
            val project = items.get(uid, answer.projectId)
            if (project == null || project.deleted || project.kind != Kind.Project.wire) return@withTransaction false
        }
        if (answer.ocId.isNotBlank()) {
            val row = items.get(uid, answer.ocId)
            if (row == null || row.deleted || row.kind != Kind.Oc.wire) return@withTransaction false
            val oc = decodeOc(row) ?: return@withTransaction false
            if (oc.id != answer.ocId || oc.projectId != answer.projectId || oc.name != answer.ocName)
                return@withTransaction false
        }
        write(answer.id, Kind.Answer, json.encodeToString(AnswerLog.serializer(), answer))
    }

    suspend fun saveAnswer(answer: AnswerLog) {
        write(answer.id, Kind.Answer, json.encodeToString(AnswerLog.serializer(), answer))
    }

    /** Validate all inputs before the first write. Never let a stale preview select new rows. */
    internal suspend fun saveTypePlan(shown: TypePlan): Boolean = db.withTransaction {
        val pid = shown.projectId
        if (pid.isBlank() || !liveProject(pid) || conflicts.hasOpen(SETTINGS_ID)) return@withTransaction false
        val row = items.get(uid, SETTINGS_ID)
        val stored = if (row == null) Settings(ownerUid = uid) else {
            if (row.deleted || row.kind != Kind.Setting.wire) return@withTransaction false
            runCatching { json.decodeFromString(Settings.serializer(), row.payload) }.getOrNull()
                ?: return@withTransaction false
        }
        // Sync reload keeps the project open on this device, not the remote device's current id.
        val current = stored.copy(currentProjectId = shown.before.currentProjectId)
        if (current != shown.before) return@withTransaction false
        val relations = mutableListOf<Relation>()
        val views = mutableListOf<RelationView>()
        for (item in items.archiveCandidates(uid, pid, listOf(Kind.Relation.wire, Kind.RelationView.wire))) {
            if (item.kind == Kind.Relation.wire) {
                val r = decodeRelation(item) ?: return@withTransaction false
                if (r.projectId != pid) continue
                if (r.id != item.id) return@withTransaction false
                relations.add(r)
            } else {
                val v = decodeRelationView(item) ?: return@withTransaction false
                if (v.projectId != pid) continue
                if (v.id != item.id) return@withTransaction false
                views.add(v)
            }
        }
        val plan = TypeCatalog(pid, current, relations, views).plan(shown.edit)
        if (plan == null || plan != shown) return@withTransaction false
        if (plan.relations.any { conflicts.hasOpen(it.id) || !livePair(it) } ||
            plan.views.any { conflicts.hasOpen(it.id) }) return@withTransaction false
        for (r in plan.relations) saveRelation(plan.change(r))
        for (v in plan.views) saveRelationView(plan.change(v))
        saveSettings(plan.applyTo(stored))
        true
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

    private fun worldNote(row: ItemEntity): WorldNote? =
        runCatching { json.decodeFromString(WorldNote.serializer(), row.payload) }
            .onFailure { reportUnreadable(row) }.getOrNull()?.takeIf { it.id == row.id && it.validShape() }

    internal fun observeWorldNotes() = items.observeKind(uid, Kind.WorldNote.wire).map { rows ->
        rows.mapNotNull(::worldNote)
    }.flowOn(Dispatchers.Default)

    private suspend fun validNote(n: WorldNote): Boolean {
        if (!n.validShape() || !liveProject(n.projectId)) return false
        val root = getWorld(n.rootId) ?: return false
        if (root.projectId != n.projectId || root.parentId != null) return false
        val timeline = editableTimeline(n.projectId) ?: return false
        val docs = listOfNotNull(n.sourceId, n.targetId.takeIf { n.target == TargetKind.Article }).distinct()
        val actors = listOfNotNull(n.targetId.takeIf { n.target == TargetKind.Oc })
        val entries = listWorlds().filter { it.projectId == n.projectId }
        val byId = entries.associateBy { it.id }
        val seen = mutableSetOf<String>()
        for (id in listOfNotNull(n.ownerId, n.targetId.takeIf { n.target == TargetKind.World })) {
            var cursor: String? = id
            while (cursor != null && seen.add(cursor)) {
                if (conflicts.hasOpen(cursor)) return false
                cursor = byId[cursor]?.parentId
            }
        }
        for (id in docs + actors) {
            val row = items.get(uid, id) ?: return false
            if (row.deleted || conflicts.hasOpen(id) ||
                row.kind != (if (id in docs) Kind.Article else Kind.Oc).wire) return false
        }
        val scopedEvent = n.target == TargetKind.Event || n.eventId != null
        val sources = if (scopedEvent) items.listKind(uid,Kind.Article.wire).mapNotNull(::decodeArticle)
            else docs.mapNotNull { getArticle(it) }
        val other = if (scopedEvent) items.listKind(uid,Kind.WorldNote.wire).mapNotNull(::worldNote)
            .filter { it.rootId != n.rootId } else emptyList()
        return WorldIndex(root, entries, actors.mapNotNull { getOc(it) }, sources, timeline, other).issue(n) == null
    }

    /** Recheck the exact references before transmission and again in the approval transaction. */
    internal suspend fun worldSourcesCurrent(rootId: String, packet: WorldPacket): Boolean = db.withTransaction {
        val axis = packet.axis
        val expected = packet.used
        val notes = packet.notes
        val article = packet.article
        if (!liveProject(axis.projectId) ||
            editableTimeline(axis.projectId)?.copy(updatedAt = axis.updatedAt) != axis) return@withTransaction false
        val rows = listWorlds().filter { it.projectId == axis.projectId }.associateBy { it.id }
        val roots = WorldTree(rows.values.toList()).rootById
        val blocked = conflicts.openIds().toSet()
        val checked = mutableSetOf<String>()
        for (entry in expected) {
            if (rows[entry.id] != entry || roots[entry.id] != rootId) return@withTransaction false
            var id: String? = entry.id
            while (id != null && checked.add(id)) {
                if (id in blocked) return@withTransaction false
                id = rows[id]?.parentId
            }
        }
        if (article != null && (article.id in blocked || article.projectId != axis.projectId ||
            getArticle(article.id) != article)) return@withTransaction false
        for (person in packet.subjects) if (person.id in blocked || items.get(uid,person.id)?.let {
            it.deleted || it.kind != Kind.Oc.wire || decodeOc(it) != person
        } != false) return@withTransaction false
        for (doc in packet.docs) if (doc.id in blocked || getArticle(doc.id) != doc) return@withTransaction false
        for (item in notes) {
            val current = items.get(uid, item.id)
            if (current == null || current.deleted || item.id in blocked || current.kind != Kind.WorldNote.wire ||
                item.rootId != rootId || worldNote(current) != item || !item.confirmed) return@withTransaction false
            item.sourceId?.let { id ->
                if (id in blocked || getArticle(id)?.evidenceHash() != item.sourceHash) return@withTransaction false
            }
            item.targetId?.let { id ->
                if (id in blocked) return@withTransaction false
                if (item.target == TargetKind.Oc || item.target == TargetKind.Article) {
                    val target = items.get(uid, id)
                    if (target == null || target.deleted) return@withTransaction false
                }
            }
        }
        val root = rows[rootId] ?: return@withTransaction false
        val kinds = listOf(Kind.Oc, Kind.WorldNote, Kind.Article).map { it.wire }
        val sources = items.archiveCandidates(uid,axis.projectId,kinds).groupBy { it.kind }
        val records = sources[Kind.WorldNote.wire].orEmpty().mapNotNull(::worldNote)
        val people = sources[Kind.Oc.wire].orEmpty().mapNotNull(::decodeOc)
        val documents = sources[Kind.Article.wire].orEmpty().mapNotNull(::decodeArticle)
        packet.matches(WorldIndex(root,rows.values.toList(),people,documents,axis,records))
    }

    internal suspend fun approveWorld(batch: com.whitemoon319.ocvault.data.roleplay.WorldApproval): Timeline? =
        db.withTransaction {
            if (!worldSourcesCurrent(batch.rootId, batch.packet) ||
                batch.ids.any { items.get(uid,it) != null || conflicts.hasOpen(it) }) return@withTransaction null
            val axis = batch.axis
            val next = if (batch.events.isEmpty()) axis else
                axis.copy(events = axis.events + batch.events, updatedAt = nowMs())
            // Throw after the first write so even the last failed reference rolls back the entire batch.
            for (entry in batch.entries) check(createWorld(entry))
            for (person in batch.actors) writeOc(person)
            if (next !== axis) saveTimeline(next)
            for (n in batch.records) check(n.rootId == batch.rootId && n.projectId == axis.projectId &&
                n.confirmed && n.evidence.isNotEmpty() && changeWorldNote(null, n))
            next
        }

    internal suspend fun changeWorldNote(old: WorldNote?, next: WorldNote?, packet: WorldPacket? = null): Boolean = db.withTransaction {
        val n = next ?: old ?: return@withTransaction false
        val row = items.get(uid, n.id)
        if (conflicts.hasOpen(n.id) || !liveProject(n.projectId)) return@withTransaction false
        if (old == null && row != null || old != null && (old.id != n.id || old.projectId != n.projectId ||
                old.rootId != n.rootId || row == null || row.deleted || row.kind != Kind.WorldNote.wire ||
                worldNote(row) != old)) return@withTransaction false
        if (next == null) {
            items.tombstone(uid, n.id, nowMs())
        } else {
            if (!validNote(n)) return@withTransaction false
            if (n.cover && items.listKind(uid, Kind.WorldNote.wire).any { item ->
                    item.id != n.id && worldNote(item)?.let { it.cover && it.rootId == n.rootId } == true
                }) return@withTransaction false
            if (packet != null && (!n.confirmed || n.evidence.isEmpty() || !worldSourcesCurrent(n.rootId, packet)))
                return@withTransaction false
            write(n.id, Kind.WorldNote, json.encodeToString(WorldNote.serializer(), n), history = false)
        }
        true
    }

    private fun decodeNote(row: ItemEntity): KnowledgeNote? =
        runCatching { json.decodeFromString(KnowledgeNote.serializer(), row.payload).normalized() }.getOrNull()

    /** 编辑器打开后收到同步或删除时，拒绝用过期草稿覆盖新版本。 */
    internal suspend fun changeKnowledge(old: KnowledgeNote?, next: KnowledgeNote?): Boolean = db.withTransaction {
        val note = next ?: old ?: return@withTransaction false
        val existing = items.get(uid, note.id)
        if (old == null && existing != null) return@withTransaction false
        if (old != null && (old.id != note.id || old.ocId != note.ocId || old.projectId != note.projectId ||
                existing == null || existing.deleted || existing.kind != Kind.Knowledge.wire ||
                decodeNote(existing) != old)) return@withTransaction false
        val tid = timelineId(note.projectId)
        if (listOf(note.id, tid, note.projectId, note.ocId).any { conflicts.hasOpen(it) }) return@withTransaction false
        if (next == null) {
            items.tombstone(uid, note.id, nowMs())
            return@withTransaction true
        }
        val project = items.get(uid, note.projectId)
        val oc = items.get(uid, note.ocId)
        if (project == null || project.deleted || project.kind != Kind.Project.wire ||
            oc == null || oc.deleted || oc.kind != Kind.Oc.wire ||
            decodeOc(oc)?.projectId != note.projectId) return@withTransaction false
        val row = items.get(uid, tid)
        val timeline = if (row == null) Timeline(note.projectId) else {
            if (row.deleted || row.kind != Kind.Timeline.wire) return@withTransaction false
            runCatching { json.decodeFromString(Timeline.serializer(), row.payload) }.getOrNull()
                ?: return@withTransaction false
        }
        if (timeline.projectId != note.projectId || !note.fact.validFor(timeline)) return@withTransaction false
        write(note.id, Kind.Knowledge,
            json.encodeToString(KnowledgeNote.serializer(), note.copy(fact = note.fact.normalized())), history = false)
    }

    /**
     * 读一个企划的时间轴。没写过就返回一个空时间轴（带默认「公元」）。
     *
     * 读到空纪元表时补一个默认纪元：空 `eras` 会让所有「年」失去参照、所有计算
     * 返回 null，界面上就是一片空白 —— 与其让用户面对空白，不如给个默认起点。
     */
    suspend fun loadTimeline(projectId: String): Timeline {
        if (projectId.isBlank()) return Timeline()
        val loaded = items.get(uid, timelineId(projectId))?.takeUnless { it.deleted }?.let {
            runCatching { json.decodeFromString(Timeline.serializer(), it.payload) }.getOrNull()
        }
        val base = loaded ?: Timeline(projectId = projectId)
        return if (base.eras.isEmpty()) base.copy(eras = listOf(Timeline.DEFAULT_ERA)) else base
    }

    internal suspend fun saveEra(change: EraChange): Timeline? = db.withTransaction {
        val expected = change.shown
        val pid = expected.projectId
        if (pid.isBlank() || !liveProject(pid)) return@withTransaction null
        val current = editableTimeline(pid) ?: return@withTransaction null
        if (current.copy(updatedAt = expected.updatedAt) != expected) return@withTransaction null
        val migration = change.migration
        val kinds = if (migration == null) listOf(Kind.Relation) else
            listOf(Kind.Oc, Kind.Relation, Kind.World, Kind.Article, Kind.Knowledge, Kind.WorldNote)
        val rows = items.archiveCandidates(uid, pid, kinds.map { it.wire })
        val relations = rows.filter { it.kind == Kind.Relation.wire }.mapNotNull(::decodeRelation)
        if (!change.problems(relations).empty) return@withTransaction null
        val nextAxis = change.next.copy(updatedAt = nowMs())
        if (migration == null) {
            saveTimeline(nextAxis)
            return@withTransaction nextAxis
        }
        val writes = mutableListOf<suspend () -> Unit>()
        for (row in rows) {
            val count = writes.size
            when (row.kind) {
                Kind.Oc.wire -> decodeOc(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { writeOc(next) }
                }
                Kind.Relation.wire -> decodeRelation(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveRelation(next) }
                }
                Kind.World.wire -> decodeWorld(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveWorld(next) }
                }
                Kind.Article.wire -> decodeArticle(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveArticle(next, countWords = false) }
                }
                Kind.WorldNote.wire -> worldNote(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += {
                        write(row.id, Kind.WorldNote, json.encodeToString(WorldNote.serializer(), next), history = false)
                    }
                }
                Kind.Knowledge.wire -> decodeNote(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += {
                        write(row.id, Kind.Knowledge, json.encodeToString(KnowledgeNote.serializer(), next), history = false)
                    }
                }
            }
            if (writes.size != count && conflicts.hasOpen(row.id)) return@withTransaction null
        }
        writes.forEach { it() }
        saveTimeline(nextAxis)
        nextAxis
    }

    /** Re-read both the timeline and its references inside the same transaction as the write. */
    internal suspend fun saveDateChange(change: DateChange): Pair<DateResult, Timeline?> = db.withTransaction {
        val pid = change.shown.axis.projectId
        val live = DateReviewSource(db, uid).current(pid)
        val next = live?.let { change.apply(it) } ?: return@withTransaction DateResult.Stale to live?.axis
        val payload = json.encodeToString(Timeline.serializer(), next)
        // Leave room for the SQLite cursor row and sync envelope. Never truncate an older revision.
        if (payload.toByteArray().size > 1536 * 1024) return@withTransaction DateResult.TooLarge to null
        if (!write(timelineId(pid), Kind.Timeline, payload)) return@withTransaction DateResult.Stale to null
        DateResult.Saved to next
    }

    internal suspend fun saveDayOrder(change: DayOrderChange, onConflict: () -> Unit = {}): Timeline? = db.withTransaction {
        val pid = change.shown.projectId
        if (!liveProject(pid)) return@withTransaction null
        if (conflicts.hasOpen(pid) || conflicts.hasOpen(timelineId(pid))) {
            onConflict()
            return@withTransaction null
        }
        val live = editableTimeline(pid) ?: return@withTransaction null
        val next = change.apply(live)?.copy(updatedAt = nowMs()) ?: return@withTransaction null
        saveTimeline(next)
        next
    }

    internal suspend fun editPending(change: PendingEdit): Timeline? = db.withTransaction {
        val pid = change.shown.projectId
        if (!liveProject(pid)) return@withTransaction null
        val live = editableTimeline(pid) ?: return@withTransaction null
        val next = change.apply(live) ?: return@withTransaction null
        saveTimeline(next)
        next
    }

    /** Saving a new plot event and pinning it to a book must succeed together. */
    internal suspend fun saveWorkEvent(
        shown: Timeline, original: TimelineEvent?, event: TimelineEvent?, pinTo: String?, links: EventLinks,
    ): Timeline? = db.withTransaction {
        val pid = shown.projectId
        if (!liveProject(pid)) return@withTransaction null
        val timeline = editableTimeline(pid) ?: return@withTransaction null
        if (timeline.copy(updatedAt = shown.updatedAt) != shown) return@withTransaction null
        if (original != null && original.stamp != event?.stamp) {
            val rows = items.archiveCandidates(uid, pid, listOf(Kind.Relation.wire, Kind.CountryReigns.wire))
            val live = EventLinks.forEvent(pid, original.id,
                rows.filter { it.kind == Kind.Relation.wire }.mapNotNull(::decodeRelation),
                rows.filter { it.kind == Kind.CountryReigns.wire }.mapNotNull(::reigns))
            if (live != links || (live.relations.keys + live.reigns.keys).any { conflicts.hasOpen(it) })
                return@withTransaction null
            if (event != null && invalidatedBonds(timeline.eras, timeline.events, event.id, event.stamp,
                    live.relations.values).isNotEmpty()) return@withTransaction null
        }
        val next = timeline.replaceWorkEvent(original, event) ?: return@withTransaction null
        val project = items.get(uid, pid)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(::decodeProject) ?: return@withTransaction null
        if (pinTo != null) {
            if (event == null || conflicts.hasOpen(pid) || project.work(pinTo) == null) return@withTransaction null
            saveProject(project.editWork(pinTo) { it.withSource(true, event.id, true) })
        }
        saveTimeline(next)
        next
    }

    /** Never let a queued OC/era edit overwrite a batch or a sync that won the timeline lock. */
    internal suspend fun saveTimelineIfCurrent(expected: Timeline, next: Timeline): Boolean =
        db.withTransaction {
            if (next.projectId != expected.projectId || !liveProject(next.projectId)) return@withTransaction false
            val live = editableTimeline(next.projectId) ?: return@withTransaction false
            if (live.copy(updatedAt = expected.updatedAt) != expected) return@withTransaction false
            saveTimeline(next)
            true
        }

    internal suspend fun saveOcMoment(base: Oc, expected: Timeline, next: Timeline): Boolean = db.withTransaction {
        if (base.projectId != expected.projectId || conflicts.hasOpen(base.id)) return@withTransaction false
        val row = items.get(uid, base.id)?.takeIf { !it.deleted && it.kind == Kind.Oc.wire } ?: return@withTransaction false
        val current = decodeOc(row) ?: return@withTransaction false
        if (current.copy(updatedAt = base.updatedAt) != base) return@withTransaction false
        saveTimelineIfCurrent(expected, next)
    }

    internal suspend fun saveWorldMoment(base: WorldEntry, expected: Timeline, next: Timeline): Boolean =
        db.withTransaction {
            if (base.projectId != expected.projectId || next.projectId != expected.projectId ||
                !liveProject(base.projectId) || conflicts.hasOpen(base.id)) return@withTransaction false
            val current = getWorld(base.id) ?: return@withTransaction false
            if (current.copy(updatedAt = base.updatedAt) != base) return@withTransaction false
            saveTimelineIfCurrent(expected, next)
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
            .map { rows ->
                val groups = deletedChats(rows) + deletedGroupChats(rows)
                val grouped = groups.values.flatten().mapTo(hashSetOf()) { it.id }
                // Resolve only referenced people, including names still present in local tombstones.
                val bonds = rows.filter { it.kind == Kind.Relation.wire && it.payload != "{}" }
                    .mapNotNull(::decodeRelation).associateBy { it.id }
                val people = bonds.values.flatMap { listOf(it.fromId, it.toId) }.distinct().chunked(48)
                    .flatMap { items.getByIds(uid, it) }.filter { it.kind == Kind.Oc.wire && it.payload != "{}" }
                    .mapNotNull(::decodeOc).associateBy { it.id }
                rows.filterNot { it.payload == "{}" || it.id in grouped || it.kind == Kind.GroupLine.wire || it.kind == Kind.CountryReigns.wire }.map { row ->
                    val bond = bonds[row.id]
                    val item = if (bond == null) trashOf(row) else TrashItem(row.id, row.kind, bond.type,
                        relationTrashLabel(bond, people), row.updatedAt)
                    groups[row.id]?.let { turns ->
                        item.copy(turnIds = turns.mapTo(mutableSetOf()) { it.id })
                    } ?: item
                }
            }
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

    internal suspend fun writeUpgradeCopy(file: java.io.File) = db.writeUpgradeCopy(file)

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
    internal suspend fun exportAll(out: java.io.Writer) = db.withTransaction {
        val ids = items.exportIds(uid)
        out.write("{\"app\":\"ocvault\",\"format\":1,\"exportedAt\":${nowMs()},\"count\":${ids.size},\"items\":[")
        ids.forEachIndexed { i, id ->
            val e = checkNotNull(items.get(uid, id))
            if (i > 0) out.write(",")
            val payload = runCatching { json.parseToJsonElement(e.payload) }.getOrElse { JsonPrimitive(e.payload) }
            out.write(JsonObject(linkedMapOf("kind" to JsonPrimitive(e.kind), "id" to JsonPrimitive(id),
                "rev" to JsonPrimitive(e.rev), "updatedAt" to JsonPrimitive(e.clientUpdatedAt),
                "payload" to payload)).toString())
        }
        out.write("]}")
        out.flush()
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
    suspend fun restoreItem(id: String, expectedAt: Long? = null): Boolean = db.withTransaction {
        val cur = items.get(uid, id) ?: return@withTransaction false
        if (cur.kind in setOf(Kind.GroupRoom.wire, Kind.GroupLine.wire, Kind.CountryReigns.wire, Kind.RoleplaySession.wire, Kind.RoleplayTurn.wire, Kind.World.wire, Kind.WorldFile.wire, Kind.WorldPart.wire)) return@withTransaction false
        if (expectedAt != null && (cur.updatedAt != expectedAt || !cur.deleted)) return@withTransaction false
        if (cur.kind == Kind.WorldNote.wire) {
            val n = worldNote(cur) ?: return@withTransaction false
            if (conflicts.hasOpen(id) || !validNote(n)) return@withTransaction false
            if (n.cover && items.listKind(uid, Kind.WorldNote.wire).mapNotNull(::worldNote)
                .any { it.cover && it.rootId == n.rootId }) return@withTransaction false
        }
        if (!cur.deleted) return@withTransaction true
        if (cur.payload == "{}") return@withTransaction false
        if (cur.kind == Kind.Relation.wire) {
            val r = decodeRelation(cur) ?: return@withTransaction false
            if (r.id != id || conflicts.hasOpen(id) || !livePair(r)) return@withTransaction false
            val axis = editableTimeline(r.projectId) ?: return@withTransaction false
            if (BondIndex(axis).history(r).issue != null) return@withTransaction false
        }
        val ts = nowMs()
        items.upsert(cur.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts))
        true
    }

    /** Check every ancestor before restoring any row. Do not revive siblings or an entire project. */
    internal suspend fun restoreWorld(expected: TrashItem, asRoot: Boolean = false): Set<String>? = db.withTransaction {
        val rows = mutableListOf<ItemEntity>()
        val visited = mutableSetOf<String>()
        var id: String? = expected.id
        var project: String? = null
        while (id != null) {
            if (!visited.add(id) || conflicts.hasOpen(id)) return@withTransaction null
            val row = items.get(uid, id) ?: return@withTransaction null
            if (row.kind != Kind.World.wire || row.payload == "{}") return@withTransaction null
            if (id == expected.id && (!row.deleted || row.updatedAt != expected.at)) return@withTransaction null
            val entry = decodeWorld(row) ?: return@withTransaction null
            if (entry.id != id || (project != null && entry.projectId != project)) return@withTransaction null
            project = entry.projectId
            if (asRoot) {
                if (entry.parentId != null && (items.listKind(uid, Kind.WorldFile.wire).mapNotNull(worldFiles::decode)
                        .any { it.ownerId == entry.id } || items.listKind(uid, Kind.WorldNote.wire).mapNotNull(::worldNote)
                        .any { it.ownerId == entry.id || it.target == TargetKind.World && it.targetId == entry.id }))
                    return@withTransaction null
                rows.add(row.copy(payload = json.encodeToString(WorldEntry.serializer(), entry.copy(parentId = null))))
                break
            }
            if (row.deleted) rows.add(row)
            id = entry.parentId
        }
        if (project == null || !liveProject(project)) return@withTransaction null
        // Old tombstones can refer to an era deleted meanwhile. Restore the author's text,
        // then let diagnostics flag its dates. Invalid intervals never enter a dated snapshot.
        val ts = nowMs()
        // A reign table has no independent trash action. Restore only with its own entry.
        val pid = project
        val tables = rows.mapNotNull { items.get(uid, reignsId(pid, it.id)) }.filter { it.deleted }
        if (tables.any { conflicts.hasOpen(it.id) || reigns(it) == null }) return@withTransaction null
        rows.addAll(tables)
        rows.asReversed().forEach { items.upsert(it.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts)) }
        rows.mapTo(mutableSetOf()) { it.id }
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

    /** Compare BOTH sides of the displayed decision inside the same transaction as the write. */
    private suspend fun currentConflictRow(shown: ConflictEntity, localRev: Int?): ItemEntity? {
        val open = conflicts.openFor(shown.itemId) ?: return null
        val row = items.get(uid, shown.itemId) ?: return null
        if (localRev != null && row.rev != localRev) return null
        if (row.kind != open.kind || open.copy(localPayload = row.payload, localDeleted = row.deleted) != shown)
            return null
        return row
    }

    private fun ItemEntity.acceptServer(conflict: ConflictEntity) = copy(
        rev = conflict.serverRev, serverSeq = conflict.serverSeq, payload = conflict.serverPayload,
        deleted = conflict.serverDeleted, dirty = false, updatedAt = nowMs(),
    )

    /** 冲突处置：留本地版本（覆盖服务端）或留服务端版本（丢弃本地改动） */
    suspend fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean, localRev: Int? = null): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        val recovered = if (keepLocal) conflict.groupRecovery() else null
        if (recovered != null && !groups.preserve(recovered)) return@withTransaction false
        val next = if (keepLocal && recovered == null) {
            prev.copy(rev = conflict.serverRev, serverSeq = conflict.serverSeq, dirty = true, updatedAt = nowMs())
        } else prev.acceptServer(conflict)
        items.upsert(next)
        conflicts.markResolved(conflict.id)
        true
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
    suspend fun resolveConflictWith(conflict: ConflictEntity, payload: String, localRev: Int? = null): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        if (!ConflictMerge.allowsFieldMerge(conflict.kind) || conflict.localDeleted || conflict.serverDeleted)
            return@withTransaction false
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
        true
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
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId), oc.projectId)
                        oc.subtitle.contains(q, true) ->
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.subtitle, proj(oc.projectId), oc.projectId)
                        oc.tags.any { it.contains(q, true) } ->
                            SearchHit(oc.id, Kind.Oc.wire, oc.name, oc.tags.joinToString(" · "), proj(oc.projectId), oc.projectId)
                        hitField != null ->
                            SearchHit(
                                oc.id, Kind.Oc.wire, oc.name,
                                "${hitField.name}：${clip(hitField.value, q)}",
                                proj(oc.projectId), oc.projectId,
                            )
                        else -> null
                    }
                }
                .take(limitPerKind)
                .toList()

            val worldHits = items.listKind(uid, Kind.World.wire).mapNotNull { decodeWorld(it) }
                .asSequence()
                .mapNotNull { w ->
                    val section = w.matchingSection(q)
                    when {
                        w.title.contains(q, true) ->
                            SearchHit(w.id, Kind.World.wire, w.title, w.category, proj(w.projectId), w.projectId)
                        section != null ->
                            SearchHit(w.id, Kind.World.wire, w.title,
                                section.title + " · " + clip(section.body, q), proj(w.projectId), w.projectId)
                        w.category.contains(q, true) ->
                            SearchHit(w.id, Kind.World.wire, w.title, w.category, proj(w.projectId), w.projectId)
                        w.content.contains(q, true) ->
                            SearchHit(w.id, Kind.World.wire, w.title, clip(w.content, q), proj(w.projectId), w.projectId)
                        w.tags.any { it.contains(q, true) } ->
                            SearchHit(w.id, Kind.World.wire, w.title, w.tags.joinToString(" · "), proj(w.projectId), w.projectId)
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
                            SearchHit(r.id, Kind.Relation.wire, title, r.note, proj(r.projectId), r.projectId)
                        r.note.contains(q, true) ->
                            SearchHit(r.id, Kind.Relation.wire, title, clip(r.note, q), proj(r.projectId), r.projectId)
                        else -> r.matchedDetail(q)?.let { detail ->
                            SearchHit(r.id, Kind.Relation.wire, title, clip(detail, q), proj(r.projectId), r.projectId)
                        }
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
                        proj(a.projectId), a.projectId,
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
    internal suspend fun adoptOrphans(projectId: String) {
        if (projectId.isBlank()) return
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

    /** Reject a stale deletion preview if sync or a move changed the subtree. */
    internal suspend fun deleteWorldTree(id: String, expected: Set<String>): Set<String> = db.withTransaction {
        val root = getWorld(id) ?: return@withTransaction emptySet()
        if (!liveProject(root.projectId)) return@withTransaction emptySet()
        val tree = WorldTree(listWorlds().filter { it.projectId == root.projectId })
        val ids = tree.descendants(listOf(id))
        if (ids != expected || ids.any { conflicts.hasOpen(it) }) return@withTransaction emptySet()
        val now = nowMs()
        val tables = ids.mapNotNull { items.get(uid, reignsId(root.projectId, it)) }.filterNot { it.deleted }
        if (tables.any { conflicts.hasOpen(it.id) || reigns(it) == null }) return@withTransaction emptySet()
        tables.forEach { items.tombstone(uid, it.id, now) }
        ids.forEach { items.tombstone(uid, it, now) }
        ids
    }

    suspend fun deleteProject(projectId: String) = db.withTransaction {
        worldFiles.deleteProject(projectId)
        groups.deleteProject(projectId)
        roleplay.deleteProject(projectId)
        items.listKind(uid, Kind.Oc.wire).forEach { e ->
            if (decodeOc(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.World.wire).forEach { e ->
            if (decodeWorld(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.Relation.wire).forEach { e ->
            if (decodeRelation(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.CountryReigns.wire).forEach { e ->
            if (reigns(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.RelationView.wire).forEach { e ->
            if (decodeRelationView(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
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
        items.tombstone(uid, timelineId(projectId), nowMs())
        items.listKind(uid, Kind.Answer.wire).forEach { e ->
            if (decodeAnswer(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.WorldNote.wire).forEach { e ->
            if (worldNote(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
        }
        items.listKind(uid, Kind.Knowledge.wire).forEach { e ->
            if (decodeNote(e)?.projectId == projectId) items.tombstone(uid, e.id, nowMs())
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
    internal suspend fun dirtyIds() = items.dirtyIds(uid)
    internal suspend fun dirtyPage(ids: List<String>) = items.dirtyPage(uid, ids)

    /** 取原始行（不解码成领域对象）。同步层要的是 payload 字符串本身 */
    suspend fun rawItem(id: String): ItemEntity? = items.get(uid, id)

    /**
     * 「都留」：本地版本另存成一条新记录，原条目采用服务端版本。
     *
     * 通用条目更换 ID 并给标题加后缀。关系还要同步更换原话关联的归属，
     * 不修改阶段、事件或来源；若归属不明则不写副本，冲突保持待处理。
     *
     * 副本走 `dirty = true`、`rev = 0`，下次同步作为全新记录推上去，
     * 服务端会分配 rev=1，和原条目互不相干。
     *
     * 为什么必须「都留」而不是二选一：作者可能上午改了弱点、下午改了
     * 年龄，两台设备各自同步了其中一半。让他二选一，等于逼他放弃另一半。
     */
    suspend fun keepBothConflicts(conflict: ConflictEntity, localRev: Int? = null): Boolean = db.withTransaction {
        val prev = currentConflictRow(conflict, localRev) ?: return@withTransaction false
        if (!ConflictMerge.allowsCopy(conflict.kind) || conflict.localDeleted || conflict.serverDeleted)
            return@withTransaction false
        val obj = runCatching { json.parseToJsonElement(prev.payload) as? JsonObject }.getOrNull()
            ?: return@withTransaction false
        val copyId = newId()
        if (items.get(uid, copyId) != null || conflicts.hasOpen(copyId)) return@withTransaction false
        val map = obj.toMutableMap()
        map["id"] = JsonPrimitive(copyId)
        if (prev.kind == Kind.Relation.wire) {
            // Validate the whole relation first. Never claim links belonging to another
            // relation. Edit only self-references so unknown fields and sources survive.
            val relation = decodeRelation(prev) ?: return@withTransaction false
            if (relation.id != prev.id || relation.dialogueLinks.any { it.relationId != prev.id })
                return@withTransaction false
            if ("dialogueLinks" in obj) {
                val links = obj["dialogueLinks"] as? JsonArray ?: return@withTransaction false
                map["dialogueLinks"] = JsonArray(links.map { link ->
                    if (link !is JsonObject || link["relationId"] != JsonPrimitive(prev.id))
                        return@withTransaction false
                    JsonObject(link + ("relationId" to JsonPrimitive(copyId)))
                })
            }
        }
        val nameKey = listOf("name", "title").firstOrNull { it in map }
        if (nameKey != null) {
            val base = (map[nameKey] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (base.isNotBlank()) map[nameKey] = JsonPrimitive("$base（副本）")
        }
        val ts = nowMs()
        items.upsert(ItemEntity(ownerUid = uid, id = copyId, kind = conflict.kind,
            rev = 0, serverSeq = 0, deleted = false, payload = JsonObject(map).toString(),
            clientUpdatedAt = ts, updatedAt = ts, dirty = true))
        items.upsert(prev.acceptServer(conflict))
        conflicts.markResolved(conflict.id)
        true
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
    ): Boolean = db.withTransaction {
        val prev = items.get(uid, id)
        if (prev?.deleted == true) return@withTransaction false
        if (prev != null) syncStore.rememberBeforeEdit(prev)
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
        if (history && prev?.payload != payload) {
            versionStore.recordVersion(id, prev?.rev ?: 0, prev?.payload, payload)
        }
        true
    }

    /*
     * 反序列化一律 runCatching。
     *
     * 一条坏数据不该让整页打不开 —— 最坏情况是「这个人显示不出来」，
     * 而不是「App 一进列表就闪退」。真出问题时在 Logcat 里能看见是哪条。
     */
    private val _unreadable = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val unreadable: kotlinx.coroutines.flow.StateFlow<String?> = _unreadable

    private fun reportUnreadable(e: ItemEntity) {
        _unreadable.value = "${e.kind} / ${e.id}"
    }

    // v2 合并时 payload.updatedAt 保持基准值，展示排序应读取外层时间。
    private fun decodeOc(e: ItemEntity): Oc? =
        runCatching { json.decodeFromString(Oc.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeProject(e: ItemEntity): Project? =
        runCatching { json.decodeFromString(Project.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeArticle(e: ItemEntity): Article? =
        runCatching { json.decodeFromString(Article.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeWritingLog(e: ItemEntity): WritingLog? =
        runCatching { json.decodeFromString(WritingLog.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeWorld(e: ItemEntity): WorldEntry? =
        runCatching { json.decodeFromString(WorldEntry.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeRelation(e: ItemEntity): Relation? =
        runCatching { json.decodeFromString(Relation.serializer(), e.payload).copy(updatedAt = e.clientUpdatedAt) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeRelationView(e: ItemEntity): RelationView? =
        runCatching {
            // Old clients could omit createdAt. A fresh nowMs() on every read defeats preview equality.
            val fields = json.parseToJsonElement(e.payload) as JsonObject
            val view = json.decodeFromJsonElement(RelationView.serializer(), fields)
            view.copy(createdAt = if ("createdAt" in fields) view.createdAt else e.clientUpdatedAt,
                updatedAt = e.clientUpdatedAt)
        }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeQuestion(e: ItemEntity): Question? =
        runCatching { json.decodeFromString(Question.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

    private fun decodeAnswer(e: ItemEntity): AnswerLog? =
        runCatching { json.decodeFromString(AnswerLog.serializer(), e.payload) }
            .onFailure { reportUnreadable(e) }.getOrNull()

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
    val projectId: String,
)

internal fun Oc.withStoredVisibility(stored: Oc): Oc {
    require(id == stored.id)
    return copy(playVisibility = stored.playVisibility)
}
