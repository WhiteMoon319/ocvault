package com.whitemoon319.ocvault.ui.quiz

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.whitemoon319.ocvault.data.net.QuizQuestion
import kotlinx.coroutines.CancellationException

internal data class AnswerDraftKey(
    val projectId: String,
    val date: String,
    val questionId: String?,
    val generated: QuizQuestion?,
    val ocId: String?,
)

/** Kept alongside AI questions in the ViewModel, never restored without their source. */
internal class AnswerDrafts {
    data class Snapshot(val prompt: String, val who: String, val text: String)
    private val drafts = mutableStateMapOf<AnswerDraftKey, Snapshot>()
    private var picked by mutableStateOf<AnswerDraftKey?>(null)
    var pending by mutableStateOf<AnswerDraftKey?>(null)
        private set
    var failed by mutableStateOf<AnswerDraftKey?>(null)
        private set

    operator fun get(key: AnswerDraftKey) = drafts[key]?.text.orEmpty()
    fun snapshot(key: AnswerDraftKey) = drafts[key]

    fun edit(key: AnswerDraftKey, text: String, prompt: String = key.generated?.text.orEmpty(), who: String = "") {
        if (text.isEmpty()) drafts.remove(key)
        else drafts[key] = drafts[key]?.copy(text = text) ?: Snapshot(prompt, who, text)
        if (failed == key) failed = null
    }

    fun select(key: AnswerDraftKey) { picked = key }

    fun current(project: String, date: String, question: String?): AnswerDraftKey {
        val selected = picked?.takeIf { it.projectId == project && it.date == date }
        val generated = selected?.generated
        return AnswerDraftKey(project, date, if (generated == null) question else null, generated, selected?.ocId)
    }

    fun unfinished(project: String, date: String) = drafts.keys
        .filter { it.projectId == project && it.date == date }

    fun previousDays(project: String, date: String) = drafts.keys
        .filter { it.projectId == project && it.date != date }.sortedByDescending { it.date }

    suspend fun submit(key: AnswerDraftKey, text: String, persist: suspend () -> Boolean) {
        if (pending != null || text.isBlank() || this[key] != text) return
        pending = key
        failed = null
        val selection = picked
        try {
            if (!persist()) {
                failed = key
            } else if (this[key] == text) {
                drafts.remove(key)
                if (picked == selection) picked = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = key
        } finally {
            pending = null
        }
    }
}
