package com.whitemoon319.ocvault.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.data.auth.Session
import com.whitemoon319.ocvault.data.repo.SearchHit
import com.whitemoon319.ocvault.data.repo.TrashItem
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintRequest
import com.whitemoon319.ocvault.data.net.LintIssue
import com.whitemoon319.ocvault.data.net.LintResponse
import com.whitemoon319.ocvault.data.net.MeResponse
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.AiGateway
import com.whitemoon319.ocvault.data.net.OcApi
import com.whitemoon319.ocvault.data.net.PolishRequest
import com.whitemoon319.ocvault.data.net.PolishResponse
import com.whitemoon319.ocvault.ui.text.diffText
import com.whitemoon319.ocvault.data.net.friendlyMessage
import com.whitemoon319.ocvault.data.net.QuizQuestion
import com.whitemoon319.ocvault.data.net.QuizRelation
import com.whitemoon319.ocvault.data.net.QuizRequest
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.db.SyncStateEntity
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.Volume
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WritingLog
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    fun login(username: String, password: String, onDone: (Boolean) -> Unit = {}) {
        if (_authBusy.value) return
        scope.launch {
            _authBusy.value = true
            _authError.value = null
            val r = auth.login(username, password)
            r.onFailure { _authError.value = friendlyMessage(it) }
            _authBusy.value = false
            onDone(r.isSuccess)
            if (r.isSuccess) refreshMe()
        }
    }

    fun logout() {
        scope.launch {
            auth.logout()
            _me.value = null
            _authError.value = null
        }
    }

    /**
     * 拉一次 /oc/me。
     *
     * 失败分两种：401 = 会话被吊销或过期，AuthProvider 会自己清本地，
     * 这里只需要把提示写出来；其它错误（网络不通）不打扰用户 ——
     * 设置页那一块显示成空即可，不能因为服务器抖一下就说人家登录失效。
     */
    fun refreshMe() {
        scope.launch {
            auth.me()
                .onSuccess { _me.value = it }
                .onFailure { e ->
                    if (e is ApiException && e.isUnauthorized) {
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
            _searching.value = true
            try {
                _searchHits.value = repo.searchAll(q)
            } finally {
                /* 取消时也要落回去，否则转圈永远不停 */
                _searching.value = false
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

    /* ---------------- 按当前企划过滤的三条主数据 ---------------- */

    val ocs: StateFlow<List<Oc>> =
        combine(allOcs, currentProjectId) { all, pid ->
            if (pid.isBlank()) emptyList() else all.filter { it.projectId == pid }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    val openConflicts: StateFlow<List<ConflictEntity>> = repo.observeOpenConflicts()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 今天该问什么。
     *
     * 题库是全局的，但「已答过哪些」也用全局视角判断 —— 换企划之后
     * 不该再问一遍同样的问题。
     */
    internal val answerDrafts = androidx.compose.runtime.mutableStateMapOf<
        com.whitemoon319.ocvault.ui.quiz.AnswerDraftKey, String>()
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

    val ai = AiController(app as OcApp, scope, currentProjectId, timeline, ocs, answers)

    init {
        scope.launch {
            /*
             * 启动顺序有讲究：
             *   1. ensureProjectScope 会顺手把没有归属的旧数据挂到默认企划
             *   2. 再读上次打开的企划；如果它已经被删了，退回第一个
             */
            val fallback = repo.ensureProjectScope()
            val s = repo.loadSettings()
            val all = repo.listProjects()
            val saved = s.currentProjectId
            val target = if (saved.isNotBlank() && all.any { it.id == saved }) saved else fallback

            _currentProjectId.value = target
            if (target != saved) {
                val next = s.copy(currentProjectId = target)
                repo.saveSettings(next)
                _settings.value = next
            } else {
                _settings.value = s
            }
            _settings.value = repo.touchActiveDay()
            /* 时间轴跟着企划走：启动时把上次那个企划的时间轴读出来 */
            _timeline.value = repo.loadTimeline(target)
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

    fun setCurrentProject(id: String) = scope.launch {
        _currentProjectId.value = id
        val next = _settings.value.copy(currentProjectId = id)
        repo.saveSettings(next)
        _settings.value = next
        /* 换企划 = 换一条时间轴。不重读的话会把上一个企划的事件显示在新企划里 */
        _timeline.value = repo.loadTimeline(id)
    }

    fun createProject(name: String, onCreated: (String) -> Unit = {}) {
        val p = Project(name = name.trim().ifBlank { "未命名企划" })
        scope.launch {
            repo.saveProject(p)
            setCurrentProject(p.id)
            onCreated(p.id)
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

    fun saveProject(project: Project) = saveGuarded(project.id) { repo.saveProject(project) }

    /* --------------------------- 卷 --------------------------- */

    /**
     * 当前企划的卷，顺序即目录顺序。
     *
     * ── 为什么要和文章对一遍 ────────────────────────────────────
     *
     * `volumes` 是后加的字段：老数据的文章里 `book` 有值，企划的 `volumes`
     * 却是空的。读的时候把「文章里出现过、但没登记」的卷补到末尾 ——
     * 老数据不用迁移，也不会出现「文章明明在、卷却不见了」。
     *
     * 补出来的卷只活在内存里，直到用户真的去排序或改名（那时整表落库）。
     * 单纯浏览列表不该每进一次页面就写一次库。
     */
    val volumes: StateFlow<List<Volume>> = combine(articles, currentProject) { list, proj ->
        val known = proj?.volumes.orEmpty()
        val names = known.map { it.name }
        val extra = list.asSequence()
            .map { it.book.trim() }
            .filter { it.isNotBlank() && it !in names }
            .distinct()
            .sorted()
            .map { Volume(name = it) }
            .toList()
        known + extra
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 整表落库：排序、新建、删除都走这里 */
    fun saveVolumes(list: List<Volume>) {
        val proj = currentProject.value ?: return
        saveProject(proj.copy(volumes = list))
    }

    /**
     * 改卷名 —— 一次改完所有归属于它的文章。
     *
     * 这是「卷是实体」真正省事的地方：原来要逐篇点开信息对话框，十篇就十次，
     * 中间漏一篇就分出一个只有一条的新卷。
     *
     * 顺序有讲究：**先改文章，再改卷表**。反过来的话，中间那一刻卷表里
     * 已经是新名字、文章的 `book` 还是旧名，上面那个合并逻辑会把旧名当成
     * 「未登记的卷」补回来 —— 目录里会短暂多出一卷。
     */
    fun renameVolume(oldName: String, newName: String) {
        val from = oldName.trim()
        val to = newName.trim()
        if (from == to) return
        scope.launch {
            articles.value.filter { it.book.trim() == from }.forEach { a ->
                repo.saveArticle(a.copy(book = to))
            }
            val proj = currentProject.value ?: return@launch
            saveProject(
                proj.copy(
                    volumes = proj.volumes.map {
                        if (it.name == from) it.copy(name = to) else it
                    }
                )
            )
        }
    }

    /**
     * 删掉一卷。
     *
     * 卷里的文章**不删**，只是 book 清空变成「未归类」。
     *
     * 为什么不做成「只从卷表移除」：`volumes` 的合并逻辑会把「文章里出现、
     * 但没登记」的卷补回来 —— 那样删了等于没删。要真删干净，就得同时
     * 把文章的 book 清掉。文章本身一条都不能少，那是稿子。
     */
    fun removeVolume(name: String) {
        val target = name.trim()
        if (target.isBlank()) return
        scope.launch {
            articles.value.filter { it.book.trim() == target }.forEach { a ->
                repo.saveArticle(a.copy(book = ""))
            }
            val proj = currentProject.value ?: return@launch
            saveProject(proj.copy(volumes = proj.volumes.filterNot { it.name == target }))
        }
    }

    /**
     * 新建一卷。
     *
     * 传当前完整列表（含 VM 补出来的那些），否则排序会丢：只存新加的那一卷，
     * 旧卷就都退化成「未登记」，下次进页面按字母重排。
     */
    fun addVolume(name: String) {
        val n = name.trim()
        if (n.isBlank()) return
        val cur = volumes.value
        if (cur.any { it.name == n }) return
        saveVolumes(cur + Volume(name = n))
    }

    /* --------------------------- 写作统计 --------------------------- */

    /**
     * 当前企划的日统计，按日期升序。
     *
     * 从库直接订阅，不在内存里再存一份：「今天多少字」必须跟着每次保存
     * 实时变，缓存 + 手动失效只多一个可能出错的地方。
     */
    val writingLogs: StateFlow<List<WritingLog>> =
        currentProjectId.flatMapLatest { pid ->
            if (pid.isBlank()) flowOf(emptyList()) else repo.observeWritingLogs(pid)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 另存为：复制出一篇独立的新文章。
     *
     * ── 为什么这个必须有 ────────────────────────────────────────
     *
     * 文章没有版本历史（800ms 自动保存会把库写爆，理由见 `saveArticle`），
     * 所以「改坏了」的退路只有一条：提前留个副本。这也正是那个 `history = false`
     * 的注释里承诺的东西 —— 之前一直没做。
     *
     * 副本不计入码字：点一下复制就 +5000 字，那数字立刻变成假的。
     */
    fun duplicateArticle(
        id: String,
        suffix: String = "",
        snapshot: Article? = null,
        onCreated: (String) -> Unit = {},
    ) {
        scope.launch {
            val src = snapshot?.takeIf { it.id == id } ?: repo.getArticle(id) ?: return@launch
            val copy = src.copy(
                id = newId(),
                title = (src.title + suffix).ifBlank { suffix },
                updatedAt = nowMs(),
            )
            repo.saveArticle(copy, countWords = false)
            onCreated(copy.id)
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
            val rest = repo.listProjects()
            if (_currentProjectId.value == id) {
                setCurrentProject(rest.firstOrNull()?.id ?: repo.ensureProjectScope())
            }
            onDone()
        }
    }

    /* --------------------------- OC --------------------------- */

    fun saveOc(oc: Oc) = saveGuarded(oc.id) { repo.saveOc(oc) }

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

    suspend fun loadArticle(id: String): Article? = repo.getArticle(id)

    fun saveArticle(a: Article) = scope.launch { repo.saveArticle(a) }

    fun createArticle(onCreated: (String) -> Unit = {}) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return
        val blank = Article(projectId = pid)
        scope.launch {
            repo.saveArticle(blank)
            onCreated(blank.id)
        }
    }

    /**
     * 按给定顺序重排文章。
     *
     * 只在 order 真的变了才写 —— 拖了一格又拖回去时不该产生任何写入
     * （每次写都会让这条记录变脏、进同步队列）。
     *
     * 序号取整列的下标（跨组连续编号）：排序键是「book → order」，
     * 同组内的相对大小才是关键，跨组之间谁大谁小没人关心。
     */
    fun reorderArticles(orderedIds: List<String>) {
        val projectId = _currentProjectId.value
        scope.launch { repo.reorderArticles(projectId, orderedIds) }
    }

    fun deleteArticle(id: String, onDone: () -> Unit = {}) {
        deletedIds += id
        scope.launch {
            repo.deleteArticle(id)
            onDone()
        }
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
     * 恢复之后不需要动 `deletedIds`：那个黑名单只为「同一个编辑会话里迟到的
     * onDispose 保存」服务，用户恢复后重新打开的编辑页是新会话，有自己的状态。
     */
    fun restoreFromTrash(id: String) = scope.launch { repo.restoreItem(id) }

    /**
     * 整档导出成 JSON。写文件由调用方做（UI 走 SAF，不申请存储权限）。
     *
     * 失败抛出去：导出是用户主动点的，写不出来必须让他看见，不能静默返回空串。
     */
    suspend fun exportAll(): String = repo.exportAll()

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

    fun saveWorld(entry: WorldEntry) = saveGuarded(entry.id) { repo.saveWorld(entry) }

    fun createWorld(parentId: String?, category: String, onCreated: (String) -> Unit) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return
        val blank = WorldEntry(
            projectId = pid,
            parentId = parentId,
            category = category.ifBlank { if (parentId == null) "世界" else "条目" },
            title = "",
            content = "",
        )
        scope.launch {
            repo.saveWorld(blank)
            onCreated(blank.id)
        }
    }

    suspend fun loadWorld(id: String): WorldEntry? = repo.getWorld(id)

    /**
     * 删一个世界条目时，它下面的子孙也要一起打墓碑。
     *
     * 否则会留下一堆 parentId 指向已删节点的孤儿 —— 树里看不见，
     * 但它们还在库里，以后同步还会推上去。
     *
     * 这里就是「世界条目删了又冒出来」的现场：目标 id 立刻登记，子孙在
     * 协程里递归算出来后追加登记 —— 每个 id 都在**它自己的墓碑落库之前**
     * 就进了登记表，所以那一瞬间的任何迟到保存都会被拦下。
     */
    fun deleteWorldCascade(id: String, onDone: () -> Unit = {}) {
        deletedIds += id
        scope.launch {
            suspend fun collect(target: String, all: List<WorldEntry>, acc: MutableSet<String>) {
                if (!acc.add(target)) return
                all.filter { it.parentId == target }.forEach { collect(it.id, all, acc) }
            }
            val all = repo.listWorlds()
            val ids = mutableSetOf<String>()
            collect(id, all, ids)
            ids.forEach {
                deletedIds += it
                repo.delete(it)
            }
            // 全部墓碑落库后才回调 —— 调用方靠它决定何时 onBack()
            onDone()
        }
    }

    /* -------------------------- 关系 -------------------------- */

    fun saveRelation(r: Relation) = saveGuarded(r.id) { repo.saveRelation(r) }

    suspend fun loadRelation(id: String): Relation? = repo.getRelation(id)

    fun deleteRelation(id: String, onDone: () -> Unit = {}) {
        deletedIds += id
        scope.launch {
            repo.delete(id)
            onDone()
        }
    }

    fun createRelation(fromId: String, toId: String, onCreated: (String) -> Unit) {
        val pid = _currentProjectId.value
        if (pid.isBlank()) return
        val blank = Relation(id = newId(), projectId = pid, fromId = fromId, toId = toId)
        scope.launch {
            repo.saveRelation(blank)
            onCreated(blank.id)
        }
    }

    /* -------------------------- 每日一问 -------------------------- */

    fun answerToday(question: Question, text: String, oc: Oc?) {
        val body = text.trim()
        if (body.isEmpty()) return
        val log = AnswerLog(
            projectId = oc?.projectId?.takeIf { it.isNotBlank() } ?: _currentProjectId.value,
            date = todayKey(),
            questionText = QuizBank.render(question.text, oc),
            answer = body,
            ocId = oc?.id.orEmpty(),
            ocName = oc?.name.orEmpty(),
            createdAt = nowMs(),
        )
        scope.launch { repo.saveAnswer(log) }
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
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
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
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
    }

    /** 把今天跳过的题全部放回来 */
    fun clearSkippedQuestions() {
        val st = _settings.value
        if (st.skippedQuestions.isEmpty()) return
        val next = st.copy(skippedDate = "", skippedQuestions = emptyList())
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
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
        repo.saveSettings(next)
        _settings.value = next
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
        repo.saveSettings(next)
        _settings.value = next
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
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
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
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
    }

    /* ═══════════════════ 时间轴 ═══════════════════ */
    /*
     * 状态（_timeline / timeline）声明在类的前面，和 _settings 放在一起 ——
     * 原因见那里的注释：init 会读它，而属性初始化按源码顺序执行。
     */

    /**
     * 重新读当前企划的时间轴。
     *
     * `timeline` 不做成 Flow<List<...>> 那样的响应式订阅：时间轴一条记录、一个企划
     * 一份，改动全部从 VM 自己的函数进来（没有别的地方会写它）。做成 Flow 只会
     * 多一层「库里变了但界面不知道」的复杂度。
     */
    private fun commitTimeline(next: Timeline) {
        val stamped = next.copy(updatedAt = nowMs())
        _timeline.value = stamped
        scope.launch { repo.saveTimeline(stamped) }
    }

    /** 新增或改一条事件。按 id 找，找不到就是新增 */
    fun upsertTimelineEvent(event: TimelineEvent) {
        val cur = _timeline.value
        val list = cur.events.toMutableList()
        val i = list.indexOfFirst { it.id == event.id }
        if (i >= 0) list[i] = event.copy(updatedAt = nowMs()) else list.add(event)
        commitTimeline(cur.copy(events = list))
    }

    /**
     * 把某个条目在某一时刻的覆盖层写进去。
     *
     * 时间点模式下角色页的每一次自动保存都走这里。
     *
     * ── 为什么先比一次 ──────────────────────────────────────────
     * 「切到某个时间点」这个动作本身会让草稿重建一次，触发一次自动保存；
     * 如果无脑写，来回切两下时间点就产生一串无意义的版本记录。内容一样就原样返回。
     *
     * 空 overlay + 该时刻没有事件 = 什么都不做：不建一个空事件污染时间轴。
     */
    fun setOverlayAt(targetId: String, stamp: Stamp, overlay: Map<String, String>) {
        val cur = _timeline.value
        val k = TimelineMath.orderKey(cur.eras, stamp) ?: return
        val i = cur.events.indexOfFirst { TimelineMath.orderKey(cur.eras, it.stamp) == k }
        val existing = if (i >= 0) cur.events[i].overrides[targetId].orEmpty() else emptyMap()
        if (existing == overlay) return
        val list = cur.events.toMutableList()
        if (i >= 0) {
            val ev = list[i]
            val m = ev.overrides.toMutableMap()
            if (overlay.isEmpty()) m.remove(targetId) else m[targetId] = overlay
            list[i] = ev.copy(overrides = m, updatedAt = nowMs())
        } else {
            if (overlay.isEmpty()) return
            list.add(TimelineEvent(stamp = stamp, overrides = mapOf(targetId to overlay)))
        }
        commitTimeline(cur.copy(events = list))
    }

    /**
     * 确保某一时刻存在一个条目（哪怕它还什么都没写）。
     *
     * 「新增时间点」按钮走这条：用户先声明「我要写 620 年的他」，再往里填。
     * 不建这个空壳的话，选择器里不会出现这一格，用户点了按钮看不到任何反应。
     */
    fun ensureMoment(stamp: Stamp) {
        val cur = _timeline.value
        val k = TimelineMath.orderKey(cur.eras, stamp) ?: return
        if (cur.events.any { TimelineMath.orderKey(cur.eras, it.stamp) == k }) return
        commitTimeline(cur.copy(events = cur.events + TimelineEvent(stamp = stamp)))
    }

    fun deleteTimelineEvent(id: String) {
        val cur = _timeline.value
        commitTimeline(cur.copy(events = cur.events.filterNot { it.id == id }))
    }

    /**
     * 删掉某个条目在某一时刻的覆盖 ——「这个时刻算了吧」。
     *
     * ── 为什么不直接 `deleteTimelineEvent` ──────────────────────
     *
     * 一条事件是「这一刻所有条目的变化」，`overrides` 里可能同时挂着三个角色
     * 和两个世界条目。在角色页点删除，本意只是「这个人这一刻的样子不写了」，
     * 删整条事件会把别人的那一刻一起抹掉，而且他们的数据不会出现在这个页面上，
     * 用户没有机会发现自己误伤。
     *
     * 所以只摘掉 `targetId` 那一份。摘完如果这条事件什么都不剩（没有覆盖、
     * 没有标题、没有备注），再整条去掉 —— 留一个空事件在时间轴上，除了多一格
     * 没有任何意义。
     */
    fun clearMoment(targetId: String, stamp: Stamp) {
        val cur = _timeline.value
        val k = TimelineMath.orderKey(cur.eras, stamp) ?: return
        val i = cur.events.indexOfFirst { TimelineMath.orderKey(cur.eras, it.stamp) == k }
        if (i < 0) return
        val ev = cur.events[i]
        val rest = ev.overrides - targetId
        val list = cur.events.toMutableList()
        if (rest.isEmpty() && ev.title.isBlank() && ev.note.isBlank()) {
            list.removeAt(i)
        } else {
            list[i] = ev.copy(overrides = rest, updatedAt = nowMs())
        }
        commitTimeline(cur.copy(events = list))
    }

    fun upsertTimelineEra(era: Era) {
        val cur = _timeline.value
        val list = cur.eras.toMutableList()
        val i = list.indexOfFirst { it.id == era.id }
        if (i >= 0) list[i] = era else list.add(era)
        commitTimeline(cur.copy(eras = list))
    }

    /**
     * 删一个纪元。**至少留一个**，且把引用它的事件挪到剩下的第一个纪元上。
     *
     * 不挪的话，那些事件的时间点会指向一个不存在的纪元 —— `eraOf` 会回退到第一个，
     * 表面上还能显示，但用户改纪元起点后这些事件的年份含义就悄悄变了。
     * 显式改写、当场可见，比悄悄回退强。
     */
    fun deleteTimelineEra(id: String) {
        val cur = _timeline.value
        if (cur.eras.size <= 1) return
        val rest = cur.eras.filterNot { it.id == id }
        val fallback = rest.firstOrNull()?.id ?: return
        commitTimeline(
            cur.copy(
                eras = rest,
                events = cur.events.map { e ->
                    if (e.stamp.eraId == id) e.copy(stamp = e.stamp.copy(eraId = fallback)) else e
                },
            )
        )
    }

    /* ═══════════════════ 关系类型 ═══════════════════ */

    /**
     * 记一个用户自己起的关系类型。
     *
     * 只加不删，这是有意的：删掉一个类型之后，已经用了它的关系怎么办？
     * 要么变成「孤儿类型」（显示正常、但不在候选里，用户再也选不到），
     * 要么被强行改写成别的值（等于悄悄改用户的数据）。两条都不好，
     * 所以这一版只给「加」。真要删，得先有一个「把这个类型改成什么」的迁移界面。
     *
     * 与内置类型重名、或已经加过 → 直接忽略，不报错。用户不该因为
     * 「这个名字已经有了」而看到一个失败提示。
     */
    fun addRelType(name: String) {
        val n = name.trim().take(12)
        if (n.isBlank()) return
        val cur = _settings.value
        if (Relation.TYPES.contains(n) || cur.relTypes.contains(n)) return
        val next = cur.copy(relTypes = cur.relTypes + n)
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
    }

    /**
     * 删一个自定义关系类型。
     *
     * ── 为什么不是无条件删 ──────────────────────────────────────
     *
     * 上面的注释说过：删掉类型之后，已经用了它的关系会变成「孤儿」——
     * 显示得出来、候选里却没有，用户再也选不到它，也改不掉（改的时候
     * 得先把那个词删掉）。那不是删除，是把数据弄脏。
     *
     * 所以先数一遍还有多少段关系在用：
     *   · 没有 → 直接删；
     *   · 有 → 不删，返回 false，让界面告诉用户「还有 N 段在用」。
     *
     * 返回 true 表示「现在这个类型不在自定义列表里了」（删成功，或本来就没有）。
     */
    fun removeRelType(name: String): Boolean {
        val n = name.trim()
        if (n.isBlank()) return true
        val cur = _settings.value
        if (!cur.relTypes.contains(n)) return true
        if (allRelations.value.any { r -> r.typeList.contains(n) }) return false
        val next = cur.copy(relTypes = cur.relTypes - n)
        scope.launch {
            repo.saveSettings(next)
            _settings.value = next
        }
        return true
    }

    /** 还有几段关系在用这个类型 —— 给提示文案用 */
    fun relTypeUsage(name: String): Int {
        val n = name.trim()
        return if (n.isBlank()) 0 else allRelations.value.count { it.typeList.contains(n) }
    }

    /* -------------------------- 冲突 -------------------------- */

    /* ═══════════════════ M3：同步 ═══════════════════ */

    private val _syncBusy = MutableStateFlow(false)
    val syncBusy: StateFlow<Boolean> = _syncBusy.asStateFlow()

    /**
     * 上一次同步的一句话结果。null = 还没同步过。
     *
     * 不做成弹窗/toast：同步是后台行为，成功不需要打断用户。
     * 失败时这行字会留在设置页，他什么时候看都行。
     */
    private val _syncNote = MutableStateFlow<String?>(null)
    val syncNote: StateFlow<String?> = _syncNote.asStateFlow()
    /**
     * 同步状态：上次成功的时间、上次失败的原因。
     *
     * 这个字段（`SyncStateEntity`）从建表起就在写，但**从来没有被读过** ——
     * 界面上只能看到「已同步 / N 条待同步」，看不到「上次是什么时候」
     * 和「上次为什么失败」。同步悄悄失败了，用户只会觉得数据没上去。
     */
    val syncState: StateFlow<SyncStateEntity?> = repo.observeSyncState()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    fun syncNow() = scope.launch {
        if (_syncBusy.value) return@launch
        _syncBusy.value = true
        _syncNote.value = null
        val report = syncEngine.syncNow()
        _syncNote.value = report.summary
        _syncBusy.value = false
    }

    /**
     * 自动同步。
     *
     * 触发点：应用启动、离开编辑页。
     *
     * 和 [syncNow] 的区别：
     *
     * 1. **静默** —— 失败不弹任何东西。离线是常态，出门就没网，
     *    每次退出编辑都弹一个「同步失败」等于天天报假警。
     * 2. **节流 5 秒** —— 连着开关几个编辑页不该发几次请求。
     * 3. **未登录直接跳过** —— 没账号的人本来就没有同步这件事。
     *
     * 真正的内容安全由本地库保证：所有编辑都先落本地，同步只是把本地
     * 推上去的附加动作。同步失败不会丢一个字。
     */
    fun autoSync() {
        if (_syncBusy.value) return
        /*
         * 能不能自动同步，取决于当前后端「准备好了没有」，而不是「登没登录」。
         *
         * 原来这里写的是 `auth.current() == null` 就 return —— 换成 WebDAV 之后
         * 那条判断会让整个自动同步永久失效：WebDAV 用户根本不登录，
         * 于是应用启动、离开编辑页都不再触发同步，而他不会看到任何报错。
         */
        val cfg = com.whitemoon319.ocvault.data.sync.SyncBackendStore.config.value
        val ready = when (cfg.type) {
            com.whitemoon319.ocvault.data.sync.SyncBackendType.OcService -> auth.current() != null
            com.whitemoon319.ocvault.data.sync.SyncBackendType.WebDav -> cfg.davReady
        }
        if (!ready) return

        val now = System.currentTimeMillis()
        if (now - lastAutoSyncAt < AUTO_SYNC_MIN_GAP_MS) return
        lastAutoSyncAt = now

        scope.launch {
            _syncBusy.value = true
            val report = syncEngine.syncNow()
            // 失败也写进 note —— 用户下次进设置页能看见，但不打断他
            _syncNote.value = report.summary
            _syncBusy.value = false
        }
    }

    private var lastAutoSyncAt = 0L

    private companion object {
        /**
         * 自动同步最小间隔。
         *
         * 5 秒足够挡住「连续退出几个编辑页」这种抖动，又不会让用户等太久。
         * 这个值不需要精确 —— 同步本来就只是把本地推上去，晚 5 秒没有代价。
         */
        const val AUTO_SYNC_MIN_GAP_MS = 5_000L

        /** 搜索防抖。250ms 是「打字停顿」的下限，再短就起不到合并作用 */
        const val SEARCH_DEBOUNCE_MS = 250L
    }

    fun clearSyncNote() {
        _syncNote.value = null
    }

    fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean) = scope.launch {
        repo.resolveConflict(conflict, keepLocal)
    }

    /** 「都留」：本地版本另存为副本，原条目采用服务端版本 */
    fun keepBoth(conflict: ConflictEntity) = scope.launch {
        repo.keepBothConflicts(conflict)
    }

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
    fun resolveConflictWith(conflict: ConflictEntity, payload: String) = scope.launch {
        repo.resolveConflictWith(conflict, payload)
    }

    /* ═══════════════════ M3：版本历史 ═══════════════════ */

    private val _versionList = MutableStateFlow<List<com.whitemoon319.ocvault.data.repo.VersionHistory.VersionInfo>>(emptyList())
    val versionList: StateFlow<List<com.whitemoon319.ocvault.data.repo.VersionHistory.VersionInfo>> = _versionList.asStateFlow()

    /** 打开历史面板时拉一次。历史不在后台变，不需要 Flow */
    suspend fun loadVersions(itemId: String) {
        _versionList.value = repo.versionStore.versionHistory(itemId)
    }

    /** 某一版的完整 payload。diff 面板用它和当前版本比 */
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

    /** 世界条目回滚后重读。理由同上 */
    suspend fun reloadWorld(id: String): WorldEntry? = repo.getWorld(id)

    /**
     * 回滚。
     *
     * 回滚后重新读一次历史 —— 它是「一次新编辑」，所以列表会多一条。
     * 这不是 bug：用户必须能看到「我滚回去这件事本身也被记录下来了」，
     * 否则他没法再滚回来。
     */
    fun restoreVersion(itemId: String, seq: Int) = scope.launch {
        repo.versionStore.restoreVersion(itemId, seq)
        _versionList.value = repo.versionStore.versionHistory(itemId)
    }
}
