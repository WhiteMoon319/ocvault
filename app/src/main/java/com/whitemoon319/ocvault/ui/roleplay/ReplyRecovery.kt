package com.whitemoon319.ocvault.ui.roleplay

import android.content.Context
import androidx.core.content.edit
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable
private data class PendingMemory(val fingerprint: String, val proposal: MemoryProposal)

internal fun RoleplayTurn.fingerprint() =
    MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(this).toByteArray()).joinToString(",")

@Serializable
internal data class SavedReply(
    val pending: RoleplayTurn, val text: String, val state: TurnState, val casting: String? = null,
) {
    fun matches(session: RoleplaySession) = casting != null && casting == session.castingFingerprint()
}

// Match the same immutable fields as sameCastingAs(), without copying persona data into preferences.
internal fun RoleplaySession.castingFingerprint(): String = MessageDigest.getInstance("SHA-256")
    .digest(Json.encodeToString(copy(memory = SessionMemory(), title = "", pinned = false)).toByteArray())
    .contentToString()

/** A local checkpoint never changes the authoritative turn until the author restores it. */
internal class ReplyRecovery(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit,
) {
    fun save(turn: RoleplayTurn, text: String, casting: String, state: TurnState = TurnState.Stopped) {
        if (text.isBlank() || turn.state != TurnState.Pending || state == TurnState.Pending) return
        val safe = text.dropLastWhile { it.isHighSurrogate() }
        write(turn.id, Json.encodeToString(SavedReply(turn, safe, state, casting)))
    }

    fun load(turn: RoleplayTurn): SavedReply? {
        if (turn.state != TurnState.Pending) return null
        val raw = read(turn.id) ?: return null
        return runCatching { Json.decodeFromString<SavedReply>(raw) }.getOrNull()?.takeIf {
            it.pending == turn && it.state != TurnState.Pending && it.text.isNotBlank() &&
                it.text.length <= RoleplayPrompt.MAX_REPLY
        }
    }

    fun clear(turn: RoleplayTurn) = write(turn.id, null)

    fun suggest(turn: RoleplayTurn, proposal: MemoryProposal) {
        if (turn.state != TurnState.Complete || turn.reply.isBlank()) return
        write("proposal/${turn.id}", Json.encodeToString(PendingMemory(turn.fingerprint(), proposal)))
    }

    fun suggestion(turn: RoleplayTurn): MemoryProposal? {
        if (turn.state != TurnState.Complete) return null
        val raw = read("proposal/${turn.id}") ?: return null
        val draft = runCatching { Json.decodeFromString<PendingMemory>(raw) }.getOrNull() ?: return null
        return draft.proposal.takeIf { draft.fingerprint == turn.fingerprint() }
    }

    fun dismiss(turn: RoleplayTurn) = write("proposal/${turn.id}", null)

    companion object {
        fun create(app: OcApp, scope: CoroutineScope): ReplyRecovery {
            val uid = app.repo.uid
            val prefs = app.getSharedPreferences("dialogue_recovery_$uid", Context.MODE_PRIVATE)
            scope.launch {
                app.db.items().deletedIds(uid, Kind.RoleplayTurn.wire).distinctUntilChanged().collect { ids ->
                    val obsolete = ids.flatMap { listOf(it, "proposal/$it") }.filter { prefs.contains(it) }
                    if (obsolete.isNotEmpty()) prefs.edit { obsolete.forEach { remove(it) } }
                }
            }
            return ReplyRecovery({ prefs.getString(it, null) }) { id, data ->
                prefs.edit { putString(id, data) }
            }
        }
    }
}
