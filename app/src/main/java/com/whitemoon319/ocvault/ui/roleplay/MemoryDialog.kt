package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
internal fun MemoryDialog(
    chat: Transcript, locked: Boolean, excerpt: String, close: () -> Unit,
    save: suspend (RoleplaySession, SessionMemory) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val session = chat.session
    val notes = session.memory
    val original = rememberSaveable { Json.encodeToString(notes) }
    val stale = original != Json.encodeToString(notes)
    var recap by rememberSaveable { mutableStateOf(notes.recap) }
    var pinned by rememberSaveable { mutableStateOf(listOf(notes.pinned, excerpt).filter { it.isNotBlank() }.joinToString("\n")) }
    var attitude by rememberSaveable { mutableStateOf(notes.attitude) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val enabled = !locked && !saving && !stale
    val next = SessionMemory(recap, pinned, attitude).normalized()
    val fits = next.fits()
    val user = session.identity.contact?.name ?: tr(R.string.rp_you)
    val character = session.persona.name.ifBlank { tr(R.string.label_untitled) }
    OcDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text(tr(R.string.rp_mem)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Hint(tr(if (chat.archived) R.string.rp_archived else R.string.rp_mem_hint))
                TextField(pinned, { if (it.length <= SessionMemory.MAX_TEXT || it.length < pinned.length) pinned = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_pinned), minLines = 2, enabled = enabled)
                TextField(recap, { if (it.length <= SessionMemory.MAX_TEXT || it.length < recap.length) recap = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_recap), minLines = 2, enabled = enabled)
                if (!chat.archived && recap.isBlank() && chat.turns.any { it.usableBy(session) }) {
                    OcTextButtonEx(tr(R.string.rp_suggest), {
                        recap = session.recapDraft(chat.turns, user, character)
                    }, enabled = enabled)
                    Hint(tr(R.string.rp_draft_hint))
                }
                TextField(attitude, { if (it.length <= SessionMemory.MAX_TEXT) attitude = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_attitude), minLines = 2, enabled = enabled)
                when {
                    stale || failed -> Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
                    locked && !chat.archived -> Hint(tr(R.string.rp_mem_locked))
                    !fits -> Text(tr(R.string.rp_mem_long), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.action_save), {
                saving = true
                scope.launch {
                    failed = !runCatching { save(session, next) }.getOrDefault(false)
                    saving = false
                    if (!failed) close()
                }
            }, enabled = enabled && fits && next != notes)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), close, enabled = !saving) },
    )
}
