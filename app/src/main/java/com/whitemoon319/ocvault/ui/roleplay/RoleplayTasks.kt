package com.whitemoon319.ocvault.ui.roleplay

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.roleplay.SuggestedNote
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// Owned by the navigation entry. A recreated page observes the same in-flight request.
internal class OpeningTask : ViewModel() {
    val request = OpeningRequest(viewModelScope)
}

internal class OpeningRequest(private val scope: CoroutineScope) {
    data class State(val saving: Boolean = false, val created: String? = null, val failed: Boolean = false)
    private val result = MutableStateFlow(State())
    val state = result.asStateFlow()

    fun submit(id: String, insert: suspend () -> Boolean) {
        if (result.value.saving || result.value.created != null) return
        result.value = State(saving = true)
        scope.launch {
            result.value = try {
                if (insert()) State(created = id) else State(failed = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                State(failed = true)
            }
        }
    }
}

internal class MemoryTask : ViewModel() {
    val request = MemoryRequest(viewModelScope)
}

internal class MemoryRequest(private val scope: CoroutineScope) {
    data class State(
        val fingerprint: String, val running: Boolean = false,
        val notes: List<SuggestedNote>? = null, val error: Int? = null,
    )

    private val result = MutableStateFlow<State?>(null)
    val state = result.asStateFlow()
    private var job: Job? = null

    fun start(fingerprint: String, summarize: suspend () -> List<SuggestedNote>) {
        if (result.value != null) return
        result.value = State(fingerprint, running = true)
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val notes = summarize()
                ensureActive()
                result.value = State(fingerprint, notes = notes)
            } catch (e: CancellationException) {
                result.value = null
                throw e
            } catch (e: Exception) {
                val error = when ((e as? ApiException)?.status) {
                    401, 403 -> R.string.rp_unavailable
                    402, 429 -> R.string.rp_quota
                    409 -> R.string.rp_stale
                    else -> R.string.rp_digest_error
                }
                result.value = State(fingerprint, error = error)
            }
        }
    }

    fun consume(expected: State) {
        if (!expected.running) result.compareAndSet(expected, null)
    }

    fun stop() { job?.cancel() }
}
