package com.whitemoon319.ocvault.ui.roleplay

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

@Serializable
internal data class GroupCheckpoint(val pending: GroupLine, val text: String, val state: TurnState)

/** Local only. Match the full pending record, including its room and frozen audience. */
internal class GroupRecovery(
    private val read: (String) -> String?, private val write: (String, String?) -> Unit,
) {
    private var deleted = emptySet<String>()

    @Synchronized private fun removeDeleted(ids: List<String>) {
        deleted = ids.toSet()
        for (id in ids) if (read(id) != null) write(id, null)
    }

    @Synchronized fun save(line: GroupLine, text: String, state: TurnState) {
        val body = text.dropLastWhile { it.isHighSurrogate() }
        if (line.id in deleted || body.isBlank() || body.length > RoleplayPrompt.MAX_REPLY ||
            line.state != TurnState.Pending || state == TurnState.Pending) return
        write(line.id, Json.encodeToString(GroupCheckpoint(line, body, state)))
    }

    fun load(line: GroupLine): GroupCheckpoint? {
        if (line.complete || line.action != GroupAction.Speech) return null
        val expected = line.copy(state = TurnState.Pending, text = "", favorite = false)
        val raw = read(line.id) ?: return null
        return runCatching { Json.decodeFromString<GroupCheckpoint>(raw) }.getOrNull()?.takeIf {
            it.pending == expected && it.state != TurnState.Pending &&
                (line.state == TurnState.Pending || it.state == TurnState.Complete) && it.text.isNotBlank() && it.text.length <= RoleplayPrompt.MAX_REPLY
        }
    }

    fun clear(line: GroupLine) = write(line.id, null)

    companion object {
        fun create(app: OcApp, scope: CoroutineScope): GroupRecovery {
            val uid = app.repo.uid
            val prefs = app.getSharedPreferences("group_recovery_$uid", 0)
            val recovery = GroupRecovery({ prefs.getString(it, null) }) { id, value ->
                prefs.edit { putString(id, value) }
            }
            scope.launch {
                app.db.items().deletedIds(uid, Kind.GroupLine.wire).distinctUntilChanged().collect(recovery::removeDeleted)
            }
            return recovery
        }
    }
}
