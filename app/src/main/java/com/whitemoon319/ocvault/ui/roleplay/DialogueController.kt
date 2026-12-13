package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class Generation(
    val sessionId: String,
    val turnId: String? = null,
    val text: String = "",
    val busy: Boolean = true,
    val error: Int? = null,
)

/** One paid generation at a time. The UI may leave and reattach without sending again. */
internal class DialogueController(
    private val scope: CoroutineScope,
    private val begin: suspend (Transcript, String) -> RoleplayTurn?,
    private val finish: suspend (RoleplaySession, RoleplayTurn, String, TurnState) -> Boolean,
    private val generate: suspend (AiConfig.State, String?, String, Dialogue, (String) -> Unit) -> TurnState,
) {
    constructor(app: OcApp, scope: CoroutineScope, drafts: DialogueDrafts) : this(
        scope, { chat, input ->
            app.repo.roleplay.begin(chat, input)?.also { drafts.accepted(chat.session.id, input) }
        }, app.repo.roleplay::finish,
        { config, account, id, dialogue, append ->
            RoleplayClient.send(app, config, account, id, dialogue, append)
        },
    )
    private val state = MutableStateFlow<Generation?>(null)
    val active = state.asStateFlow()
    private var job: Job? = null

    fun stop(id: String) {
        if (state.value?.sessionId == id) job?.cancel()
    }

    fun send(chat: Transcript, input: String, config: AiConfig.State, account: String?): Boolean {
        if (!scope.isActive || state.value?.busy == true || chat.blocked ||
            input.isBlank() || input.length > RoleplayPrompt.MAX_INPUT)
            return false
        val session = chat.session
        state.value = Generation(session.id)
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var pending: RoleplayTurn? = null
            var end = TurnState.Failed
            var failure: Int? = null
            try {
                val dialogue = withContext(Dispatchers.Default) { RoleplayPrompt.build(session, chat.turns, input) }
                // Don't lose the pending id if Stop is tapped as the transaction commits.
                withContext(NonCancellable) { pending = begin(chat, input) }
                val turn = pending ?: throw ApiException(409, "stale", "")
                state.value = Generation(session.id, turn.id)
                ensureActive()
                end = generate(config, account, turn.id, dialogue) { part ->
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
                    val last = state.value
                    pending?.let { turn ->
                        val saved = runCatching { finish(session, turn, last?.text.orEmpty(), end) }
                        if (saved.getOrNull() != true) failure = 409
                    }
                    state.value = last?.copy(busy = false, error = failure)
                }
            }
        }
        return true
    }
}
