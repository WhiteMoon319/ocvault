package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class GroupProgress(
    val room: String, val order: List<String>, val index: Int = 0, val text: String = "",
    val busy: Boolean = true, val failed: Boolean = false, val run: String = newId(), val lineId: String? = null,
)

/** One explicit queue, one fresh request per speaker. Never replay a pending request on restart. */
internal class GroupController(
    private val scope: CoroutineScope,
    private val begin: suspend (GroupThread, String, String?) -> GroupLine?,
    private val finish: suspend (GroupLine, String, TurnState) -> Boolean,
    private val recovery: GroupRecovery? = null,
    private val generate: suspend (AiConfig.State, String?, String, Dialogue, (String) -> Unit) -> TurnState,
) {
    constructor(app: OcApp, scope: CoroutineScope) : this(scope,
        { chat, id, reply -> app.repo.groups.append(chat, GroupAction.Speech, id, reply = reply) },
        app.repo.groups::finish, GroupRecovery.create(app, scope),
        { config, account, id, request, append -> RoleplayClient.send(app, config, account, id, request, append) })

    private val progress = MutableStateFlow<GroupProgress?>(null)
    val active = progress.asStateFlow()
    private var job: Job? = null

    fun stop(expected: GroupProgress) {
        if (active.value?.run == expected.run) job?.cancel()
    }

    fun checkpoint(line: GroupLine) = recovery?.load(line)

    suspend fun resolveInterrupted(line: GroupLine): Boolean {
        if (progress.value?.busy == true) return false
        val local = checkpoint(line)
        if (line.state != TurnState.Pending && local == null) return false
        val ok = finish(local?.pending ?: line, local?.text.orEmpty(), local?.state ?: TurnState.Stopped)
        if (ok) recovery?.clear(line)
        return ok
    }

    fun start(chat: GroupThread, order: List<String>, reply: String?, config: AiConfig.State, account: String?): Boolean {
        if (!chat.ready || order.isEmpty() || order.distinct() != order || !chat.speakers.containsAll(order)) return false
        val previous = progress.value
        val start = GroupProgress(chat.room.id, order.toList())
        if (previous?.busy == true || !progress.compareAndSet(previous, start)) return false
        val task = scope.launch(start = CoroutineStart.LAZY) {
            var current = chat
            var succeeded = false
            try {
                for ((index, id) in start.order.withIndex()) {
                    ensureActive()
                    val step = start.copy(index = index)
                    progress.value = step
                    val ref = reply.takeIf { index == 0 }
                    val request = current.request(id, ref)
                    // Once the pending row exists, cancellation must always attempt to close it.
                    val line = withContext(NonCancellable) { begin(current, id, ref) } ?: break
                    progress.value = step.copy(lineId = line.id)
                    val watcher = if (recovery == null) null else launch {
                        var previous = ""
                        while (isActive) {
                            delay(1500)
                            val text = progress.value?.takeIf { it.lineId == line.id }?.text.orEmpty()
                            if (text != previous) recovery.save(line, text, TurnState.Stopped)
                            previous = text
                        }
                    }
                    var state = TurnState.Failed
                    var saved = false
                    var text = ""
                    try {
                        ensureActive()
                        state = generate(config, account, line.id, request) { part ->
                            progress.update { active ->
                                if (active?.lineId == line.id && active.busy) active.copy(text = active.text + part) else active
                            }
                        }
                        ensureActive()
                    } catch (e: CancellationException) {
                        state = TurnState.Stopped
                        throw e
                    } finally {
                        withContext(NonCancellable) {
                            watcher?.cancelAndJoin()
                            text = progress.getAndUpdate { it?.copy(lineId = null) }?.text.orEmpty()
                                .dropLastWhile { it.isHighSurrogate() }
                            if (state == TurnState.Pending || (state == TurnState.Complete && text.isBlank())) state = TurnState.Failed
                            recovery?.save(line, text, state)
                            saved = finish(line, text, state)
                            if (saved) recovery?.clear(line)
                        }
                    }
                    if (!saved || state != TurnState.Complete) break
                    current = current.copy(lines = current.lines + line.copy(text = text, state = state))
                    succeeded = index == order.lastIndex
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Do not expose provider error bodies or retry a possibly billed call.
            } finally {
                progress.update { it?.copy(busy = false, failed = !succeeded, text = "") }
            }
        }
        job = task
        task.invokeOnCompletion {
            // A stop can arrive before the first coroutine dispatch.
            progress.update { if (it?.run == start.run && it.busy) it.copy(busy = false, failed = true) else it }
        }
        task.start()
        return true
    }
}
