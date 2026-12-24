package com.whitemoon319.ocvault.ui.roleplay

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.data.model.Kind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Main thread only. Unsent text stays out of the archive, exports and both sync transports. */
internal class DialogueDrafts(
    private val scope: CoroutineScope,
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit,
) {
    private val edits = mutableStateMapOf<String, String>()
    private val saves = mutableMapOf<String, Job>()

    operator fun get(id: String) = edits[id] ?: read(id).orEmpty()

    fun edit(id: String, text: String) {
        saves.remove(id)?.cancel()
        edits[id] = text
        if (text.isEmpty()) flush(id)
        else saves[id] = scope.launch {
            delay(300)
            flush(id)
        }
    }

    fun flush(id: String) {
        saves.remove(id)?.cancel()
        val value = edits[id] ?: return
        write(id, value.takeUnless { it.isEmpty() })
        edits.remove(id)
    }

    fun accepted(id: String, sent: String) {
        if (get(id).trim() == sent) edit(id, "")
    }

    companion object {
        fun create(app: OcApp, scope: CoroutineScope, group: Boolean = false): DialogueDrafts {
            val uid = app.repo.uid
            val prefs = app.getSharedPreferences(if (group) "group_drafts_$uid" else "dialogue_drafts_$uid", Context.MODE_PRIVATE)
            val drafts = DialogueDrafts(scope, { prefs.getString(it, null) }) { id, value ->
                prefs.edit().putString(id, value).apply()
            }
            scope.launch {
                app.db.items().deletedIds(uid, if (group) Kind.GroupRoom.wire else Kind.RoleplaySession.wire).distinctUntilChanged().collect { ids ->
                    ids.filter { it in drafts.edits || prefs.contains(it) }.forEach { drafts.edit(it, "") }
                }
            }
            return drafts
        }
    }
}
