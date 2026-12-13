package com.whitemoon319.ocvault.ui.roleplay

import android.content.Context
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class SavedReply(val pending: RoleplayTurn, val text: String, val state: TurnState)

/** A local checkpoint never changes the authoritative turn until the author restores it. */
internal class ReplyRecovery(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit,
) {
    fun save(turn: RoleplayTurn, text: String, state: TurnState = TurnState.Stopped) {
        if (text.isBlank() || turn.state != TurnState.Pending || state == TurnState.Pending) return
        val safe = text.dropLastWhile { it.isHighSurrogate() }
        write(turn.id, Json.encodeToString(SavedReply(turn, safe, state)))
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

    companion object {
        fun create(app: OcApp, scope: CoroutineScope): ReplyRecovery {
            val uid = app.repo.uid
            val prefs = app.getSharedPreferences("dialogue_recovery_$uid", Context.MODE_PRIVATE)
            scope.launch {
                app.db.items().deletedIds(uid, Kind.RoleplayTurn.wire).distinctUntilChanged().collect { ids ->
                    val obsolete = ids.filter { prefs.contains(it) }
                    if (obsolete.isNotEmpty()) prefs.edit().also { edit -> obsolete.forEach { edit.remove(it) } }.apply()
                }
            }
            return ReplyRecovery({ prefs.getString(it, null) }) { id, data ->
                prefs.edit().putString(id, data).apply()
            }
        }
    }
}
