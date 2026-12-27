package com.whitemoon319.ocvault.ui
import com.whitemoon319.ocvault.data.model.TimelineEvent

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.auth.CredentialFailure
import com.whitemoon319.ocvault.data.auth.CredentialIssue
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.repo.SearchHit
import com.whitemoon319.ocvault.data.repo.TrashItem
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.data.net.friendlyMessage
import com.whitemoon319.ocvault.data.db.ConflictPreview
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.applyDraft
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.WorldPacket
import com.whitemoon319.ocvault.data.model.WorldNote
import com.whitemoon319.ocvault.data.model.PlayVisibility
import com.whitemoon319.ocvault.data.roleplay.CharacterArchive
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.DialogueLink
import com.whitemoon319.ocvault.data.repo.QuoteRequest
import com.whitemoon319.ocvault.data.repo.FavoriteQuote
import com.whitemoon319.ocvault.data.model.TypePlan
import com.whitemoon319.ocvault.data.model.initialRelationType
import com.whitemoon319.ocvault.data.model.RelationView
import com.whitemoon319.ocvault.data.model.activeRelationGraphViewId
import com.whitemoon319.ocvault.data.model.defaultRelationGraphView
import com.whitemoon319.ocvault.data.model.extractLegacyRelationViews
import com.whitemoon319.ocvault.data.model.toNamedView
import com.whitemoon319.ocvault.data.model.RelationGraphNamedView
import com.whitemoon319.ocvault.data.model.DEFAULT_RELATION_GRAPH_VIEW_ID
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.RelationTypeStyle
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.Volume
import com.whitemoon319.ocvault.data.model.StoryWork
import com.whitemoon319.ocvault.data.model.withVolumes
import com.whitemoon319.ocvault.data.model.withWork
import com.whitemoon319.ocvault.data.model.editWork
import com.whitemoon319.ocvault.data.model.work
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * 一个 Activity 级 ViewModel，所有 Tab 共用。
 *
 * ── 企划是怎么串起来的 ──────────────────────────────────────────
 *
 * `currentProjectId` 是唯一的状态源：切换企划只改这一个值，下面的
 * 角色 / 世界 / 关系三条 Flow 自动重新过滤，不需要任何页面自己刷新。
 *
 * 过滤放在内存里（拿到全量再 filter），因为 projectId 在 payload 的
 * JSON 里，用 SQL 过滤只能上 json_extract，索引全废。几百条数据，
 * 内存过滤更快。
 */
class VaultViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as OcApp).repo
    internal val dateReviews = com.whitemoon319.ocvault.data.repo.DateReviewSource((app as OcApp).db, repo.uid)
    internal val characters = com.whitemoon319.ocvault.data.roleplay.CharacterSource((app as OcApp).db, repo.uid)
    internal suspend fun changeKnowledge(old: KnowledgeNote?, next: KnowledgeNote?) =
        repo.changeKnowledge(old, next)
    internal suspend fun changeVisibility(archive: CharacterArchive, at: SliceAnchor, key: String, rule: PlayVisibility) =
        repo.changeVisibility(archive, at, key, rule).also { if (it) sync.autoSync() }
    private val auth = (app as OcApp).auth
    private val syncEngine = (app as OcApp).sync
    private val scope = viewModelScope

    /* ═══════════════════ M2：账号 ═══════════════════ */

    /**
     * 当前登录态。null = 未登录。
     *
     * 直接转发 AuthProvider 的 StateFlow —— 不复制一份再同步，
     * 两份状态迟早会走岔（登录成功但 VM 还显示未登录这种）。
     */
    val session: StateFlow<Session?> = auth.session

    /** 云端资料：余额、AI 用量。null = 没登录或还没拉过 */
    private val _me = MutableStateFlow<MeResponse?>(null)
    val me: StateFlow<MeResponse?> = _me.asStateFlow()

    /** 登录相关的错误文案，用于在对话框里回显 */
    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    /** 登录请求进行中，用于禁用按钮 */
    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    internal val credentialIssue = auth.credentialIssue

    private fun accountTask(task: suspend () -> Unit) {
        if (_authBusy.value) return
        _authBusy.value = true
        scope.launch {
            try {
                task()
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun login(username: String, password: String, onDone: (Boolean) -> Unit = {}) = accountTask {
        _authError.value = null
        val result = auth.login(username, password)
        result.onFailure { if (it !is CredentialFailure) _authError.value = friendlyMessage(it) }
        onDone(result.isSuccess)
    }

    internal fun retryCredentials(shown: CredentialIssue, confirmed: Boolean, signIn: () -> Unit) = accountTask {
        _me.value = null
        if (auth.recover(shown, confirmed)) {
            _authError.value = null
            if (session.value == null && confirmed) signIn()
        }
    }

    fun logout() = accountTask {
        _me.value = null
        val result = try {
            if (auth.logoutConfirmed()) null else R.string.set_logout_unconfirmed
        } catch (failure: CredentialFailure) {
            if (failure.revoked == true) R.string.session_server_revoked else R.string.session_server_unknown
        }
        _authError.value = result?.let { getApplication<Application>().getString(it) }
    }

    /**
     * 拉一次 /oc/me。
     *
     * 失败分两种：401 = 会话被吊销或过期，AuthProvider 会自己清本地，
     * 这里只需要把提示写出来；其它错误（网络不通）不打扰用户 ——
     * 设置页那一块显示成空即可，不能因为服务器抖一下就说人家登录失效。
     */
    fun refreshMe() {
        val expected = session.value ?: return
        scope.launch {
            auth.me()
                .onSuccess { if (session.value?.userId == expected.userId) _me.value = it }
                .onFailure { e ->
                    if (e is ApiException && e.isUnauthorized && (session.value == null || session.value?.userId == expected.userId)) {
                        _me.value = null
                        /*
                         * 不要在这里硬编码文案。
                         *
                         * `me()` 在本地根本没有 session 时会自己造一个
                         * ApiException(401, "no_session", "还没登录")，
                         * 那也是 401。写死「登录已失效」会把「还没登录」
                         * 说成「你被踢了」——和上一轮 friendlyMessage
                         * 按状态码覆盖服务端 message 是同一个错误：
                         * 拿一个粗判据去盖掉更细的那条信息。
                         */
                        _authError.value = friendlyMessage(e)
                    }
                }
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    /*
     * 时间轴的状态放这里（跟着 _settings），而不是放在下面「时间轴」那一段的开头。
     *
     * Kotlin 的属性初始化器和 init 块**按源码顺序执行**，而本类的 init 会读时间轴
     * 做首次加载 —— 声明写在 init 之后，等于在初始化阶段碰一个尚未赋值的字段。
     * 方法体里引用不受这个约束，所以相关函数留在下面那一段即可。
     */
    private val _timeline = MutableStateFlow(Timeline())
    val timeline: StateFlow<Timeline> = _timeline.asStateFlow()

    private val _projectsReady = MutableStateFlow(false)
    val projectsReady = _projectsReady.asStateFlow()
    private val _currentProjectId = MutableStateFlow("")
    val currentProjectId: StateFlow<String> = _currentProjectId.asStateFlow()

    /**
     * 回收站内容。
     *
     * 只订阅、不缓存：墓碑列表通常很短（个位数），而且只在回收站页面里被
     * 收集；`WhileSubscribed` 让离开页面后自动断开，不必自己管理生命周期。
     */
    val trash: StateFlow<List<TrashItem>> = repo.observeTrash()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /* --------------------------- 搜索 --------------------------- */

    private val _searchHits = MutableStateFlow<List<SearchHit>>(emptyList())
    val searchHits: StateFlow<List<SearchHit>> = _searchHits.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /**
     * 当前搜索任务。新一次输入先取消上一次 ——
     *
     * 搜索要读全表、解几十份 JSON，慢于用户打字。不取消的话，先发的慢查询
     * 会后到，把刚打出来的结果盖掉：屏幕上显示的是三个字之前的结果。
     */
    private var searchJob: Job? = null

    fun search(keyword: String) {
        searchJob?.cancel()
        val q = keyword.trim()
        if (q.isEmpty()) {
            _searchHits.value = emptyList()
            _searching.value = false
            return
        }
        _searchHits.value = emptyList()
        _searching.value = true
        searchJob = scope.launch {
            /*
             * 防抖。
             *
             * `searchAll` 要读全表、把每份 payload 解析成对象。打「李世民」
             * 三个字就是三次全表解码，而前两次的结果根本没机会显示 —— 用户
             * 停手之前看到的东西都会被下一次覆盖。
             *
             * cancel 只能防「慢查询后到盖掉新结果」（那是它原来的用途），
             * 防不住「每个字符都真跑一遍」。
             */
            delay(SEARCH_DEBOUNCE_MS)
            try {
                _searchHits.value = repo.searchAll(q)
            } finally {
                /* 取消时也要落回去，否则转圈永远不停 */
                if (coroutineContext[Job]?.isActive == true) _searching.value = false
            }
        }
    }

    val projects: StateFlow<List<Project>> = repo.observeProjects()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentProject: StateFlow<Project?> =
        combine(projects, currentProjectId) { list, id ->
            list.firstOrNull { it.id == id }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /* --------- 全量数据（先声明，下面三条从它们派生） --------- */

    /**
     * 不分企划的全量数据。
     *
     * 声明顺序不能动：Kotlin 的 object/class 属性按**书写顺序**初始化，
     * 下面的 ocs/worlds/relations 在初始化时会读 allOcs/allWorlds/
     * allRelations，写在后面就是读一个还没赋值的 val。
     *
     * 先全量、再派生，还有一个实打实的性能收益：原来 ocs 直接订阅
     * repo.observeOcs(null)，allOcs 又订阅一次，同一个 kind 的表被查
     * 两遍、JSON 解码两遍。现在只订阅一次，派生用 combine 在内存里过滤。
     */
    val allOcs: StateFlow<List<Oc>> = repo.observeOcs(null)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allWorlds: StateFlow<List<WorldEntry>> = repo.observeWorlds(null)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allRelations: StateFlow<List<Relation>> = repo.observeRelations(null)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 独立关系图视图记录（全部企划）。默认视图不在这里，见 Settings 旧字段。 */
    val relationViews: StateFlow<List<RelationView>> = repo.observeRelationViews()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /* ---------------- 按当前企划过滤的三条主数据 ---------------- */

    val ocs: StateFlow<List<Oc>> =
        combine(allOcs, currentProjectId) { all, pid ->
            if (pid.isBlank()) emptyList() else all.filter { it.projectId == pid }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    internal val countryReigns = combine(repo.observeReigns(), currentProjectId) { tables, pid ->
        tables.filter { it.projectId == pid && pid.isNotBlank() }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    internal val reignDisplayOwner get() = repo.uid

    internal suspend fun saveReigns(expected: CountryReigns?, next: CountryReigns, axis: Timeline) =
        next.projectId == currentProjectId.value && repo.saveReigns(expected, next, axis)

    internal val worldNotes = combine(repo.observeWorldNotes(), currentProjectId) { all, pid ->
        all.filter { it.projectId == pid && pid.isNotBlank() }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    internal suspend fun worldSourcesCurrent(root: String, packet: WorldPacket) =
        packet.axis.projectId == currentProjectId.value && repo.worldSourcesCurrent(root, packet)

    internal suspend fun changeWorldNote(old: WorldNote?, next: WorldNote?, packet: WorldPacket? = null): Boolean =
        (next ?: old)?.projectId == currentProjectId.value && repo.changeWorldNote(old, next, packet)

    val worlds: StateFlow<List<WorldEntry>> =
        combine(allWorlds, currentProjectId) { all, pid ->
            if (pid.isBlank()) emptyList() else all.filter { it.projectId == pid }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val relations: StateFlow<List<Relation>> =
        combine(allRelations, currentProjectId) { all, pid ->
            if (pid.isBlank()) emptyList() else all.filter { it.projectId == pid }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val allArticles: StateFlow<List<Article>> = repo.observeArticles(null)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val articles: StateFlow<List<Article>> =
        combine(allArticles, currentProjectId) { all, pid ->
            if (pid.isBlank()) emptyList() else all.filter { it.projectId == pid }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /* ---------------------- 全局数据 ---------------------- */

    /** 回答是全局的：换企划不会把你之前的记录藏起来 */
    val answers: StateFlow<List<AnswerLog>> = repo.observeAnswers()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val customQuestions: StateFlow<List<Question>> = repo.observeCustomQuestions()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dirtyCount: StateFlow<Int> = repo.observeDirtyCount()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    val openConflicts: StateFlow<List<ConflictPreview>> = repo.observeOpenConflicts()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 今天该问什么。
     *
     * 题库是全局的，但「已答过哪些」也用全局视角判断 —— 换企划之后
     * 不该再问一遍同样的问题。
     */
    // Page changes and configuration recreation must not drop unfinished answers.
    internal val answerDrafts = com.whitemoon319.ocvault.ui.quiz.AnswerDrafts()
    val quizDay = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(todayKey())
            kotlinx.coroutines.delay(30_000)
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), todayKey())

    val todayQuestion: StateFlow<Question?> =
        combine(customQuestions, answers, _settings, quizDay) { customs, logs, st, today ->
            val answered = QuizBank.answeredTemplates(customs, logs.filter { it.date == today })
            /* 跳过记录只在当天有效：换了日期，那份列表就不该再影响选题 */
            val skipped = if (st.skippedDate == today) st.skippedQuestions.toSet() else emptySet()
            QuizBank.pickForToday(customs, answered, today, skipped)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val todayAnswers: StateFlow<List<AnswerLog>> =
        combine(answers, quizDay) { logs, today ->
            logs.filter { it.date == today }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
    }

    val timelineEditor = TimelineEditor(repo, scope, _timeline)
    val sync = SyncController(app as OcApp, scope, currentProjectId, _timeline, timelineEditor, ::reloadSyncedSettings)
    val ai = AiController(app as OcApp, scope, currentProjectId, timeline, ocs, answers)
    internal val archiveLint = com.whitemoon319.ocvault.ui.roleplay.ArchiveLintController(app as OcApp, scope)
    internal val groups = repo.groups
    internal val groupDrafts = com.whitemoon319.ocvault.ui.roleplay.DialogueDrafts.create(app as OcApp, scope, group = true)
    internal val groupController = com.whitemoon319.ocvault.ui.roleplay.GroupController(app as OcApp, scope)
    internal val roleplay = repo.roleplay
    internal val articleExport = com.whitemoon319.ocvault.ui.article.ArticleExport(app, scope)
    internal val chatExports = com.whitemoon319.ocvault.ui.roleplay.ChatExports(app as OcApp, scope)
    internal val dialogueDrafts = com.whitemoon319.ocvault.ui.roleplay.DialogueDrafts.create(app as OcApp, scope)
    internal val dialogue = com.whitemoon319.ocvault.ui.roleplay.DialogueController(app as OcApp, scope, dialogueDrafts)

    init {
        scope.launch {
            _settings.value = migrateRelationGraphViews(repo.touchActiveDay())
            // 直接观察持久化列表，避免把 StateFlow 的初始空列表误当作删除。
            var migrated = false
            repo.observeProjects().collect { available ->
                val ids = available.map { it.id }
                val current = _currentProjectId.value
                val target = selectProject(ids, current, _settings.value.currentProjectId)
                if (target != current) {
                    val request = projectRequest
                    val loaded = timelineEditor.load(target)
                    if (request != projectRequest) return@collect
                    _timeline.value = loaded
                    _currentProjectId.value = target
                    ai.clearAi()
                    if (current.isNotBlank()) commitSettings(_settings.value.copy(currentProjectId = target))
                }
                if (!migrated && target.isNotBlank()) {
                    repo.adoptOrphans(target)
                    migrated = true
                }
                _projectsReady.value = true
            }
        }
        /*
         * 数据清理。
         *
         * 原来这两件事挂在 syncNow 开头，后果是「不同步就永远不清理」——
         * 用户离线一周，墓碑堆一周。现在挪到冷启动，每次开 App 跑一遍：
         * 成本是两次全表扫描，一分钟内只可能发生一次。
         *
         * 失败已经由 housekeeping 自己记日志，这里不用再管。
         */
        scope.launch { runCatching { syncEngine.housekeeping() } }
    }

    /* --------------------------- 企划 --------------------------- */

    private val settingsWrites = kotlinx.coroutines.sync.Mutex()
    private var applyingTypes = false

    private suspend fun reloadSyncedSettings() {
        val before = _settings.value
        settingsWrites.withLock {
            val synced = repo.loadSettings()
            // 同步期间不切走正在编辑的企划，也不覆盖等待写入的新设置。
            if (_settings.value === before) {
                val cleaned = migrateRelationGraphViews(synced)
                _settings.value = if (_currentProjectId.value.isBlank()) cleaned
                else cleaned.copy(currentProjectId = _currentProjectId.value)
            }
        }
    }

    // All callers run on Main. Publish each edit before the next UI event reads it.
    private fun commitSettings(next: Settings) {
        _settings.value = next
        // Don't enqueue an old full-settings snapshot behind a pending type migration.
        // Its changes are folded into the post-transaction snapshot below.
        if (!applyingTypes) scope.launch { settingsWrites.withLock { repo.saveSettings(next) } }
    }

    private var projectRequest = 0L
    fun openInProject(id: String, onReady: () -> Unit) = scope.launch {
        val request = ++projectRequest
        if (id.isNotBlank() && id != _currentProjectId.value) {
            val loaded = timelineEditor.load(id)
            if (request != projectRequest) return@launch
            _timeline.value = loaded
            _currentProjectId.value = id
            ai.clearAi()
            commitSettings(_settings.value.copy(currentProjectId = id))
        }
        onReady()
    }

    fun setCurrentProject(id: String) = openInProject(id) {}

    fun createProject(name: String, onCreated: (String) -> Unit = {}) {
        val p = Project(name = name.trim().ifBlank { "未命名企划" })
        scope.launch {
            repo.saveProject(p)
            openInProject(p.id) { onCreated(p.id) }
        }
    }

    /**
     * 已经（或正在）被删掉的 id。
     *
     * ── 为什么要这个登记表 ────────────────────────────────────
     *
     * 「删了又冒出来」不是某一页的 bug，是**删除和保存两条写入路径抢同一条
     * 记录**的必然结果。原来只在角色编辑页加了 `deletedNow` 旗，世界条目、
     * 关系、企划各自都要再写一遍 —— 漏一个就继续冒，而且漏的那个通常不是
     * 你正在测的那个。
     *
     * 现在把判断收到这一层：删除发生时把 id 登记下来，所有 save* 入口先查
     * 一眼。这样无论哪个页面、哪条路径（防抖保存、离开时保存、级联保存、
     * 启动时补挂企划）迟到的写入都发不出来。
     *
     * 用 synchronizedSet：登记在 UI 线程（点击时同步加），查询在 IO 线程的
     * 协程里，两边都不是同一个调度器。
     *
     * id 不做清理：App 没有「恢复已删记录」这个功能，而在副本类操作
     * （keepBoth）里新记录拿的是新 id。集合大小等于本次进程内删过的条数，
     * 几十个字符串，不值得为它写回收逻辑。
     */
    private val deletedIds: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** 保存的统一入口：登记的删除 id 一律不落库 */
    private fun saveGuarded(id: String, block: suspend () -> Unit) = scope.launch {
        if (id in deletedIds) return@launch
        block()
    }

    fun renameProject(id: String, expectedName: String, name: String, onResult: (Boolean) -> Unit) = scope.launch {
        // 只校验打开弹窗时的名称，保留期间写入的作品和卷。
        onResult(id !in deletedIds && repo.editDirectory(id) { it.renamed(expectedName, name) })
    }

    fun createWork(projectId: String, work: StoryWork, onResult: (Boolean) -> Unit) = scope.launch {
        val saved = repo.editDirectory(projectId) { project ->
            project.withWork(work).takeUnless { it == project }
        }
        if (projectId == _currentProjectId.value) onResult(saved)
    }

    fun editWork(projectId: String, expected: StoryWork, edit: (StoryWork) -> StoryWork,
                 onResult: (Boolean) -> Unit) = scope.launch {
        val draft = edit(expected)
        onResult(repo.editDirectory(projectId) { project ->
            val next = project.work(expected.id)?.applyDraft(expected, draft) ?: return@editDirectory null
            project.editWork(expected.id) { next }.takeIf { it.work(expected.id) == next }
        })
    }

    fun saveVolumes(project: Project, workId: String?, list: List<Volume>, failed: () -> Unit, done: (() -> Unit)? = null) = scope.launch {
        val ok = repo.editDirectory(project.id) { latest ->
            val expected = if (workId == null) project.volumes else project.work(workId)?.volumes
            val current = if (workId == null) latest.volumes else latest.work(workId)?.volumes
            if (current == null || current != expected) null else latest.withVolumes(workId, list)
        }
        if (!ok) failed() else done?.invoke()
    }

    fun renameVolume(
        projectId: String, workId: String?, from: String, to: String, expectedIds: Set<String>, result: (Boolean) -> Unit,
    ) = scope.launch {
        result(projectId == _currentProjectId.value && repo.changeVolume(projectId, from.trim(), to.trim(), workId, expectedIds))
    }

    /* --------------------------- 写作统计 --------------------------- */

    /**
     * 当前企划的日统计，按日期升序。
     *
     * 从库直接订阅，不在内存里再存一份：「今天多少字」必须跟着每次保存
     * 实时变，缓存 + 手动失效只多一个可能出错的地方。
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val writingLogs: StateFlow<List<WritingLog>> =
        currentProjectId.flatMapLatest { pid ->
            if (pid.isBlank()) flowOf(emptyList()) else repo.observeWritingLogs(pid)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 另存为：复制出一篇独立的新文章。
     *
     * 副本不计入码字：点一下复制就 +5000 字，那数字立刻变成假的。
     */
    fun duplicateArticle(
        id: String,
        suffix: String = "",
        snapshot: Article? = null,
        onFailure: () -> Unit,
        onCreated: (String) -> Unit = {},
    ) {
        scope.launch {
            val src = snapshot?.takeIf { it.id == id } ?: repo.getArticle(id) ?: return@launch onFailure()
            val copy = src.copy(
                id = newId(),
                title = (src.title + suffix).ifBlank { suffix },
                updatedAt = nowMs(),
            )
            if (src.projectId == _currentProjectId.value && repo.appendArticleCopy(copy)) onCreated(copy.id)
            else onFailure()
        }
    }

    /**
     * 删企划会连带删掉它下面的角色、世界、关系。
     * UI 必须二次确认，这里只负责执行。
     */
    fun deleteProject(id: String, onDone: () -> Unit = {}) {
        /*
         * 先登记再启动协程。
         *
         * 登记必须是**同步**的：如果等协程里算完子孙再登记，中间这段时间
         * 足够一次防抖保存落库，墓碑就被冲掉了 —— 而这段时间在真机上
         * 有几十毫秒，完全够。
         */
        deletedIds += id
        scope.launch {
            repo.deleteProject(id)
            onDone()
        }
    }

    /* --------------------------- OC --------------------------- */

    fun saveOc(oc: Oc) = saveGuarded(oc.id) { repo.saveOc(oc) }

    internal fun createWorkOc(pid: String, workId: String, result: (String?) -> Unit) = scope.launch {
        val id = if (pid == _currentProjectId.value) repo.createWorkOc(pid, workId) else null
        result(id?.takeIf { pid == _currentProjectId.value })
    }

    fun createOc(onCreated: (String) -> Unit) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return
        val blank = Oc.blank(pid).copy(name = "")
        scope.launch {
            repo.saveOc(blank)
            onCreated(blank.id)
        }
    }

    suspend fun loadOc(id: String): Oc? = repo.getOc(id)

    private val unsavedArticles = mutableMapOf<String, Article>()
    internal fun retainArticleDraft(article: Article) {
        if (article.id !in deletedIds) unsavedArticles[article.id] = article
    }
    internal fun unsavedArticle(id: String): Article? = unsavedArticles[id]
    internal fun forgetArticleDraft(id: String) { unsavedArticles.remove(id) }

    internal val bodyArchive get() = repo.bodyArchive
    internal fun writingQuotes(pid: String, source: com.whitemoon319.ocvault.data.model.DialogueSource? = null) =
        repo.observeWritingQuotes(pid, source)

    private val articleWrites = kotlinx.coroutines.sync.Mutex()

    /** One writer per editor instance. A second window must not advance this window's expected version. */
    inner class ArticleWriter {
        private var expected: Article? = null
        suspend fun load(id: String): Article? = articleWrites.withLock {
            repo.getArticle(id).also { expected = it }
        }

        /** A user-reviewed row becomes the new baseline only if both snapshots still match. */
        fun review(base: Article, shown: Article, result: (Boolean) -> Unit) = scope.launch {
            articleWrites.withLock {
                val ok = expected == base && shown.id == base.id && shown.projectId == base.projectId &&
                    shown.projectId == currentProjectId.value && repo.getArticle(shown.id) == shown
                if (ok) expected = shown
                result(ok)
            }
        }

        suspend fun restoreBody(shown: Article, version: com.whitemoon319.ocvault.data.db.BodyVersion,
            copySuffix: String?): Article? = articleWrites.withLock {
            if (expected != shown || shown.projectId != currentProjectId.value) return@withLock null
            val saved = bodyArchive.restore(shown, version, copySuffix) ?: return@withLock null
            if (copySuffix == null) expected = saved
            saved
        }

        fun trash(draft: Article, result: (Boolean) -> Unit) = scope.launch {
            articleWrites.withLock {
                val original = expected
                val ok = original != null && repo.trashDraft(original, draft.copy(order = original.order))
                if (ok) {
                    expected = null
                    deletedIds += draft.id
                    forgetArticleDraft(draft.id)
                } else retainArticleDraft(draft)
                result(ok)
            }
        }

        fun save(draft: Article, result: (Article?) -> Unit) = scope.launch {
            articleWrites.withLock {
                val original = expected ?: return@withLock result(null)
                val next = if (draft.workId == original.workId && draft.book == original.book)
                    draft.copy(order = original.order) else draft
                val saved = try {
                    repo.updateChapter(original, next, fromEditor = true)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A rolled-back transaction must leave the last input recoverable.
                    null
                }
                if (saved != null) expected = saved
                result(saved)
            }
        }
    }

    fun updateChapter(expected: Article, next: Article, onResult: (Boolean) -> Unit) = scope.launch {
        onResult(expected.projectId == _currentProjectId.value && repo.updateChapter(expected, next) != null)
    }

    fun createArticle(draft: Article, onResult: (Boolean) -> Unit) = scope.launch {
        val pid = draft.projectId
        onResult(pid.isNotBlank() && pid == _currentProjectId.value && pid !in deletedIds &&
            repo.appendChapter(draft) && pid == _currentProjectId.value)
    }

    fun reorderArticles(expected: List<Article>, orderedIds: List<String>, failed: () -> Unit) = scope.launch {
        if (expected.firstOrNull()?.projectId != _currentProjectId.value ||
            !repo.reorderArticles(expected, orderedIds)) failed()
    }

    /**
     * 删除角色。
     *
     * [onDone] 在**落库之后**才触发，调用方靠它决定什么时候 onBack()。
     *
     * 原来是「先 onBack 再删」：列表立刻重组，那条记录还在、几十毫秒后
     * 又消失，肉眼看得见闪一下。更要命的是那一刻 onDispose 的
     * 「离开前保存」和删除在抢同一个 id，谁后落库谁赢 —— 保存后到
     * 就把 deleted 写回 false，记录当场复活。
     */
    fun deleteOc(id: String, onDone: () -> Unit = {}) {
        deletedIds += id
        scope.launch {
            repo.delete(id)
            onDone()
        }
    }

    /**
     * 从回收站恢复一条记录。
     *
     * 走 [VaultRepo.restoreItem]，不是 save* —— 后者会被「墓碑一律拒写」挡掉。
     * 恢复成功后解除当前 ViewModel 的保存限制。
     */
    fun restoreFromTrash(id: String) = scope.launch { if (repo.restoreItem(id)) deletedIds.remove(id) }

    internal suspend fun restoreTrashedRelation(row: TrashItem): Boolean {
        if (row.kind != Kind.Relation.wire || !repo.restoreItem(row.id, row.at)) return false
        deletedIds.remove(row.id)
        return true
    }

    /**
     * 整档导出成 JSON。写文件由调用方做（UI 走 SAF，不申请存储权限）。
     *
     * 失败抛出去：导出是用户主动点的，写不出来必须让他看见，不能静默返回空串。
     */
    val unreadable = repo.unreadable

    internal val worldFiles get() = repo.worldFiles
    internal suspend fun writeUpgradeCopy(file: java.io.File) = repo.writeUpgradeCopy(file)

    internal suspend fun exportAll(out: java.io.Writer) = repo.exportAll(out)

    /* --------------------------- 批量 --------------------------- */

    /**
     * 批量移动企划。
     *
     * 逐条读、逐条走 [VaultRepo.saveOc]，不拼批量 SQL —— 每条都要改历史版本、
     * 更新时间戳、置 dirty，这些逻辑全在 saveOc 里；绕过它写批量 UPDATE 等于把
     * 同步相关的四个字段各实现一遍，而且历史版本会静默丢掉。
     *
     * 已经在该企划里的跳过：否则 updatedAt 白白变新，记录被顶到列表最上面，
     * 用户会以为内容变了。
     */
    fun moveOcsTo(ids: Collection<String>, projectId: String) = scope.launch {
        if (projectId.isBlank()) return@launch
        ids.forEach { id ->
            val oc = repo.getOc(id) ?: return@forEach
            if (oc.projectId == projectId) return@forEach
            repo.saveOc(oc.copy(projectId = projectId, updatedAt = nowMs()))
        }
    }

    /**
     * 批量删除。
     *
     * 逐条走 [repo.delete]（打墓碑），并且先把 id 全部塞进 `deletedIds` ——
     * 那个黑名单是防「已删记录被迟到的保存写回来」的第二道闸。批量删如果绕过
     * 它，返回栈里还留着的那几页编辑页一旦触发 onDispose，就会把其中几条救回来。
     */
    fun deleteOcs(ids: Collection<String>, onDone: () -> Unit = {}) {
        ids.forEach { deletedIds += it }
        scope.launch {
            ids.forEach { repo.delete(it) }
            onDone()
        }
    }

    /* -------------------------- 世界 -------------------------- */

    internal data class MomentDraft(val oc: Oc, val event: TimelineEvent)
    private val momentDrafts = mutableMapOf<Pair<String, String>, MomentDraft>()
    internal fun retainedMoment(pid: String, id: String) = momentDrafts[pid to id]
    internal fun retainMoment(value: MomentDraft) { momentDrafts[value.oc.projectId to value.oc.id] = value }
    internal fun forgetMoment(pid: String, id: String) { momentDrafts.remove(pid to id) }

    internal data class WorldDraft(val entry: WorldEntry, val at: Stamp?, val event: TimelineEvent? = null)
    private val worldDrafts = mutableMapOf<String, WorldDraft>()
    internal fun retainedWorld(id: String) = worldDrafts[id]
    internal fun retainWorld(value: WorldDraft) { worldDrafts[value.entry.id] = value }
    internal fun forgetWorld(id: String) { worldDrafts.remove(id) }

    internal fun editWorld(base: WorldEntry, draft: WorldEntry, result: (Boolean) -> Unit) = scope.launch {
        result(base.id !in deletedIds && repo.editWorld(base, draft))
    }

    internal suspend fun restoreWorldNote(row: TrashItem) =
        row.kind == Kind.WorldNote.wire && repo.restoreItem(row.id, row.at)

    internal suspend fun restoreWorld(row: TrashItem, asRoot: Boolean = false): Boolean {
        val ids = repo.restoreWorld(row, asRoot) ?: return false
        deletedIds.removeAll(ids)
        return true
    }

    fun createWorld(parentId: String?, category: String, onCreated: (String?) -> Unit) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return onCreated(null)
        val blank = WorldEntry(
            projectId = pid,
            parentId = parentId,
            category = category.ifBlank { if (parentId == null) "世界" else "条目" },
            title = "",
            content = "",
        )
        scope.launch {
            onCreated(blank.id.takeIf { repo.createWorld(blank) && pid == _currentProjectId.value })
        }
    }

    suspend fun loadWorld(id: String): WorldEntry? = repo.getWorld(id)

    internal fun deleteWorldCascade(id: String, expected: Set<String>, onDone: (Boolean) -> Unit) {
        scope.launch {
            val removed = repo.deleteWorldTree(id, expected)
            deletedIds.addAll(removed)
            onDone(id in removed)
        }
    }

    /* -------------------------- 关系 -------------------------- */

    private val relationWrites = kotlinx.coroutines.sync.Mutex()
    // A null initial UI value means loading. A real empty Room result means missing.
    internal fun observePairData(pid: String) = combine(repo.observeOcs(pid), repo.observeRelations(pid)) { cast, bonds ->
        cast to bonds
    }

    internal fun observeQuotes(request: QuoteRequest) = repo.observeQuotes(request)
    internal suspend fun linkQuote(request: QuoteRequest, quote: FavoriteQuote, side: String) = relationWrites.withLock {
        currentProjectId.value == request.relation.projectId && repo.linkQuote(request, quote, side)
    }
    internal suspend fun unlinkQuote(r: Relation, link: DialogueLink) = relationWrites.withLock {
        currentProjectId.value == r.projectId && repo.unlinkQuote(r, link)
    }

    private val pendingRelations = mutableMapOf<String, Relation>()
    internal fun pendingRelation(id: String) = pendingRelations[id]
    internal fun retainRelation(draft: Relation) {
        if (draft.id !in deletedIds) pendingRelations[draft.id] = draft
    }
    internal fun forgetRelation(id: String) { pendingRelations.remove(id) }

    /** Each page owns its expected revision. Queue rapid edits, also across navigation. */
    inner class RelationWriter {
        private var expected: Relation? = null
        suspend fun load(id: String) = relationWrites.withLock { repo.getRelation(id).also { expected = it } }
        fun save(draft: Relation, axis: Timeline, done: (Boolean) -> Unit) = scope.launch {
            relationWrites.withLock {
                val base = expected ?: return@withLock done(false)
                if (draft.id in deletedIds) return@withLock done(false)
                val result = repo.updateRelation(base, draft, axis)
                if (result == null) retainRelation(draft) else {
                    expected = result
                    pendingRelations.remove(draft.id)
                }
                done(result != null)
            }
        }

        suspend fun restore(seq: Int, preview: String, shown: Timeline): Relation? = relationWrites.withLock {
            val base = expected ?: return@withLock null
            val result = repo.restoreRelationVersion(base, seq, preview, shown) ?: return@withLock null
            expected = result
            result
        }

        fun delete(done: (Boolean) -> Unit) = scope.launch {
            relationWrites.withLock {
                val base = expected ?: return@withLock done(false)
                if (!repo.deleteRelation(base)) return@withLock done(false)
                expected = null
                forgetRelation(base.id)
                deletedIds += base.id
                done(true)
            }
        }
    }

    fun createRelation(
        fromId: String,
        toId: String,
        direction: RelationDirection = RelationDirection.Directed,
        firstForPair: Boolean = false,
        onCreated: (String?) -> Unit,
    ) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return onCreated(null)
        val blank = Relation(
            id = newId(),
            projectId = pid,
            fromId = fromId,
            toId = toId,
            type = _settings.value.initialRelationType(pid),
            direction = direction,
        )
        scope.launch {
            val created = try {
                repo.createRelation(blank, firstForPair)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            onCreated(blank.id.takeIf { created && _currentProjectId.value == pid })
        }
    }

    /* -------------------------- 每日一问 -------------------------- */

    internal fun answerToday(
        key: com.whitemoon319.ocvault.ui.quiz.AnswerDraftKey, prompt: String, text: String, oc: Oc?,
    ) {
        scope.launch {
            answerDrafts.submit(key, text) {
                if (key.projectId != _currentProjectId.value || key.date != todayKey() ||
                    (oc != null && (key.ocId != oc.id || key.projectId != oc.projectId)) ||
                    prompt.isBlank()) return@submit false
                repo.recordAnswer(AnswerLog(
                    projectId = key.projectId, date = key.date, questionText = prompt,
                    answer = text.trim(), ocId = oc?.id.orEmpty(), ocName = oc?.name.orEmpty(),
                    createdAt = nowMs(),
                ))
            }
        }
    }

    fun addCustomQuestion(text: String, scopeName: String = "ANY") {
        val body = text.trim()
        if (body.isEmpty()) return
        scope.launch {
            repo.saveQuestion(Question(id = newId(), text = body, scope = scopeName, builtin = false))
        }
    }

    fun deleteQuestion(id: String) {
        deletedIds += id
        scope.launch { repo.deleteQuestion(id) }
    }

    /**
     * 跳过这一题 / 换一题。
     *
     * 两件事其实是同一件：把当前题记进「今天不想答」，选题会自动落到下一道。
     * 不删题、不标记答过 —— 答过是用户给过的回答，跳过只是这一次的事。
     */
    fun skipQuestion(q: Question) {
        val today = todayKey()
        val st = _settings.value
        val kept = if (st.skippedDate == today) st.skippedQuestions else emptyList()
        val next = st.copy(
            skippedDate = today,
            skippedQuestions = (kept + q.text).distinct(),
        )
        commitSettings(next)
    }

    /**
     * 改文章排版。
     *
     * 两项一起写：它们总是被同一张对话框改，分两次写会出现「缩进变了字号没变」
     * 的中间态。内容没变就直接返回 —— 点开对话框又原样关掉不该落一次库。
     */
    fun setArticleLayout(indent: Boolean, fontScale: Int) {
        val st = _settings.value
        if (st.articleIndent == indent && st.articleFontScale == fontScale) return
        val next = st.copy(articleIndent = indent, articleFontScale = fontScale)
        commitSettings(next)
    }

    /** 把今天跳过的题全部放回来 */
    fun clearSkippedQuestions() {
        val st = _settings.value
        if (st.skippedQuestions.isEmpty()) return
        val next = st.copy(skippedDate = "", skippedQuestions = emptyList())
        commitSettings(next)
    }

    /**
     * 改一条已有回答。
     *
     * 走 `saveAnswer` 的 upsert 路径（id 不变），所以版本链、同步、冲突处理
     * 全都是现成的 —— 不需要为此新造一条「编辑」通路。
     */
    fun updateAnswer(log: AnswerLog, text: String) {
        val body = text.trim()
        if (body.isEmpty() || body == log.answer) return
        scope.launch { repo.saveAnswer(log.copy(answer = body)) }
    }

    fun deleteAnswer(id: String) {
        deletedIds += id
        scope.launch { repo.deleteAnswer(id) }
    }

    /* -------------------------- 设置 -------------------------- */

    fun setDailyReminder(enabled: Boolean) = scope.launch {
        val next = _settings.value.copy(dailyReminder = enabled)
        commitSettings(next)
    }

    /**
     * 改提醒时刻（时 + 分）。
     *
     * 只写设置，不碰闹钟 —— 重排闹钟在 UI 层（`SettingsScreen` 拿到 Context 之后
     * 调 `Reminder.applySettings`）。VM 里没有 Context，也不该有。
     */
    fun setReminderTime(hour: Int, minute: Int) = scope.launch {
        val next = _settings.value.copy(
            reminderHour = hour.coerceIn(0, 23),
            reminderMinute = minute.coerceIn(0, 59),
        )
        commitSettings(next)
    }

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
        val merged = _settings.value.graphPos + pos
        /* 内容没变就不写：用户只是点了一下节点（没拖），不该产生一次数据库写入 + 一次同步 */
        if (merged == _settings.value.graphPos) return
        val next = _settings.value.copy(graphPos = merged)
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
        val left = _settings.value.graphPos.filterKeys { it !in mine }
        if (left == _settings.value.graphPos) return
        val next = _settings.value.copy(graphPos = left)
        commitSettings(next)
    }

    /* ═══════════ 关系图视图：默认视图在 Settings，专题图是独立记录 ═══════════ */

    /** 当前企划上次使用的视图 id；视图记录被删或状态未到时回退默认。 */
    private fun activeRelationGraphViewId(projectId: String): String {
        val ids = relationViews.value.filter { it.projectId == projectId }.mapTo(HashSet()) { it.id }
        return _settings.value.activeRelationGraphViewId(projectId, ids)
    }

    /** 写回默认视图配置（同时维护旧 relationGraphViews 镜像与 active id）。 */
    private fun saveDefaultRelationGraphView(
        projectId: String,
        view: RelationGraphNamedView,
        activeViewId: String,
    ) {
        val current = _settings.value
        val next = current.withDefaultGraphView(projectId, view, activeViewId)
        if (next !== current) commitSettings(next)
    }

    /** 只切换 active，不改视图内容。 */
    private fun setActiveRelationGraphView(projectId: String, viewId: String) {
        saveDefaultRelationGraphView(projectId, _settings.value.defaultRelationGraphView(projectId), viewId)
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
            val current = _settings.value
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
            val current = _settings.value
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
            val current = _settings.value.defaultRelationGraphView(projectId)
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
            _settings.value.defaultRelationGraphView(projectId)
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
    private suspend fun migrateRelationGraphViews(settings: Settings): Settings {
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

    /* ═══════════════════ 关系类型 ═══════════════════ */

    internal fun applyTypes(plan: TypePlan, done: (Boolean) -> Unit) {
        scope.launch {
            val saved = settingsWrites.withLock {
                val before = _settings.value
                if (before != plan.before || currentProjectId.value != plan.projectId) return@withLock false
                applyingTypes = true
                val ok = try {
                    repo.saveTypePlan(plan)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                } finally {
                    applyingTypes = false
                }
                val pending = _settings.value
                val next = if (ok) plan.applyTo(pending) else pending
                if (pending != before) commitSettings(next) else _settings.value = next
                ok
            }
            done(saved)
        }
    }

    /**
     * 设置某关系类型的视觉样式（颜色令牌 / 线型），按企划保存。
     * 传空的 [RelationTypeStyle] 等于清除覆盖，回到内置默认。
     */
    fun setRelationTypeStyle(projectId: String, type: String, style: RelationTypeStyle) {
        val t = type
        if (projectId.isBlank() || t.isBlank()) return
        val current = _settings.value.relationTypeStyles[projectId].orEmpty()
        val next = if (style.colorToken.isBlank() && style.lineStyle.isBlank()) {
            current - t
        } else {
            current + (t to style)
        }
        if (next == current) return
        val byProject = _settings.value.relationTypeStyles + (projectId to next)
        commitSettings(_settings.value.copy(relationTypeStyles = byProject))
    }

    /* -------------------------- 冲突 -------------------------- */

    private fun resolveAndRefresh(
        conflict: ConflictPreview, onRejected: () -> Unit, resolve: suspend () -> Boolean,
    ) = scope.launch {
        val before = _timeline.value
        val project = _currentProjectId.value
        if (!resolve()) return@launch onRejected()
        when (conflict.snapshot.kind) {
            Kind.Setting.wire -> reloadSyncedSettings()
            Kind.Timeline.wire -> if (conflict.snapshot.itemId == "timeline-$project") {
                val latest = timelineEditor.load(project)
                if (project == _currentProjectId.value && before === _timeline.value) _timeline.value = latest
            }
        }
    }

    fun resolveConflict(conflict: ConflictPreview, keepLocal: Boolean, onRejected: () -> Unit) =
        resolveAndRefresh(conflict, onRejected) { repo.resolveConflict(conflict.snapshot, keepLocal, conflict.localRev) }

    /** 「都留」：本地版本另存为副本，原条目采用服务端版本 */
    fun keepBoth(conflict: ConflictPreview, onRejected: () -> Unit) =
        resolveAndRefresh(conflict, onRejected) { repo.keepBothConflicts(conflict.snapshot, conflict.localRev) }

    /**
     * 生成一篇文章：这个角色在时间轴上的一生。
     *
     * ── 两个刻意的决定 ────────────────────────────────────────
     *
     * 1. **不计入码字**（countWords = false）。这是机器根据已有数据拼出来的，
     *    点一下就给今日字数加一千，那数字立刻是假的。
     *
     * 2. **不自动归卷**（book 留空）。生成完落到「未归类」，作者自己拖进
     *    该去的那一卷 —— 替他猜卷名是越界。
     */
    fun generateBiography(ocId: String, onCreated: (String) -> Unit = {}) {
        scope.launch {
            val oc = repo.getOc(ocId) ?: return@launch
            val tl = _timeline.value
            val suffix = "生平纪事"
            val article = Article(
                projectId = _currentProjectId.value,
                title = (oc.name.ifBlank { "未命名" }) + suffix,
                body = TimelineMath.biographyOf(tl.eras, tl.events, oc),
                category = "设定",
                linkedOcIds = listOf(oc.id),
            )
            repo.saveArticle(article, countWords = false)
            onCreated(article.id)
        }
    }

    /** 「按选择合并」：作者逐字段挑过，结果两边都不等于 */
    fun resolveConflictWith(conflict: ConflictPreview, payload: String, onRejected: () -> Unit) =
        resolveAndRefresh(conflict, onRejected) { repo.resolveConflictWith(conflict.snapshot, payload, conflict.localRev) }

    /* ═══════════════════ M3：版本历史 ═══════════════════ */

    suspend fun loadVersions(itemId: String) = repo.versionStore.versionHistory(itemId)

    suspend fun payloadAt(itemId: String, seq: Int): String? = repo.versionStore.payloadAt(itemId, seq)

    /** 当前内容的原始 payload，作为 diff 的「-」侧 */
    suspend fun currentPayload(itemId: String): String? = repo.rawItem(itemId)?.payload

    /**
     * 回滚后重新读一次领域对象。
     *
     * 编辑页的 draft 是本地状态，回滚改的是库 —— 不重新加载，界面上还是
     * 旧内容，作者会以为没生效然后保存一次，反而把刚滚回去的内容又覆盖掉。
     */
    suspend fun reloadOc(id: String): Oc? = repo.getOc(id)

    /** 回滚后重读关系。理由同 [reloadOc]：draft 是本地状态，不重读就看不到回滚 */
    suspend fun reloadRelation(id: String): Relation? = repo.getRelation(id)

    internal suspend fun restoreWorldVersion(id: String, seq: Int, expected: String) =
        repo.restoreWorldVersion(id, seq, expected)

    suspend fun reloadWorld(id: String): WorldEntry? = repo.getWorld(id)

    suspend fun restoreVersion(itemId: String, seq: Int, expectedPayload: String): Boolean =
        repo.versionStore.restoreVersion(itemId, seq, expectedPayload)
}

internal fun selectProject(ids: List<String>, current: String, saved: String): String = when {
    current in ids -> current
    saved in ids -> saved
    else -> ids.firstOrNull().orEmpty()
}
