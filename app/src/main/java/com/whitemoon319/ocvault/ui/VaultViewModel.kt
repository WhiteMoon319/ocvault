package com.whitemoon319.ocvault.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.QuizBank
import com.whitemoon319.ocvault.data.db.ConflictEntity
import com.whitemoon319.ocvault.data.model.AnswerLog
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Question
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.Settings
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.model.nowMs
import com.whitemoon319.ocvault.data.model.todayKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 一个 Activity 级 ViewModel，五个 Tab 共用。
 *
 * 不按屏幕拆 ViewModel 的理由：所有屏幕读的是同一份 Room 数据，
 * 拆开之后每个 VM 各持有一次 Flow、各自 stateIn，同一个 OC 改完
 * 要等五条链路依次刷新。共用一个，改完所有页面同时变。
 */
class VaultViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as OcApp).repo
    private val scope = viewModelScope

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val ocs: StateFlow<List<Oc>> = repo.observeOcs()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val worlds: StateFlow<List<WorldEntry>> = repo.observeWorlds()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val relations: StateFlow<List<Relation>> = repo.observeRelations()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
     * 依赖 answer 列表：答完一题立刻换成下一题，不用手动刷新。
     * 同一天内答案集合不变时会稳定返回同一道 —— 这是今天的舒适感，
     * 不该因为退出再进来就换一道。
     */
    val todayQuestion: StateFlow<Question?> =
        combine(customQuestions, answers) { customs, logs ->
            val today = todayKey()
            val answered = logs.filter { it.date == today }.map { it.questionText }.toSet()
            QuizBank.pickForToday(customs, answered, today)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** 今日已答 */
    val todayAnswers: StateFlow<List<AnswerLog>> = answers
        .let { flow ->
            combine(flow, MutableStateFlow(todayKey())) { logs, today ->
                logs.filter { it.date == today }
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        scope.launch { _settings.value = repo.touchActiveDay() }
    }

    /* --------------------------- OC --------------------------- */

    fun saveOc(oc: Oc) = scope.launch { repo.saveOc(oc) }

    fun createOc(onCreated: (String) -> Unit) {
        val blank = Oc.blank().copy(name = "")
        scope.launch {
            repo.saveOc(blank)
            onCreated(blank.id)
        }
    }

    suspend fun loadOc(id: String): Oc? = repo.getOc(id)

    fun deleteOc(id: String) = scope.launch { repo.delete(id) }

    /* -------------------------- 世界 -------------------------- */

    fun saveWorld(entry: WorldEntry) = scope.launch { repo.saveWorld(entry) }

    fun createWorld(category: String, onCreated: (String) -> Unit) {
        val blank = WorldEntry(category = category, title = "", content = "")
        scope.launch {
            repo.saveWorld(blank)
            onCreated(blank.id)
        }
    }

    suspend fun loadWorld(id: String): WorldEntry? = repo.getWorld(id)

    fun deleteWorld(id: String) = scope.launch { repo.delete(id) }

    /* -------------------------- 关系 -------------------------- */

    fun saveRelation(r: Relation) = scope.launch { repo.saveRelation(r) }

    suspend fun loadRelation(id: String): Relation? = repo.getRelation(id)

    fun deleteRelation(id: String) = scope.launch { repo.delete(id) }

    fun createRelation(fromId: String, toId: String, onCreated: (String) -> Unit) {
        val blank = Relation(id = newId(), fromId = fromId, toId = toId)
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

    fun deleteQuestion(id: String) = scope.launch { repo.deleteQuestion(id) }

    /* -------------------------- 设置 -------------------------- */

    fun setAiEnabled(enabled: Boolean) = scope.launch {
        val next = _settings.value.copy(aiEnabled = enabled)
        repo.saveSettings(next)
        _settings.value = next
    }

    fun setDailyReminder(enabled: Boolean) = scope.launch {
        val next = _settings.value.copy(dailyReminder = enabled)
        repo.saveSettings(next)
        _settings.value = next
    }

    /* -------------------------- 冲突 -------------------------- */

    fun resolveConflict(conflict: ConflictEntity, keepLocal: Boolean) = scope.launch {
        repo.resolveConflict(conflict, keepLocal)
    }
}