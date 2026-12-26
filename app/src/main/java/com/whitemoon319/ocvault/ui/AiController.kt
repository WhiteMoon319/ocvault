package com.whitemoon319.ocvault.ui
import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.FieldSuggestion
import com.whitemoon319.ocvault.data.net.LintRequest
import com.whitemoon319.ocvault.data.net.LintIssue
import com.whitemoon319.ocvault.data.net.LintResponse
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
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.EventEdit
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.data.roleplay.SliceClock
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.describedText
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.worldsAt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

import kotlinx.coroutines.flow.first

class AiController internal constructor(
    private val app: OcApp,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val currentProjectId: StateFlow<String>,
    private val timeline: StateFlow<Timeline>,
    private val ocs: StateFlow<List<Oc>>,
    private val answers: StateFlow<List<AnswerLog>>,
) {
    private val auth = app.auth

    /* ═══════════════════ M2：AI 出题（手动触发） ═══════════════════ */

    /**
     * 本次会话里 AI 出的题。
     *
     * **不落库**，是刻意的：AI 的题是「这一批候选」，作者从里面挑一道来答。
     * 落库会污染题库（题库是作者自己攒的问题），而且下次打开还在，会让人
     * 以为这些是他自己写的。答案会落库，题面跟着答案存在 AnswerLog 里。
     */
    private val _aiQuestions = MutableStateFlow<List<QuizQuestion>>(emptyList())
    val aiQuestions: StateFlow<List<QuizQuestion>> = _aiQuestions.asStateFlow()

    private val _aiBusy = MutableStateFlow(false)
    val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()

    /** 给用户看的说明：被丢了几道、是否截断、或者失败原因 */
    private val _aiNote = MutableStateFlow<String?>(null)
    val aiNote: StateFlow<String?> = _aiNote.asStateFlow()

    private var quizRevision = 0L

    fun clearAi() {
        quizRevision++
        _aiQuestions.value = emptyList()
        _aiNote.value = null
    }

    /**
     * 让 AI 出几道题。
     *
     * 实测一次约 10 秒，所以**必须手动触发**，不能挂在页面打开上。
     * 失败不自动降级到本地题库 —— 用户点了没反应比悄悄换成本地题更好理解。
     */
    fun requestAiQuestions(count: Int = 5) {
        if (_aiBusy.value) return
        val sourceProject = currentProjectId.value
        val revision = quizRevision
        fun current() = revision == quizRevision && currentProjectId.value == sourceProject
        _aiBusy.value = true
        scope.launch {
            try {
                _aiNote.value = null

                val s = auth.current()
                if (!current()) return@launch
                if (s == null && !AiConfig.isActive()) {
                    _aiNote.value = "请先在设置里登录云端账号"
                    return@launch
                }

                val ocList = ocs.value.filter { it.projectId == sourceProject }
                if (ocList.isEmpty()) {
                    _aiNote.value = "当前企划还没有角色，AI 没有可读的档案"
                    return@launch
                }

                /*
                 * digest 是扁平的「字段名 → 值」，服务端直接 Object.entries() 摊成行。
                 * 多个角色靠「角色名·字段名」做前缀区分 —— 不这样的话第二个角色的
                 * 「弱点」会覆盖第一个的，模型看到的是残缺档案。
                 */
                /*
                 * 重名处理。
                 *
                 * 两个角色都叫「未命名」时，digest 的 key 会撞：`who·弱点` 只有
                 * 一个位置，第二个角色的同名字段会覆盖第一个 —— 模型看到的是
                 * 残缺档案，还会把两个不同的人当成同一个。给重名的加序号。
                 */
                val nameOf = quizLabels(ocList.map { it.id to it.name })
                val digest = buildMap {
                    ocList.forEach { oc ->
                        val who = nameOf[oc.id] ?: "未命名"
                        if (oc.subtitle.isNotBlank()) put("$who·定位", oc.subtitle)
                        oc.fields.forEach { f ->
                            if (f.name.isNotBlank() && f.value.isNotBlank()) {
                                put("$who·${f.name}", f.value)
                            }
                        }
                    }
                }
                /*
                 * 一个字段都没有就直接说清楚，不再发这次请求。
                 *
                 * 实测（2026-12-06，真实接口）：digest 为空时服务端返回
                 * `{"questions":[],"dropped":0,"usage":{"inTok":257,"outTok":131}}`
                 * —— 它不报错，只是没素材可出。客户端拿到空列表再说「没给出能用的
                 * 题」，用户会以为是 AI 坏了或者登录有问题。而且这次调用已经花掉
                 * 257 输入 token 和十秒钟。
                 */
                if (digest.isEmpty()) {
                    _aiNote.value = "档案里还没有任何内容。AI 只能基于你写下的字段出题 —— " +
                        "先在角色里填几项（名字、定位、弱点都行），再来。"
                    return@launch
                }
                val relDto = app.repo.observeRelations(sourceProject).first().mapNotNull { r ->
                    val a = nameOf[r.fromId] ?: return@mapNotNull null
                    val b = nameOf[r.toId] ?: return@mapNotNull null
                    QuizRelation(from = a, to = b, type = r.type, note = r.fromView.take(40))
                }

                // 服务端只取最后 40 条，这里给全量也没用
                val asked = answers.value.asSequence().filter { it.projectId == sourceProject }
                    .take(40).map { it.questionText }.toList()

                val req = QuizRequest(
                    count = count.coerceIn(1, 12),
                    digest = digest,
                    relations = relDto,
                    asked = asked,
                )

                /*
                 * OcApi.quiz 直接返回 QuizResponse，失败是抛 ApiException ——
                 * 不是 Result，不能接 onSuccess/onFailure（那套只有 Result 才有）。
                 */
                if (!current()) return@launch
                val r = AiGateway.quiz(app, s?.token, req)
                if (!current()) return@launch
                val idByName = nameOf.entries.associate { it.value to it.key }
                _aiQuestions.value = r.questions.map { question ->
                    val target = question.targetOcId
                    question.copy(targetOcId = idByName[target] ?: target?.takeIf { it in nameOf })
                }
                /*
                 * 出题这一路早就在 viewModelScope 里跑，本来就是「后台」的；
                 * 缺的是**跑完怎么让人知道**。用户为了等它可能已经翻到别的
                 * 页面，回来看到的是「没反应」。
                 */
                emitHint(
                    if (r.questions.isEmpty()) "AI 这次没给出能用的题"
                    else "出了 ${r.questions.size} 道题"
                )
                _aiNote.value = buildString {
                    if (r.questions.isEmpty()) append("AI 这次没给出能用的题")
                    if (r.dropped > 0) {
                        if (isNotEmpty()) append("；")
                        append("${r.dropped} 道题拿不出档案依据，已丢弃")
                    }
                    if (r.truncated) {
                        if (isNotEmpty()) append("；")
                        append("输出被截断，题目可能不完整")
                    }
                }.ifBlank { null }
            /*
             * 取消不算失败。
             *
             * CancellationException 是 Exception 的子类，被下面那个 catch 接住之后
             * 就变成「AI 请求失败」—— 用户明明只是退出了页面，回来还看到一条红字。
             * 而且吞掉取消信号会让协程不能按预期退出。
             */
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                /* 同上：e.message 是给开发者看的，用户只需要知道「为什么失败」 */
                val why = friendlyMessage(e)
                _aiQuestions.value = emptyList()
                _aiNote.value = why
                emitHint(R.string.hint_quiz_failed, why)
            } finally {
                _aiBusy.value = false
            }
        }
    }

    /**
     * 结构化回填：一段随手写的文本 → 若干档案字段。
     *
     * 返回的每项带 confidence（模型自评 0-1）。**UI 必须让作者自己勾选**，
     * 不能全量写进档案 —— 模型会抽错、会重复你说过的话、也会把形容词当
     * 字段值。这里是「建议」，不是「结果」。
     */
    private suspend fun structureText(rawText: String): Result<List<FieldSuggestion>> {
        val s = auth.current()
        if (s == null && !AiConfig.isActive()) return Result.failure(ApiException(401, "no_session", "请先在设置里登录云端账号"))
        val text = rawText.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("先贴一段文字"))
        }
        if (text.length > 8000) {
            return Result.failure(
                IllegalArgumentException("一次最多 8000 字，现在 ${text.length} 字")
            )
        }
        return runCatching { AiGateway.structure(app, s?.token, text).fields }
            .onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
    }

    /**
     * AI 挑刺：拿这个角色的字段去找自相矛盾之处。
     *
     * 两个刻意的取舍：
     *
     * 1. **digest 只放其他角色，不放自己**。自己已经在 entry 里了，再塞一遍
     *    会让提示词里的「本次条目」和「全档摘要」互相打架，模型会开始
     *    「某某和某某不一致」这种自己跟自己比的废话。
     *
     * 2. **digest 上限 80 条**。30 个角色 × 15 字段 = 450 条，全塞进去这次
     *    调用会从 10 秒变成半分钟，而且模型读长了会开始瞎编。截断是必要的
     *    恶，只是不能静默截 —— 所以 [LintResponse.truncated] 要往上报。
     */
    private suspend fun lintOc(
        oc: Oc,
        others: List<Oc>,
        source: EventEdit?,
        mode: String = "moment",
        worlds: List<WorldEntry> = emptyList(),
    ): Result<LintResponse> {
        val s = auth.current()
        if (s == null && !AiConfig.isActive()) return Result.failure(ApiException(401, "no_session", "请先在设置里登录云端账号"))

        val tl = timeline.value
        if (oc.projectId != currentProjectId.value || tl.projectId != oc.projectId ||
            source != null && (source.expected != tl || source.target != oc.id)) {
            return Result.failure(ApiException(409, "stale", app.getString(R.string.rp_stale)))
        }
        val at = source?.event?.stamp
        val anchor = source?.let { edit -> SliceAnchor(edit.event.stamp, eventId = edit.event.id.takeIf { edit.exact }) }
        val entry = buildMap {
            if (oc.name.isNotBlank()) put("名字", oc.name)
            if (oc.subtitle.isNotBlank()) put("定位", oc.subtitle)
            /* 角色定位从来没进过 prompt —— 挑刺根本看不到它，这是老缺陷，顺手补上 */
            if (oc.role.isNotBlank()) put("角色定位", oc.role)
            oc.fields.forEach { f ->
                if (f.name.isNotBlank() && f.value.isNotBlank()) put(f.name, f.value)
            }
            /*
             * 时刻写进 entry，而不是给请求加一个 atLabel 字段。
             * 模型读到的就是一句人话，服务端也不用知道纪元长什么样。
             */
            at?.let { put("所处时刻", "（以下都是「${TimelineMath.timelineStampLabel(tl.eras, it)}」的状态）") }
        }
        if (entry.isEmpty()) {
            return Result.failure(IllegalArgumentException("这个角色还没填内容，没什么可挑的"))
        }

        val digest = linkedMapOf<String, String>()
        var truncatedByClient = false
        val peers = others.filter { it.projectId == oc.projectId && it.id != oc.id }
        val cast = if (anchor == null) peers else {
            val clock = SliceClock(tl, anchor)
            TimelineMath.castThrough(peers, tl.chronological().filter { clock.includes(it.stamp, it.id) })
        }
        val labels = quizLabels(cast.map { it.id to it.name })
        outer@ for (o in cast) {
            for (f in o.fields) {
                if (f.value.isBlank()) continue
                if (digest.size >= 80) {
                    truncatedByClient = true
                    break@outer
                }
                digest["${labels.getValue(o.id)}·${f.name}"] = f.value
            }
        }

        // Free-form lore is evidence for the author, never an unconditional rule.
        if (at != null) {
            val related = tl.worldsAt(worlds.filter { oc.id in it.linkedOcIds }, anchor)
            if (related.size > 3) truncatedByClient = true
            related.take(3).forEachIndexed { index, w ->
                val text = w.describedText()
                if (text.length > 480) truncatedByClient = true
                digest["世界背景 ${index + 1} · ${w.title}（${w.category}，仅供参考）"] =
                    text.take(480).dropLastWhile { it.isHighSurrogate() }
            }
        }

        val timelineText = if (mode == "timeline") {
            TimelineMath.timelineDigest(tl.eras, tl.events, oc)
        } else {
            ""
        }

        return runCatching {
            val resp = AiGateway.lint(
                app,
                s?.token,
                LintRequest(
                    entry = entry,
                    digest = digest,
                    mode = mode,
                    timeline = timelineText,
                ),
            )
            // 客户端截断也要报上去，和「模型输出截断」合并成一个信号：
            // 两者都意味着「这次的结果不全」
            if (truncatedByClient) resp.copy(truncated = true) else resp
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }
    /* ═══════════════ 后台 AI 任务：拆字段 / 挑刺 ═══════════════ */

    /**
     * 一次「拆字段」任务的状态。
     *
     * ── 为什么状态要活在 ViewModel 里 ──────────────────────────
     *
     * 原来这两个 AI 调用跑在对话框的 rememberCoroutineScope 里：对话框一关
     * （或者用户按返回），协程连同请求一起被取消 —— 而服务端那边早就开始
     * 计费、模型已经在思考了。用户看到的是「点了取消，什么都没发生」，
     * 实际上那次调用花掉了钱，结果被扔了。
     *
     * 挪到 viewModelScope 之后：页面怎么翻都不影响请求，结果留在 flow 里，
     * 回到这个角色时还在。跑完由 [emitHint] 弹一句提示。
     */
    data class EditorKey(val ocId: String, val at: Stamp?, val eventId: String?)

    data class StructureState(
        val key: EditorKey,
        /** 原文也存下来，窗口关掉再打开时不用重新贴 */
        val raw: String = "",
        val busy: Boolean = false,
        /** 请求已结束（成功或失败）。busy = false 且 done = true 才算有结果可看 */
        val done: Boolean = false,
        val fields: List<FieldSuggestion> = emptyList(),
        val error: String? = null,
    )

    data class LintState(
        val key: EditorKey,
        val mode: String,
        val busy: Boolean = false,
        val done: Boolean = false,
        /** null = 没跑过；空列表 = 跑完了但没挑出问题 —— 这两个语义必须分开 */
        val issues: List<LintIssue>? = null,
        val truncated: Boolean = false,
        val error: String? = null,
    )

    private val _structure = EditorTasks<EditorKey, StructureState>()
    val structure = _structure.states

    private val _lint = EditorTasks<EditorKey, LintState>()
    val lint = _lint.states

    /**
     * 给用户的一句话提示（VaultApp 里转成 Toast）。
     *
     * extraBufferCapacity 不能省：默认 0 缓冲的 MutableSharedFlow 在没有
     * 活跃订阅者时 tryEmit 直接返回 false，提示会被静默丢掉 —— 而「任务
     * 在后台跑完的那一刻」正是最可能没有订阅者的时候（用户切到了别的页面）。
     */
    private val _hint = MutableSharedFlow<UiHint>(extraBufferCapacity = 4)
    val hint: SharedFlow<UiHint> = _hint

    /**
     * 发一条给用户的提示。
     *
     * 传**资源 id + 参数**，不传拼好的字符串：VM 里没有 Context，也不该为一句
     * Toast 去拿一个；更要紧的是它不知道用户此刻开的是白话还是雅言（那是 UI 层
     * 的 StylePref），拼好的串会绕过 `tr()`，切了文风也不变。
     */
    private fun emitHint(@StringRes res: Int, vararg args: Any) {
        _hint.tryEmit(UiHint(res = res, args = args.toList()))
    }

    /**
     * 过渡期用：还在拼字符串的调用点走这条。
     *
     * 留着重载而不是一次性全改，是为了让迁移能分多次提交、每次都编译得过 ——
     * 一次改十几个调用点又改签名，出问题时很难定位是哪一处。剩下的调用点
     * 会在后续提交里搬过去。
     */
    private fun emitHint(msg: String) {
        _hint.tryEmit(UiHint(raw = msg))
    }

    fun setStructureRaw(key: EditorKey, raw: String) {
        val current = _structure.states.value[key]
        if (current?.busy == true) return
        _structure.put(key, if (raw.isEmpty()) null else StructureState(key = key, raw = raw))
    }

    fun clearStructure(expected: StructureState) {
        if (!expected.busy) _structure.replace(expected.key, expected, null)
    }

    /* ═══════════════ 文章校对 / 润色 ═══════════════ */

    /**
     * 一次文章校对任务。
     *
     * ── 为什么要存 [original] ─────────────────────────────────
     *
     * 一次请求要十几秒到一分钟。这段时间用户完全可能接着往下写 ——
     * 结果回来直接覆盖，就把这期间打的全抹了，而且**撤不回来**：
     * 正文是 BasicTextField 的本地 state，没有 undo 栈。
     *
     * 所以提交时留一份原文快照，采用前和当前正文比对。不一致就把这件事
     * 说出来，让用户自己决定要不要覆盖。
     */
    data class PolishState(
        val articleId: String,
        val mode: String = "proof",
        val busy: Boolean = false,
        val done: Boolean = false,
        /** 提交那一刻的正文。采用前用来判断「这期间用户是不是又改了」 */
        val original: String = "",
        /** null = 还没结果；非空 = 拿到了改好的全文 */
        val result: PolishResponse? = null,
        val error: String? = null,
    )

    private val _polish = EditorTasks<String, PolishState>()
    val polish = _polish.states

    private var polishJob: kotlinx.coroutines.Job? = null

    fun clearPolish(expected: PolishState) {
        if (!expected.busy) _polish.replace(expected.articleId, expected, null)
    }

    fun stopPolish(expected: PolishState) {
        if (!expected.busy || !_polish.replace(expected.articleId, expected, null)) return
        polishJob?.cancel()
        polishJob = null
    }

    /**
     * 发起一次校对 / 润色。
     *
     * [text] 是发起那一刻的正文快照，不是引用：用户会在等待期间继续打字，
     * 而这次请求要处理的是「按下去那一刻的稿子」。
     */
    fun startPolish(articleId: String, text: String, mode: String = "proof") {
        if (_polish.states.value.values.any { it.busy }) {
            emitHint(R.string.hint_polish_running)
            return
        }
        if (text.isBlank()) {
            emitHint(R.string.hint_polish_empty)
            return
        }
        val request = PolishState(
            articleId = articleId,
            mode = mode,
            busy = true,
            original = text,
        )
        val key = articleId
        _polish.put(key, request)
        emitHint(R.string.hint_polish_started)
        polishJob = scope.launch {
            val r = runCatching {
                /*
                 * 自带 key 时不需要登录 —— 这是那条路存在的意义之一：
                 * 没账号也能用 AI。所以这里只在「走内置后端」时才把
                 * 没有会话当成错误。
                 */
                val s = auth.current()
                if (s == null && !AiConfig.isActive()) {
                    throw ApiException(401, "no_session", "请先在设置里登录云端账号")
                }
                AiGateway.polish(
                    app,
                    s?.token,
                    PolishRequest(text = text, mode = mode),
                )
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
            }

            // 同一条目关闭后可立即重试，旧结果只能写回原请求。
            val cur = request
            if (!_polish.replace(key, request, r.fold(
                onSuccess = {
                    if (it.truncated || it.text.isBlank()) cur.copy(
                        busy = false, done = true,
                        error = app.getString(R.string.art_ai_incomplete),
                    ) else cur.copy(busy = false, done = true, result = it)
                },
                onFailure = { cur.copy(busy = false, done = true, error = friendlyMessage(it)) },
            ))) return@launch
            r.fold(
                /* 提示里的「N 处」也走本地 diff，和面板里显示的数字必须是同一个 */
                onSuccess = {
                    if (it.truncated || it.text.isBlank()) emitHint(R.string.art_ai_incomplete)
                    else {
                        val changed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            diffText(text, it.text).changed
                        }
                        emitHint(R.string.hint_polish_done, changed)
                    }
                },
                onFailure = { emitHint(R.string.hint_polish_failed, friendlyMessage(it)) },
            )
        }
    }

    /**
     * 后台拆字段。
     *
     * 调用后立刻返回，UI 应该把这个窗口关掉 —— 让用户盯着一个转圈十秒钟
     * 什么也做不了，而这十秒里服务端已经在算钱。
     */
    fun startStructure(key: EditorKey, raw: String) {
        if (_structure.states.value.values.any { it.busy }) {
            emitHint(R.string.hint_structure_running)
            return
        }
        val request = StructureState(key = key, raw = raw, busy = true)
        _structure.put(key, request)
        emitHint(R.string.hint_structure_started)
        scope.launch {
            val r = structureText(raw)
            // 同一条目关闭后可立即重试，旧结果只能写回原请求。
            val cur = request
            if (!_structure.replace(key, request, r.fold(
                onSuccess = { cur.copy(busy = false, done = true, fields = it) },
                onFailure = {
                    cur.copy(busy = false, done = true, error = friendlyMessage(it))
                },
            ))) return@launch
            r.fold(
                onSuccess = { list ->
                    emitHint(
                        if (list.isEmpty()) "拆完了，但没抽出可用的字段"
                        else "拆好了：${list.size} 个字段"
                    )
                },
                onFailure = { emitHint(R.string.hint_structure_failed, friendlyMessage(it)) },
            )
        }
    }

    /**
     * 后台挑刺。
     *
     * [oc] 和 [others] 在这一刻被快照进请求。传引用没意义 —— 调用方手里的
     * List 随时会被 Flow 推新的替换，而这次请求要的是「点下去那一刻的档案」。
     */
    internal fun startLint(
        oc: Oc,
        others: List<Oc>,
        source: EventEdit?,
        mode: String = "moment",
        worlds: List<WorldEntry> = emptyList(),
    ) {
        if (_lint.states.value.values.any { it.busy }) {
            emitHint(R.string.hint_lint_running)
            return
        }
        val key = EditorKey(oc.id, source?.event?.stamp, source?.event?.id)
        val request = LintState(key = key, mode = mode, busy = true)
        _lint.put(key, request)
        emitHint(R.string.hint_lint_started)
        scope.launch {
            val r = lintOc(oc, others, source = source, mode = mode, worlds = worlds)
            // 同一条目关闭后可立即重试，旧结果只能写回原请求。
            val cur = request
            if (!_lint.replace(key, request, r.fold(
                onSuccess = {
                    cur.copy(busy = false, done = true, issues = it.issues, truncated = it.truncated)
                },
                onFailure = {
                    cur.copy(busy = false, done = true, error = friendlyMessage(it))
                },
            ))) return@launch
            r.fold(
                onSuccess = {
                    emitHint(
                        if (it.issues.isEmpty()) "挑完了，没挑出矛盾"
                        else "挑刺完成：${it.issues.size} 条"
                    )
                },
                onFailure = { emitHint(R.string.hint_lint_failed, friendlyMessage(it)) },
            )
        }
    }
}

/**
 * 一条待显示的提示。
 *
 * VM 只负责说「哪条文案、什么参数」；翻译与显示留在 UI —— 那里才有 Context，
 * 也有文风开关（`tr()`）。`raw` 是过渡字段：少数还在 VM 里拼字符串的调用点
 * 先用它，搬完就删。
 */
data class UiHint(
    @StringRes val res: Int = 0,
    val args: List<Any> = emptyList(),
    val raw: String? = null,
)

internal fun quizLabels(actors: List<Pair<String, String>>): Map<String, String> {
    val used = mutableSetOf<String>()
    return actors.associate { (id, name) ->
        val base = name.trim().ifBlank { "未命名" }
        var label = base
        var suffix = 2
        while (!used.add(label)) label = "$base${suffix++}"
        id to label
    }
}
