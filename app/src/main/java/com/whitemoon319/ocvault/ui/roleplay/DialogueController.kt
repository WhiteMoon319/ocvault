package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal data class Generation(
    val sessionId: String,
    val turnId: String? = null,
    val text: String = "",
    val busy: Boolean = true,
    val error: Int? = null,
    val matches: Int? = null,
    val lookups: Map<SliceTool, Int> = emptyMap(),
    val summarizing: Boolean = false,
    val requestId: String = newId(),
)

/** One paid generation at a time. The UI may leave and reattach without sending again. */
internal class DialogueController(
    private val scope: CoroutineScope,
    private val begin: suspend (Transcript, String) -> RoleplayTurn?,
    private val finish: suspend (RoleplaySession, RoleplayTurn, String, TurnState) -> Boolean,
    private val recovery: ReplyRecovery? = null,
    private val current: suspend (Transcript) -> Boolean = { true },
    private val generate: suspend (AiConfig.State, String?, String, Dialogue, (String) -> Unit) -> TurnState,
) {
    constructor(app: OcApp, scope: CoroutineScope, drafts: DialogueDrafts) : this(
        scope, { chat, input ->
            app.repo.roleplay.begin(chat, input)?.also { drafts.accepted(chat.session.id, input) }
        }, app.repo.roleplay::finish, ReplyRecovery.create(app, scope),
        { expected -> app.repo.roleplay.observe(expected.session.id).first() == expected },
        { config, account, id, dialogue, append ->
            RoleplayClient.send(app, config, account, id, dialogue, append)
        },
    )
    private val state = MutableStateFlow<Generation?>(null)
    val active = state.asStateFlow()
    private var job: Job? = null

    fun stop(expected: Generation) {
        val current = state.value ?: return
        if (current.busy && current.requestId == expected.requestId && current.sessionId == expected.sessionId) {
            job?.cancel()
        }
    }

    fun checkpoint(turn: RoleplayTurn): SavedReply? = recovery?.load(turn)
    fun suggestion(turn: RoleplayTurn) = recovery?.suggestion(turn)
    fun dismiss(turn: RoleplayTurn) { recovery?.dismiss(turn) }

    /** Shares the paid request slot with dialogue but never creates a turn or writes memory. */
    suspend fun summarize(
        chat: Transcript, page: MemoryPage, config: AiConfig.State, account: String?,
    ): List<SuggestedNote> = coroutineScope {
        require(!chat.readOnly && scope.isActive)
        val previous = state.value
        check(previous?.busy != true)
        val running = Generation(chat.session.id, summarizing = true)
        check(state.compareAndSet(previous, running))
        job = coroutineContext.job
        try {
            val request = withContext(Dispatchers.Default) {
                require(chat.session.memoryPage(chat.turns, page.total - page.end) == page)
                page.request()
            }
            if (!current(chat)) throw ApiException(409, "stale", "")
            ensureActive()
            val output = StringBuilder()
            val end = generate(config, account, newId(), request) { output.append(it) }
            ensureActive()
            check(end == TurnState.Complete)
            if (!current(chat)) throw ApiException(409, "stale", "")
            page.suggestions(output.toString())
        } finally {
            job = null
            state.compareAndSet(running, previous)
        }
    }

    suspend fun restoreReply(chat: Transcript, turn: RoleplayTurn): Boolean {
        if (chat.readOnly || turn !in chat.turns || state.value?.busy == true ||
            chat.session.id != turn.sessionId || chat.session.projectId != turn.projectId) return false
        val saved = recovery?.load(turn) ?: return false
        if (!saved.matches(chat.session)) return false
        if (!finish(chat.session, turn, saved.text, saved.state)) return false
        recovery.clear(turn)
        state.update { if (it?.turnId == turn.id && !it.busy) null else it }
        return true
    }

    fun send(
        chat: Transcript, input: String, config: AiConfig.State, account: String?, allowTools: Boolean = false,
        allowLookup: Boolean = false,
    ): Boolean {
        if (!scope.isActive || state.value?.busy == true || chat.readOnly ||
            input.isBlank() || input.length > RoleplayPrompt.MAX_INPUT)
            return false
        val session = chat.session
        val running = Generation(session.id)
        state.value = running
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val casting by lazy { session.castingFingerprint() }
            var pending: RoleplayTurn? = null
            var end = TurnState.Failed
            var failure: Int? = null
            var checkpoint: Job? = null
            var suggestion: MemoryProposal? = null
            try {
                val dialogue = withContext(Dispatchers.Default) { RoleplayPrompt.build(session, chat.turns, input) }
                // Don't lose the pending id if Stop is tapped as the transaction commits.
                withContext(NonCancellable) { pending = begin(chat, input) }
                val turn = pending ?: throw ApiException(409, "stale", "")
                state.value = running.copy(turnId = turn.id)
                ensureActive()
                fun watchReply() = if (recovery == null) null else launch {
                    var previous = ""
                    while (isActive) {
                        val text = active.first { it?.text != null && it.text != previous }!!.text
                        recovery.save(turn, text, casting)
                        previous = text
                        delay(2000)
                    }
                }
                checkpoint = watchReply()
                val memory = allowTools && session.memoryTools
                val lookup = allowLookup && session.lookup.isNotEmpty()
                val tools = if (!memory && !lookup) null else DialogueTools(session, chat.turns, memory, lookup) { result ->
                    // A tool preamble is not the reply. Discard it before the second stream.
                    suggestion = result.proposal
                    checkpoint?.cancel()
                    state.update { it?.copy(text = "", matches = result.hits?.size,
                        lookups = result.excerpts.mapValues { entry -> entry.value.size }) }
                    recovery?.clear(turn)
                    checkpoint = watchReply()
                }
                end = generate(config, account, turn.id, dialogue.copy(tools = tools)) { part ->
                    state.update { current ->
                        if (current?.turnId == turn.id && current.busy) current.copy(text = current.text + part)
                        else current
                    }
                }
            } catch (e: CancellationException) {
                end = TurnState.Stopped
                throw e
            } catch (e: Exception) {
                failure = (e as? ApiException)?.status ?: 0
            } finally {
                withContext(NonCancellable) {
                    checkpoint?.cancelAndJoin()
                    val last = state.value
                    pending?.let { turn ->
                        val text = last?.text.orEmpty()
                        val saved = runCatching { finish(session, turn, text, end) }
                        if (saved.getOrNull() == true) {
                            recovery?.clear(turn)
                            if (end == TurnState.Complete) suggestion?.let {
                                recovery?.suggest(turn.copy(reply = text, state = end), it)
                            }
                        }
                        else {
                            failure = 409
                            recovery?.save(turn, text, casting, end)
                        }
                    }
                    state.value = last?.copy(busy = false, error = failure)
                }
            }
        }
        return true
    }
}
