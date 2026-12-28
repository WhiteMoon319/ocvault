package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.AiGateway
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.LintIssue
import com.whitemoon319.ocvault.data.roleplay.ArchiveLintPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class Review(
    val projectId: String,
    val ocId: String,
    val total: Int,
    val done: Int = 0,
    val stopped: Boolean = false,
    val stopping: Boolean = false,
    val incomplete: Boolean = false,
    val error: String? = null,
    val errorCode: String? = null,
    val issues: List<Pair<Int, LintIssue>> = emptyList(),
) {
    val busy get() = !stopped && error == null && done < total
}

/** Explicit user action only. Do not retry paid requests or switch providers during a review. */
internal class ArchiveLintController(private val app: OcApp, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<Review?>(null)
    val review = state.asStateFlow()

    fun stop() {
        state.value = state.value?.copy(stopping = true)
    }

    fun clear() { if (state.value?.busy != true) state.value = null }

    fun start(projectId: String, ocId: String, plan: ArchiveLintPlan, config: AiConfig.State, account: String?) {
        if (state.value?.busy == true) return
        var current = Review(projectId, ocId, plan.requests.size, incomplete = plan.incomplete)
        state.value = current
        scope.launch {
            for (request in plan.requests) {
                if (state.value !== current) return@launch
                val session = app.auth.current()
                val next = try {
                    if ((!config.useOwnKey && (session == null || session.userId != account)) ||
                        (config.useOwnKey && !config.hasApiKey)) {
                        throw ApiException(401, "provider_changed", "")
                    }
                    check(app.repo.reviewCurrent(projectId, ocId, plan))
                    val result = AiGateway.lint(app, session?.token, request, config)
                    check(app.repo.reviewCurrent(projectId, ocId, plan))
                    current.copy(done = current.done + 1, incomplete = current.incomplete || result.truncated,
                        issues = (current.issues + result.issues.map { current.done + 1 to it }).distinctBy { it.second })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure = e as? ApiException
                    current.copy(incomplete = true, error = failure?.message.orEmpty(), errorCode = failure?.code)
                }
                // The current request was already submitted. Keep its results and skip subsequent pages.
                if (state.value?.stopping == true) {
                    state.value = next.copy(stopped = true, incomplete = true)
                    break
                }
                if (state.value !== current) return@launch
                state.value = next
                current = next
                if (!next.busy) break
            }
        }
    }
}
