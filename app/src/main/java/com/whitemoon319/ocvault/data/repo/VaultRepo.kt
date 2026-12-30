package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.time.TimeTrack
import com.whitemoon319.ocvault.data.time.readBook
import com.whitemoon319.ocvault.data.time.transferableTracks
import com.whitemoon319.ocvault.data.time.refreshBlockQueue
import com.whitemoon319.ocvault.data.time.ProjectLineStore
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.time.MainAccess
import com.whitemoon319.ocvault.data.time.mainAccess
import com.whitemoon319.ocvault.data.time.mainCauses
import com.whitemoon319.ocvault.data.model.biographyOf
import com.whitemoon319.ocvault.data.roleplay.ArchiveLintPlan
import com.whitemoon319.ocvault.data.roleplay.lintPlan
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.ConflictPreview
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.BondIndex
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.DateChange
import com.whitemoon319.ocvault.data.model.DateResult
import com.whitemoon319.ocvault.data.model.DayOrderChange
import com.whitemoon319.ocvault.data.model.invalidatedDays
import com.whitemoon319.ocvault.data.model.DialogueLink
import com.whitemoon319.ocvault.data.model.DialogueSource
import com.whitemoon319.ocvault.data.model.EventLinks
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.mergeEdit
import com.whitemoon319.ocvault.data.model.PendingEdit
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.ReignIndex
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationView
import com.whitemoon319.ocvault.data.model.RelationGraphViewSet
import com.whitemoon319.ocvault.data.model.toNamedView
import com.whitemoon319.ocvault.data.model.SceneIndex
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TargetKind
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TypeCatalog
import com.whitemoon319.ocvault.data.model.TypePlan
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldIndex
import com.whitemoon319.ocvault.data.model.WorldNote
import com.whitemoon319.ocvault.data.model.WorldTree
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.model.addLink
import com.whitemoon319.ocvault.data.model.connects
import com.whitemoon319.ocvault.data.model.directory
import com.whitemoon319.ocvault.data.model.editWork
import com.whitemoon319.ocvault.data.model.evidenceHash
import com.whitemoon319.ocvault.data.model.inVolume
import com.whitemoon319.ocvault.data.model.invalidatedBonds
import com.whitemoon319.ocvault.data.model.logId
import com.whitemoon319.ocvault.data.model.mergeWorldDraft
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.reignsId
import com.whitemoon319.ocvault.data.model.replaceWorkEvent
import com.whitemoon319.ocvault.data.model.sectionInUse
import com.whitemoon319.ocvault.data.model.sourcesUnchanged
import com.whitemoon319.ocvault.data.model.todayKey
import com.whitemoon319.ocvault.data.model.withSource
import com.whitemoon319.ocvault.data.model.withoutLink
import com.whitemoon319.ocvault.data.model.work
import com.whitemoon319.ocvault.data.roleplay.ArchiveRead
import com.whitemoon319.ocvault.data.roleplay.CharacterArchive
import com.whitemoon319.ocvault.data.roleplay.CharacterSource
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.roleplay.WorldPacket
import com.whitemoon319.ocvault.data.roleplay.authorCasting
import com.whitemoon319.ocvault.data.roleplay.normalized
import com.whitemoon319.ocvault.data.roleplay.ruleKey
import com.whitemoon319.ocvault.data.roleplay.validFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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

    private val reader = VaultReader(db, uid, json)
    private val conflictStore = ConflictStore(db, reader, groups)
    val unreadable = reader.unreadable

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
            rows.mapNotNull { reader.decodeProject(it) }.sortedBy { it.createdAt }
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
            rows.mapNotNull { reader.decodeOc(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeWorlds(projectId: String?): Flow<List<WorldEntry>> =
        items.observeKind(uid, Kind.World.wire).map { rows ->
            rows.mapNotNull { reader.decodeWorld(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeArticles(projectId: String?): Flow<List<Article>> =
        items.observeKind(uid, Kind.Article.wire).map { rows ->
            rows.mapNotNull { reader.decodeArticle(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    fun observeRelations(projectId: String?): Flow<List<Relation>> =
        items.observeKind(uid, Kind.Relation.wire).map { rows ->
            rows.mapNotNull { reader.decodeRelation(it) }
                .filter { projectId == null || it.projectId == projectId }
        }.flowOn(Dispatchers.Default)

    /** 关系图视图记录。按创建时间排序，顺序不随编辑筛选而变化。 */
    fun observeRelationViews(projectId: String? = null): Flow<List<RelationView>> =
        items.observeKind(uid, Kind.RelationView.wire).map { rows ->
            rows.mapNotNull { reader.decodeRelationView(it) }
                .filter { projectId == null || it.projectId == projectId }
                .sortedWith(compareBy({ it.createdAt }, { it.id }))
        }.flowOn(Dispatchers.Default)

    /** 自定义题目。内置题库在 QuizBank 里，不进库 —— 进库就得处理「内置题被删了要不要恢复」 */
    fun observeCustomQuestions(): Flow<List<Question>> =
        items.observeKind(uid, Kind.Question.wire)
            .map { rows -> rows.mapNotNull { reader.decodeQuestion(it) } }
            .flowOn(Dispatchers.Default)

    fun observeAnswers(): Flow<List<AnswerLog>> =
        items.observeKind(uid, Kind.Answer.wire).map { rows ->
            rows.mapNotNull { reader.decodeAnswer(it) }.sortedByDescending { it.createdAt }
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
        items.get(uid, id)?.takeIf { !it.deleted && it.kind == Kind.Article.wire }?.let { reader.decodeArticle(it) }

    internal suspend fun editDirectory(projectId: String, edit: (Project) -> Project?): Boolean = db.withTransaction {
        if (conflicts.hasOpen(projectId)) return@withTransaction false
        val project = items.get(uid, projectId)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(reader::decodeProject) ?: return@withTransaction false
        val next = edit(project) ?: return@withTransaction false
        if (next != project) saveProject(next)
        true
    }

    private suspend fun validLinks(next: Article, previous: Article? = null): Boolean {
        val pid = next.projectId
        val project = items.get(uid, pid)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(reader::decodeProject) ?: return false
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
                    val oc = items.get(uid, who)?.takeIf { !it.deleted && it.kind == Kind.Oc.wire }?.let(reader::decodeOc)
                    if (oc?.projectId != pid || oc.id != who || conflicts.hasOpen(who)) return false
                }
                val quote = scene.quote
                if (quote != null && quote != old?.quote &&
                    authorQuotes(items, pid, quote).none { it.source == quote }) return false
            }
        }
        for (id in next.linkedOcIds - previous?.linkedOcIds.orEmpty().toSet()) {
            val oc = items.get(uid, id)?.takeIf { !it.deleted && it.kind == Kind.Oc.wire }?.let(reader::decodeOc)
            if (oc?.projectId != pid) return false
        }
        return true
    }

    private suspend fun atEndOfVolume(draft: Article): Article {
        val last = items.listKind(uid, Kind.Article.wire).asSequence().mapNotNull(reader::decodeArticle)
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
            ?.let(reader::decodeProject) ?: return@withTransaction false
        if (workId != null && project.work(workId) == null) return@withTransaction false
        val chapters = items.listKind(uid, Kind.Article.wire).mapNotNull(reader::decodeArticle)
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
        val articles = items.listKind(uid, Kind.Article.wire).mapNotNull(reader::decodeArticle)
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

    suspend fun getOc(id: String): Oc? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.Oc.wire }?.let(reader::decodeOc)?.takeIf { it.id == id }

    suspend fun getRelation(id: String): Relation? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.Relation.wire }?.let(reader::decodeRelation)?.takeIf { it.id == id }

    suspend fun getWorld(id: String): WorldEntry? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.World.wire }?.let(reader::decodeWorld)?.takeIf { it.id == id }

    /* --------------------------- 写 --------------------------- */

    suspend fun saveProject(project: Project) {
        val next = project.copy(updatedAt = nowMs())
        write(next.id, Kind.Project, json.encodeToString(Project.serializer(), next))
    }

    // Only explicit visibility edits and era migration own these rules.
    suspend fun saveOc(oc: Oc) = db.withTransaction<Unit> {
        val current = items.get(uid, oc.id)
        if (current == null) writeOc(oc)
        else if (!current.deleted && current.kind == Kind.Oc.wire) {
            val stored = reader.decodeOc(current) ?: return@withTransaction
            if (stored.projectId != oc.projectId && stored.projectId.isNotBlank() &&
                (!liveProject(oc.projectId) || ocReferences(listOf(stored))?.isEmpty() != true)) return@withTransaction
            writeOc(oc.withStoredVisibility(stored))
        }
    }

    internal suspend fun editOc(base: Oc, draft: Oc): Oc? = db.withTransaction {
        if (conflicts.hasOpen(base.id) || !liveProject(base.projectId)) return@withTransaction null
        val current = getOc(base.id) ?: return@withTransaction null
        val merged = current.mergeEdit(base, draft) ?: return@withTransaction null
        if (merged == current) current else writeOc(merged)
    }

    private suspend fun writeOc(oc: Oc): Oc? {
        val next = oc.copy(updatedAt = nowMs())
        if (!write(next.id, Kind.Oc, json.encodeToString(Oc.serializer(), next))) return null
        return getOc(next.id)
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

    internal suspend fun saveBiography(pid: String, ocId: String): String? = db.withTransaction {
        if (!liveProject(pid) || conflicts.hasOpen(ocId)) return@withTransaction null
        val oc = getOc(ocId)?.takeIf { it.projectId == pid } ?: return@withTransaction null
        val axis = editableTimeline(pid) ?: return@withTransaction null
        val causes = when (db.mainAccess(uid, pid, listOf(ocId))) {
            MainAccess.ReadOnly -> return@withTransaction null
            MainAccess.Original -> emptySet()
            MainAccess.Tracked -> ProjectLineStore(db, uid).load(pid).mainCauses(axis)
        }
        val article = Article(projectId = pid, title = oc.name.ifBlank { "未命名" } + "生平纪事",
            body = axis.biographyOf(oc, causes), category = "设定", linkedOcIds = listOf(oc.id))
        saveArticle(article, countWords = false)
        article.id
    }

    internal suspend fun reviewCurrent(pid: String, ocId: String, plan: ArchiveLintPlan) = db.withTransaction {
        val access = db.mainAccess(uid, pid, listOf(ocId))
        if (access == MainAccess.ReadOnly) return@withTransaction false
        val source = CharacterSource(db, uid).current(pid, ocId) as? ArchiveRead.Ready ?: return@withTransaction false
        val causes = if (access == MainAccess.Original) emptySet()
            else ProjectLineStore(db, uid).load(pid).mainCauses(source.archive.timeline)
        source.archive.lintPlan(causes) == plan
    }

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

    // Only this local writing session advances its counter. A restart, ZIP restore or deletion
    // starts a different row. Sync retries keep the original row ID and never add the total twice.
    private val writingSessions = mutableMapOf<Pair<String, String>, String>()

    private suspend fun addWritingWords(projectId: String, delta: Int) {
        if (projectId.isBlank() || delta <= 0) return
        val day = todayKey()
        val key = projectId to day
        val current = writingSessions[key]?.let { id ->
            items.get(uid, id)?.takeIf { !it.deleted && it.kind == Kind.WritingLog.wire && !conflicts.hasOpen(id) }
                ?.let(reader::decodeWritingLog)?.takeIf { it.id == id && it.projectId == projectId && it.day == day }
        } ?: WritingLog(id = com.whitemoon319.ocvault.data.model.newId(), projectId = projectId, day = day)
        val next = current.copy(words = current.words + delta)
        check(write(next.id, Kind.WritingLog, json.encodeToString(WritingLog.serializer(), next), history = false))
        writingSessions[key] = next.id
    }

    /** Include legacy daily totals once, alongside independent counters produced by newer clients. */
    fun observeWritingLogs(projectId: String): Flow<List<WritingLog>> =
        items.observeKind(uid, Kind.WritingLog.wire).map { rows ->
            rows.mapNotNull { reader.decodeWritingLog(it) }.filter { it.projectId == projectId }
                .groupBy { it.day }.toSortedMap().map { (day, entries) ->
                    WritingLog(logId(projectId, day), projectId, day, entries.sumOf { it.words })
                }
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
                    items.listKind(uid, Kind.WorldNote.wire).mapNotNull(reader::worldNote),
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

    internal fun observeReigns() = items.observeKind(uid, Kind.CountryReigns.wire).map { rows ->
        rows.mapNotNull(reader::reigns)
    }.flowOn(Dispatchers.Default)

    /** Reject stale editors, including an offline first creation overtaken by another device. */
    internal suspend fun saveReigns(expected: CountryReigns?, next: CountryReigns, axis: Timeline): Boolean =
        db.withTransaction {
            val pid = next.projectId
            if (!next.validIdentity() || pid != axis.projectId || !liveProject(pid) ||
                getWorld(next.countryId)?.projectId != pid || conflicts.hasOpen(next.countryId) ||
                conflicts.hasOpen(next.id)) return@withTransaction false
            val row = items.get(uid, next.id)
            if (row != null && (row.deleted || expected == null || reader.reigns(row) != expected) ||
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
                        reader.decodeOc(person)?.projectId != pid) return@withTransaction false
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
            val person = reader.decodeOc(row) ?: return false
            if (person.id != id || person.projectId != r.projectId) return false
        }
        return true
    }

    internal suspend fun createRelation(r: Relation, firstForPair: Boolean = false): Boolean = db.withTransaction {
        // The empty-state shortcut must not race a retry, rotation or a sync. The graph still allows parallel edges.
        if (firstForPair && items.listKind(uid, Kind.Relation.wire).any { row ->
                val other = reader.decodeRelation(row)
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
            ?.let(reader::decodeRelationView)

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
            val oc = reader.decodeOc(row) ?: return@withTransaction false
            if (oc.id != answer.ocId || oc.projectId != answer.projectId || oc.name != answer.ocName)
                return@withTransaction false
        }
        write(answer.id, Kind.Answer, json.encodeToString(AnswerLog.serializer(), answer))
    }

    internal suspend fun currentAnswer(id: String): AnswerLog? = items.get(uid, id)
        ?.takeIf { !it.deleted && it.kind == Kind.Answer.wire }?.let(reader::decodeAnswer)?.takeIf { it.id == id }

    /** A null replacement means the user confirmed deletion of this exact snapshot. */
    internal suspend fun editAnswer(expected: AnswerLog, replacement: String?): Boolean = db.withTransaction {
        if (conflicts.hasOpen(expected.id) || currentAnswer(expected.id) != expected ||
            expected.projectId.isNotBlank() && !liveProject(expected.projectId)) return@withTransaction false
        if (replacement == null) {
            items.tombstone(uid, expected.id, nowMs())
            return@withTransaction true
        }
        val body = replacement.trim()
        if (body.isEmpty()) return@withTransaction false
        body == expected.answer || write(expected.id, Kind.Answer,
            json.encodeToString(AnswerLog.serializer(), expected.copy(answer = body)))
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
                val r = reader.decodeRelation(item) ?: return@withTransaction false
                if (r.projectId != pid) continue
                if (r.id != item.id) return@withTransaction false
                relations.add(r)
            } else {
                val v = reader.decodeRelationView(item) ?: return@withTransaction false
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

    internal fun observeWorldNotes() = items.observeKind(uid, Kind.WorldNote.wire).map { rows ->
        rows.mapNotNull(reader::worldNote)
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
        val sources = if (scopedEvent) items.listKind(uid,Kind.Article.wire).mapNotNull(reader::decodeArticle)
            else docs.mapNotNull { getArticle(it) }
        val other = if (scopedEvent) items.listKind(uid,Kind.WorldNote.wire).mapNotNull(reader::worldNote)
            .filter { it.rootId != n.rootId } else emptyList()
        return WorldIndex(root, entries, actors.mapNotNull { getOc(it) }, sources, timeline, other).issue(n) == null
    }

    /** Recheck the exact references before transmission and again in the approval transaction. */
    internal suspend fun worldSourcesCurrent(rootId: String, packet: WorldPacket): Boolean = db.withTransaction {
        val axis = packet.axis
        if (db.mainAccess(uid, axis.projectId) == MainAccess.ReadOnly) return@withTransaction false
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
            it.deleted || it.kind != Kind.Oc.wire || reader.decodeOc(it) != person
        } != false) return@withTransaction false
        for (doc in packet.docs) if (doc.id in blocked || getArticle(doc.id) != doc) return@withTransaction false
        for (item in notes) {
            val current = items.get(uid, item.id)
            if (current == null || current.deleted || item.id in blocked || current.kind != Kind.WorldNote.wire ||
                item.rootId != rootId || reader.worldNote(current) != item || !item.confirmed) return@withTransaction false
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
        val records = sources[Kind.WorldNote.wire].orEmpty().mapNotNull(reader::worldNote)
        val people = sources[Kind.Oc.wire].orEmpty().mapNotNull(reader::decodeOc)
        val documents = sources[Kind.Article.wire].orEmpty().mapNotNull(reader::decodeArticle)
        packet.matches(WorldIndex(root,rows.values.toList(),people,documents,axis,records))
    }

    internal suspend fun approveWorld(batch: com.whitemoon319.ocvault.data.roleplay.WorldApproval): Timeline? =
        db.withTransaction {
            if (!worldSourcesCurrent(batch.rootId, batch.packet) ||
                batch.ids.any { items.get(uid,it) != null || conflicts.hasOpen(it) }) return@withTransaction null
            val axis = batch.axis
            val next = if (batch.events.isEmpty()) axis else
                axis.copy(events = axis.events + batch.events, updatedAt = nowMs())
            if (axis.invalidatedDays(next).isNotEmpty()) return@withTransaction null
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
                reader.worldNote(row) != old)) return@withTransaction false
        if (next == null) {
            items.tombstone(uid, n.id, nowMs())
        } else {
            if (!validNote(n)) return@withTransaction false
            if (n.cover && items.listKind(uid, Kind.WorldNote.wire).any { item ->
                    item.id != n.id && reader.worldNote(item)?.let { it.cover && it.rootId == n.rootId } == true
                }) return@withTransaction false
            if (packet != null && (!n.confirmed || n.evidence.isEmpty() || !worldSourcesCurrent(n.rootId, packet)))
                return@withTransaction false
            write(n.id, Kind.WorldNote, json.encodeToString(WorldNote.serializer(), n), history = false)
        }
        true
    }

    /** 编辑器打开后收到同步或删除时，拒绝用过期草稿覆盖新版本。 */
    internal suspend fun changeKnowledge(old: KnowledgeNote?, next: KnowledgeNote?): Boolean = db.withTransaction {
        val note = next ?: old ?: return@withTransaction false
        val existing = items.get(uid, note.id)
        if (old == null && existing != null) return@withTransaction false
        if (old != null && (old.id != note.id || old.ocId != note.ocId || old.projectId != note.projectId ||
                existing == null || existing.deleted || existing.kind != Kind.Knowledge.wire ||
                reader.decodeNote(existing) != old)) return@withTransaction false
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
            reader.decodeOc(oc)?.projectId != note.projectId) return@withTransaction false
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
            listOf(Kind.Oc, Kind.Relation, Kind.RelationView, Kind.World, Kind.Article, Kind.Knowledge, Kind.WorldNote)
        val rows = items.archiveCandidates(uid, pid, kinds.map { it.wire })
        val relations = rows.filter { it.kind == Kind.Relation.wire }.mapNotNull(reader::decodeRelation)
        if (!change.problems(relations).empty) return@withTransaction null
        if (change.affectedDays.isNotEmpty()) return@withTransaction null
        val nextAxis = change.next.copy(updatedAt = nowMs())
        if (migration == null) {
            saveTimeline(nextAxis)
            return@withTransaction nextAxis
        }
        val writes = mutableListOf<suspend () -> Unit>()
        for (row in rows) {
            val count = writes.size
            when (row.kind) {
                Kind.Oc.wire -> reader.decodeOc(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { writeOc(next) }
                }
                Kind.Relation.wire -> reader.decodeRelation(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveRelation(next) }
                }
                Kind.RelationView.wire -> reader.decodeRelationView(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveRelationView(next) }
                }
                Kind.World.wire -> reader.decodeWorld(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveWorld(next) }
                }
                Kind.Article.wire -> reader.decodeArticle(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += { saveArticle(next, countWords = false) }
                }
                Kind.WorldNote.wire -> reader.worldNote(row)?.takeIf { it.projectId == pid }?.let {
                    val next = migration.migrate(it)
                    if (next != it) writes += {
                        write(row.id, Kind.WorldNote, json.encodeToString(WorldNote.serializer(), next), history = false)
                    }
                }
                Kind.Knowledge.wire -> reader.decodeNote(row)?.takeIf { it.projectId == pid }?.let {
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
        if (live.invalidatedDays(next).isNotEmpty()) return@withTransaction null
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
                rows.filter { it.kind == Kind.Relation.wire }.mapNotNull(reader::decodeRelation),
                rows.filter { it.kind == Kind.CountryReigns.wire }.mapNotNull(reader::reigns))
            if (live != links || (live.relations.keys + live.reigns.keys).any { conflicts.hasOpen(it) })
                return@withTransaction null
            if (event != null && invalidatedBonds(timeline.eras, timeline.events, event.id, event.stamp,
                    live.relations.values).isNotEmpty()) return@withTransaction null
        }
        val next = timeline.replaceWorkEvent(original, event) ?: return@withTransaction null
        if (timeline.invalidatedDays(next).isNotEmpty()) return@withTransaction null
        val project = items.get(uid, pid)?.takeIf { !it.deleted && it.kind == Kind.Project.wire }
            ?.let(reader::decodeProject) ?: return@withTransaction null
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
        val current = reader.decodeOc(row) ?: return@withTransaction false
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

    fun observeTrash(): Flow<List<TrashItem>> = reader.observeTrash()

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
        return db.withTransaction {
            items.purgeTombstones(uid, cutoff) + items.purgeLocalLines(uid, "$uid/project-lines/", cutoff)
        }
    }

    /*
     * ── 整档导出 ───────────────────────────────────────────────
     *
     * 云同步是「同一份数据在两台设备之间对齐」，不是备份：账号没了、服务端
     * 没了，本地库也跟着没了；换设备时如果没等同步跑完，丢的就是全部内容。
     * 所以还得有一个「把东西整包带走」的出口。
     */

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
        val live = items.transferableTracks(uid, pendingOnly = false)
        val heads = items.idsByKind(uid, Kind.TimeTrack.wire).toHashSet()
        val blocks = items.idsByKind(uid, Kind.TimeBlock.wire).toHashSet()
        check(blocks.containsAll(live.blocks))
        val ids = items.exportIds(uid).filter {
            (it !in heads || it in live.heads) && (it !in blocks || it in live.blocks)
        }
        val prefix = "$uid/project-lines/"
        val locals = items.localLineOwners(prefix).map { it.removePrefix(prefix) }.sorted()
        out.write("{\"app\":\"ocvault\",\"format\":1,\"exportedAt\":${nowMs()},\"count\":${ids.size + locals.size},\"items\":[")
        ids.forEachIndexed { i, id ->
            val e = checkNotNull(items.get(uid, id))
            if (i > 0) out.write(",")
            val payload = runCatching { json.parseToJsonElement(e.payload) }.getOrElse { JsonPrimitive(e.payload) }
            out.write(JsonObject(linkedMapOf("kind" to JsonPrimitive(e.kind), "id" to JsonPrimitive(id),
                "rev" to JsonPrimitive(e.rev), "updatedAt" to JsonPrimitive(e.clientUpdatedAt),
                "payload" to payload)).toString())
        }
        // The normal JSON export is a readable snapshot. Keep local-only books explicit, including
        // one that coexists with a remote candidate which the author has not yet accepted.
        for ((i, pid) in locals.withIndex()) {
            val book = ProjectLineStore(db, uid).exportLocal(pid)
            if (ids.isNotEmpty() || i > 0) out.write(",")
            out.write("{\"kind\":\"localTimeTrack\",\"id\":${JsonPrimitive(pid)},\"payload\":")
            out.write(com.whitemoon319.ocvault.data.time.trialJson.encodeToString(
                com.whitemoon319.ocvault.data.time.ProjectLines.serializer(), book))
            out.write("}")
        }
        out.write("]}")
        out.flush()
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
        if (cur.kind in setOf(Kind.TimeBlock.wire, Kind.TimeTrack.wire, Kind.GroupRoom.wire, Kind.GroupLine.wire, Kind.CountryReigns.wire, Kind.RoleplaySession.wire, Kind.RoleplayTurn.wire, Kind.World.wire, Kind.WorldFile.wire, Kind.WorldPart.wire)) return@withTransaction false
        if (expectedAt != null && (cur.updatedAt != expectedAt || !cur.deleted)) return@withTransaction false
        if (cur.kind == Kind.WorldNote.wire) {
            val n = reader.worldNote(cur) ?: return@withTransaction false
            if (conflicts.hasOpen(id) || !validNote(n)) return@withTransaction false
            if (n.cover && items.listKind(uid, Kind.WorldNote.wire).mapNotNull(reader::worldNote)
                .any { it.cover && it.rootId == n.rootId }) return@withTransaction false
        }
        if (!cur.deleted) return@withTransaction true
        if (cur.payload == "{}" || conflicts.hasOpen(id)) return@withTransaction false
        val parent = when (cur.kind) {
            Kind.Oc.wire -> reader.decodeOc(cur)?.takeIf { it.id == id }?.projectId ?: return@withTransaction false
            Kind.Article.wire -> reader.decodeArticle(cur)?.takeIf { it.id == id }?.projectId ?: return@withTransaction false
            Kind.Answer.wire -> reader.decodeAnswer(cur)?.takeIf { it.id == id }?.projectId ?: return@withTransaction false
            Kind.RelationView.wire -> reader.decodeRelationView(cur)?.takeIf { it.id == id }?.projectId ?: return@withTransaction false
            Kind.WritingLog.wire -> reader.decodeWritingLog(cur)?.projectId ?: return@withTransaction false
            Kind.Timeline.wire -> id.removePrefix("timeline-")
            else -> null
        }
        if (parent != null && !(parent.isBlank() && cur.kind == Kind.Answer.wire) && !liveProject(parent))
            return@withTransaction false
        if (cur.kind == Kind.RelationView.wire) {
            val view = reader.decodeRelationView(cur) ?: return@withTransaction false
            val names = RelationGraphViewSet(views = items.listKind(uid, cur.kind).mapNotNull(reader::decodeRelationView)
                .filter { it.projectId == view.projectId }.map { it.toNamedView() })
            val name = names.suggestCopyName(view.name, "")
            val ts = nowMs()
            val payload = json.encodeToString(RelationView.serializer(), view.copy(name = name, updatedAt = ts))
            items.upsert(cur.copy(deleted = false, dirty = true, payload = payload, clientUpdatedAt = ts, updatedAt = ts))
            return@withTransaction true
        }
        if (cur.kind == Kind.Relation.wire) {
            val r = reader.decodeRelation(cur) ?: return@withTransaction false
            if (r.id != id || conflicts.hasOpen(id) || !livePair(r)) return@withTransaction false
            val axis = editableTimeline(r.projectId) ?: return@withTransaction false
            if (BondIndex(axis).history(r).issue != null) return@withTransaction false
        }
        val ts = nowMs()
        if (cur.kind == Kind.Project.wire) {
            val key = TimeTrack.key(id)
            val head = items.get(uid, key)
            if (conflicts.hasOpen(id) || conflicts.hasOpen(key)) return@withTransaction false
            val axis = items.get(uid, timelineId(id))
            val scope = "$uid/project-lines/$id"
            val index = items.get(scope, "#index") ?: items.get(scope, "#cursor")
            if (!ProjectLineStore(db, uid).restorable(id, cur.clientUpdatedAt)) return@withTransaction false
            // Validate all dependencies before the first write. Returning false still commits a Room transaction.
            if (conflicts.hasOpen(timelineId(id)) || axis != null && axis.kind != Kind.Timeline.wire ||
                axis?.deleted == true && (axis.clientUpdatedAt != cur.clientUpdatedAt || axis.payload == "{}") ||
                index?.deleted == true && index.updatedAt != cur.clientUpdatedAt) return@withTransaction false
            if (head != null) {
                if (head.kind != Kind.TimeTrack.wire || head.deleted && head.clientUpdatedAt != cur.clientUpdatedAt)
                    return@withTransaction false
                try { items.readBook(uid, key, head.payload) }
                catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { return@withTransaction false }
                if (head.deleted || head.rev == 0 && !head.dirty) {
                    items.upsert(head.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts))
                }
            }
            // Explicit trash recovery leaves children individually recoverable, without replaying
            // a cancelled project deletion as a series of independent removals.
            db.cancelCascade(cur, restoreChildren = false)
            if (index?.deleted == true) {
                items.removeLocal(scope, "#trash-index")
                items.setLocalDeleted(scope, false, ts)
            }
            if (axis?.deleted == true) {
                items.upsert(axis.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts))
            }
        }
        items.upsert(cur.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts))
        if (cur.kind == Kind.Project.wire) items.refreshBlockQueue(uid)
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
            val entry = reader.decodeWorld(row) ?: return@withTransaction null
            if (entry.id != id || (project != null && entry.projectId != project)) return@withTransaction null
            project = entry.projectId
            if (asRoot) {
                if (entry.parentId != null && (items.listKind(uid, Kind.WorldFile.wire).mapNotNull(worldFiles::decode)
                        .any { it.ownerId == entry.id } || items.listKind(uid, Kind.WorldNote.wire).mapNotNull(reader::worldNote)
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
        if (tables.any { conflicts.hasOpen(it.id) || reader.reigns(it) == null }) return@withTransaction null
        rows.addAll(tables)
        rows.asReversed().forEach { items.upsert(it.copy(deleted = false, dirty = true, clientUpdatedAt = ts, updatedAt = ts)) }
        rows.mapTo(mutableSetOf()) { it.id }
    }

    /** 删除 = 墓碑。绝不留一个 DELETE 让人手滑 */
    suspend fun delete(id: String) = db.withTransaction {
        if (items.get(uid, id)?.kind == Kind.Oc.wire) {
            val person = getOc(id) ?: return@withTransaction
            if (ocReferences(listOf(person))?.isEmpty() != true) return@withTransaction
        }
        items.tombstone(uid, id, nowMs())
    }

    /** Null means a stale selection or an unreadable dependency. A nonempty list blocks the operation. */
    internal suspend fun ocReferences(expected: List<Oc>): List<String>? = db.withTransaction {
        val pid = expected.firstOrNull()?.projectId ?: return@withTransaction null
        val ids = expected.mapTo(hashSetOf()) { it.id }
        if (!liveProject(pid) || ids.size != expected.size || expected.any {
                it.projectId != pid || conflicts.hasOpen(it.id) || getOc(it.id) != it
            }) return@withTransaction null
        val axis = editableTimeline(pid) ?: return@withTransaction null
        val affected = linkedSetOf<String>()
        val book = try { ProjectLineStore(db, uid).load(pid) }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { return@withTransaction null }
        for (line in book.lines) {
            for (event in line.raw(axis).events) {
                if (event.actorIds.any { it in ids } || event.overrides.keys.any { it in ids }) {
                    affected += listOf(line.name, event.title, "#${event.id.take(8)}").filter { it.isNotBlank() }.joinToString(" · ")
                }
            }
        }
        for (row in items.archiveCandidates(uid, pid, listOf(Kind.Relation.wire))) {
            val bond = reader.decodeRelation(row) ?: return@withTransaction null
            if (bond.projectId == pid && (bond.fromId in ids || bond.toId in ids)) {
                affected += "${getOc(bond.fromId)?.name.orEmpty()} — ${bond.type} → ${getOc(bond.toId)?.name.orEmpty()} · #${bond.id.take(8)}"
            }
        }
        affected.toList()
    }

    internal suspend fun changeCast(expected: List<Oc>, destination: String?): Boolean = db.withTransaction {
        if (destination != null && !liveProject(destination)) return@withTransaction false
        if (ocReferences(expected)?.isEmpty() != true) return@withTransaction false
        val now = nowMs()
        for (oc in expected) {
            if (destination == null) items.tombstone(uid, oc.id, now)
            else if (destination != oc.projectId) checkNotNull(writeOc(oc.copy(projectId = destination)))
        }
        true
    }

    /**
     * 题目的删除是例外：内置题不进库，自定义题删了就该消失。
     * 仍然打墓碑，只是列表查询已经过滤掉了。
     */
    suspend fun deleteQuestion(id: String) = items.tombstone(uid, id, nowMs())

    /** 删一条回答。和题库一样走墓碑，否则下次同步会把它从服务端又拉回来 */

    suspend fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean, localRev: Int? = null): Boolean =
        conflictStore.resolveConflict(conflict, keepLocal, localRev)

    suspend fun resolveConflictWith(conflict: ConflictEntity, payload: String, localRev: Int? = null): Boolean =
        conflictStore.resolveConflictWith(conflict, payload, localRev)

    suspend fun keepBothConflicts(conflict: ConflictEntity, localRev: Int? = null): Boolean =
        conflictStore.keepBothConflicts(conflict, localRev)

    suspend fun listProjects(): List<Project> = reader.listProjects()

    suspend fun listWorlds(): List<WorldEntry> = reader.listWorlds()

    internal suspend fun canOpen(pid: String, kind: String?, id: String?): Boolean = db.withTransaction {
        val project = items.get(uid, pid) ?: return@withTransaction false
        if (project.deleted || project.kind != Kind.Project.wire || reader.decodeProject(project)?.id != pid)
            return@withTransaction false
        if (id == null) return@withTransaction kind == null
        when (kind) {
            Kind.Oc.wire -> getOc(id)?.projectId
            Kind.World.wire -> getWorld(id)?.projectId
            Kind.Relation.wire -> getRelation(id)?.projectId
            Kind.Article.wire -> getArticle(id)?.takeIf { it.id == id }?.projectId
            else -> null
        } == pid
    }

    suspend fun searchAll(keyword: String, limitPerKind: Int = 30): List<SearchHit> =
        reader.searchAll(keyword, limitPerKind)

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
                val oc = reader.decodeOc(e) ?: return@forEach
                if (oc.projectId.isBlank()) saveOc(oc.copy(projectId = projectId))
            }
        }
        if (items.countOrphans(uid, Kind.World.wire) > 0) {
            items.listKind(uid, Kind.World.wire).forEach { e ->
                val w = reader.decodeWorld(e) ?: return@forEach
                if (w.projectId.isBlank()) saveWorld(w.copy(projectId = projectId))
            }
        }
        if (items.countOrphans(uid, Kind.Relation.wire) > 0) {
            items.listKind(uid, Kind.Relation.wire).forEach { e ->
                val r = reader.decodeRelation(e) ?: return@forEach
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
        if (tables.any { conflicts.hasOpen(it.id) || reader.reigns(it) == null }) return@withTransaction emptySet()
        tables.forEach { items.tombstone(uid, it.id, now) }
        ids.forEach { items.tombstone(uid, it, now) }
        ids
    }

    suspend fun deleteProject(projectId: String) = db.withTransaction {
        val parent = items.get(uid, projectId) ?: return@withTransaction
        if (parent.deleted || parent.kind != Kind.Project.wire) return@withTransaction
        var batch = nowMs()
        while (items.hasDeletionAt(uid, batch)) batch++
        val key = TimeTrack.key(projectId)
        val track = items.get(uid, key)
        if (track?.kind == Kind.TimeTrack.wire && !track.deleted) items.tombstone(uid, key, batch)
        ProjectLineStore(db, uid).trashLocal(projectId, batch)
        worldFiles.deleteProject(projectId, batch)
        groups.deleteProject(projectId, batch)
        roleplay.deleteProject(projectId, batch)
        items.listKind(uid, Kind.Oc.wire).forEach { e ->
            if (reader.decodeOc(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.World.wire).forEach { e ->
            if (reader.decodeWorld(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.Relation.wire).forEach { e ->
            if (reader.decodeRelation(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.CountryReigns.wire).forEach { e ->
            if (reader.reigns(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.RelationView.wire).forEach { e ->
            if (reader.decodeRelationView(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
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
            if (reader.decodeArticle(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.WritingLog.wire).forEach { e ->
            if (reader.decodeWritingLog(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.get(uid, timelineId(projectId))?.takeUnless { it.deleted }?.let { items.tombstone(uid, it.id, batch) }
        items.listKind(uid, Kind.Answer.wire).forEach { e ->
            if (reader.decodeAnswer(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.WorldNote.wire).forEach { e ->
            if (reader.worldNote(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.listKind(uid, Kind.Knowledge.wire).forEach { e ->
            if (reader.decodeNote(e)?.projectId == projectId) items.trashChild(e, projectId, batch)
        }
        items.tombstone(uid, projectId, batch)
        if (track != null) items.refreshBlockQueue(uid)
    }

    /* ------------------------- 每日一问 ------------------------- */

    /** 今天已经答过的记录（可能为空） */
    suspend fun answersOn(date: String): List<AnswerLog> =
        items.listKind(uid, Kind.Answer.wire)
            .mapNotNull { reader.decodeAnswer(it) }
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
    internal suspend fun dirtyIds() = db.withTransaction {
        val detached = syncStore.prepareTrackUploads()
        items.dirtyIds(uid).filterNot { it in detached }
    }
    internal suspend fun dirtyPage(ids: List<String>) = db.withTransaction {
        val rows = items.dirtyPage(uid, ids)
        if (rows.none { !it.deleted && (it.kind == Kind.TimeTrack.wire || it.kind == Kind.TimeBlock.wire) })
            return@withTransaction rows
        // A deletion or edit can land between the initial ID snapshot and this batch.
        val live = items.transferableTracks(uid, pendingOnly = true)
        rows.filter { row -> row.deleted || when (row.kind) {
            Kind.TimeTrack.wire -> row.id in live.heads
            Kind.TimeBlock.wire -> row.id in live.blocks
            else -> true
        } }
    }

    /** 取原始行（不解码成领域对象）。同步层要的是 payload 字符串本身 */
    suspend fun rawItem(id: String): ItemEntity? = items.get(uid, id)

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

    companion object {
        /** M1 用固定 ownerUid；M2 登录后换成真实 user.id */
        const val LOCAL_UID = "local"
        const val SETTINGS_ID = "settings"
    }
}

internal fun Oc.withStoredVisibility(stored: Oc): Oc {
    require(id == stored.id)
    return copy(playVisibility = stored.playVisibility)
}
