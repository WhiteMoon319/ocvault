package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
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
internal fun MemoryToolChoice(checked: Boolean, enabled: Boolean, temporary: Boolean, change: (Boolean) -> Unit) {
    ToolChoice(tr(R.string.rp_tools), checked, enabled, change)
    if (checked) Hint(tr(R.string.rp_tools_hint))
    if (temporary) Hint(tr(R.string.rp_tools_temp))
}

@Composable
internal fun sliceToolName(tool: SliceTool) = tr(when (tool) {
    SliceTool.Knowledge -> R.string.slice_knowledge
    SliceTool.Relations -> R.string.slice_relations
    SliceTool.World -> R.string.slice_world
})

@Composable
internal fun LookupSummary(session: RoleplaySession) {
    val counts = remember(session.lookup) { session.lookup.groupingBy { it.sliceTool }.eachCount() }
    counts.forEach { (tool, count) ->
        if (tool != null) Hint(tr(R.string.rp_lookup_total, sliceToolName(tool), count))
    }
}

@Composable
internal fun LookupChoice(session: RoleplaySession, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    ToolChoice(tr(R.string.rp_lookup), checked, enabled, change)
    if (checked) LookupSummary(session)
    Hint(tr(R.string.rp_lookup_hint))
    if (!session.memoryTools) Hint(tr(R.string.rp_tools_temp))
}

@Composable
internal fun ToolChoice(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null, enabled = enabled)
        Text(label, Modifier.weight(1f))
    }
}

@Composable
internal fun ProposalReview(
    chat: Transcript, turn: RoleplayTurn, controller: DialogueController, busy: Boolean,
    reviewing: String?, onReview: (String) -> Unit,
) {
    var dismissed by remember(turn) { mutableStateOf(false) }
    val proposal = remember(turn, reviewing, busy) { controller.suggestion(turn) }
    if (proposal == null || dismissed) return
    val locked = busy || chat.readOnly
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OcTextButtonEx(tr(R.string.rp_tools_review), { onReview(turn.id) }, enabled = !locked)
        OcTextButtonEx(tr(R.string.rp_tools_discard), {
            controller.dismiss(turn)
            dismissed = true
        }, enabled = !locked)
    }
}

@Composable
internal fun ProposalEditor(
    chat: Transcript, id: String, controller: DialogueController, busy: Boolean,
    store: com.whitemoon319.ocvault.data.repo.RoleplayStore, close: () -> Unit,
) {
    val turn = remember(chat, id) { chat.turns.firstOrNull { it.id == id } }
    val current = remember(turn) { turn?.let(controller::suggestion) }
    val raw = rememberSaveable(id) { current?.let { Json.encodeToString(it) }.orEmpty() }
    val proposal = remember(raw) { raw.takeIf { it.isNotEmpty() }?.let { Json.decodeFromString<MemoryProposal>(it) } }
    val original = rememberSaveable(id) { turn?.fingerprint().orEmpty() }
    val changed = remember(turn, current, proposal) {
        turn == null || original != turn.fingerprint() || current == null || current != proposal
    }
    MemoryDialog(chat, busy || chat.readOnly, "", close, { expected, next ->
        !changed && turn != null && store.updateMemory(expected, next, chat.turns).also {
            if (it) controller.dismiss(turn)
        }
    }, proposal, sourceChanged = changed)
}

@Composable
internal fun MemoryDialog(
    chat: Transcript, locked: Boolean, excerpt: String, close: () -> Unit,
    save: suspend (RoleplaySession, SessionMemory) -> Boolean,
    proposal: MemoryProposal? = null,
    organize: (() -> Unit)? = null,
    sourceChanged: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val session = chat.session
    val notes = session.memory
    val original = rememberSaveable { Json.encodeToString(notes) }
    val casting = remember(session) { session.castingFingerprint() }
    val initialCasting = rememberSaveable { casting }
    val stale = sourceChanged || initialCasting != casting || original != Json.encodeToString(notes)
    val preview = proposal?.preview(notes) ?: notes
    var recap by rememberSaveable { mutableStateOf(preview.recap) }
    var pinned by rememberSaveable { mutableStateOf(listOf(preview.pinned, excerpt).filter { it.isNotBlank() }.joinToString("\n")) }
    var attitude by rememberSaveable { mutableStateOf(preview.attitude) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val enabled = !locked && !saving && !stale
    val next = SessionMemory(recap, pinned, attitude).normalized()
    val fits = next.fits()
    val user = session.identity.contact?.name ?: tr(R.string.rp_you)
    val character = session.persona.name.ifBlank { tr(R.string.label_untitled) }
    val dismiss = guardedExit(next != notes, saving, close = close)
    OcDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(R.string.rp_mem)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (stale) {
                    Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
                    for ((label, text) in listOf(R.string.rp_pinned to pinned, R.string.rp_recap to recap,
                        R.string.rp_attitude to attitude)) {
                        if (text.isNotBlank()) {
                            Text(tr(label))
                            androidx.compose.foundation.text.selection.SelectionContainer { Text(text) }
                        }
                    }
                    return@Column
                }
                if (proposal == null) Hint(tr(if (chat.archived) R.string.rp_archived else R.string.rp_mem_hint))
                else {
                    val label = tr(when (proposal.field) {
                        MemoryField.pinned -> R.string.rp_pinned
                        MemoryField.recap -> R.string.rp_recap
                        MemoryField.attitude -> R.string.rp_attitude
                    })
                    Hint(tr(R.string.rp_tools_pending, label))
                    Text(proposal.text)
                }
                if (organize != null && !chat.readOnly && excerpt.isEmpty() &&
                    chat.turns.any { it.usableBy(session) }) {
                    OcTextButtonEx(tr(R.string.rp_digest), organize, enabled = enabled && next == notes)
                    if (next != notes) Hint(tr(R.string.rp_digest_save_first))
                }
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
                TextField(attitude, { if (it.length <= SessionMemory.MAX_TEXT || it.length < attitude.length) attitude = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_attitude), minLines = 2, enabled = enabled)
                when {
                    failed -> Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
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
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), dismiss, enabled = !saving) },
    )
}
