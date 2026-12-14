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
