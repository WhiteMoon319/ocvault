package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
internal fun MemoryAssistant(
    vm: VaultViewModel, chat: Transcript, config: AiConfig.State, account: String?, busy: Boolean, close: () -> Unit,
) {
    val expected = remember { chat }
    val session = expected.session
    val scope = rememberCoroutineScope()
    val provider = dialogueProvider(config, account)
    var visits by rememberSaveable { mutableStateOf(listOf(0)) }
    val skip = visits.last()
    val page = remember(skip) { session.memoryPage(expected.turns, skip) }
    // Restoring a review after rotation must never remap its citations to different exchanges.
    val fingerprint = remember(page) {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Json.encodeToString(session).toByteArray())
        digest.update(Json.encodeToString(page?.turns).toByteArray())
        digest.digest("${page?.start}/${page?.total}".toByteArray()).toList().toString()
    }
    var reviewed by rememberSaveable { mutableStateOf<String?>(null) }
    var raw by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var saving by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf<Job?>(null) }
    var failure by remember { mutableStateOf<Int?>(null) }
    val stale = expected != chat || chat.readOnly || page == null || (reviewed != null && reviewed != fingerprint)
    val notes = remember(raw) { raw?.let { Json.decodeFromString<List<SuggestedNote>>(it) } }
    val next = notes?.filterIndexed { index, _ -> index in selected }
        ?.fold(session.memory) { memory, note -> memory.appendNote(note) } ?: session.memory
    val enabled = !stale && !busy && !saving && running == null
    val scroll = key(skip, notes != null) { rememberScrollState() }
    fun dismiss() {
        if (saving) return
        running?.cancel()
        close()
    }
    OcDialog(
        onDismissRequest = { dismiss() },
        title = { Text(tr(R.string.rp_digest)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (stale) {
                    Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
                    return@Column
                }
                SectionTitle(tr(R.string.rp_digest_range, page.start, page.end, page.total))
                if (page.shortened) Hint(tr(R.string.rp_digest_clip))
                if (notes == null) {
                    if (page.start > 1 || visits.size > 1) Actions {
                        OcTextButtonEx(tr(R.string.rp_digest_older), {
                            visits = visits + (skip + page.turns.size)
                            failure = null
                        }, enabled = enabled && page.start > 1)
                        OcTextButtonEx(tr(R.string.rp_digest_newer), {
                            visits = visits.dropLast(1)
                            failure = null
                        }, enabled = enabled && visits.size > 1)
                    }
                    when {
                        running != null -> Hint(tr(R.string.rp_digest_busy))
                        busy -> Hint(tr(R.string.rp_mem_locked))
                        provider == null -> Hint(tr(R.string.rp_unavailable))
                        else -> Hint(tr(R.string.rp_digest_notice, provider))
                    }
                    SourceText(page, session)
                } else {
                    if (notes.isEmpty()) Hint(tr(R.string.rp_digest_empty))
                    else Hint(tr(R.string.rp_digest_review))
                    notes.forEachIndexed { i, note ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val label = tr(when (note.field) {
                            MemoryField.recap -> R.string.rp_recap
                            MemoryField.pinned -> R.string.rp_pinned
                            MemoryField.attitude -> R.string.rp_attitude
                        })
                        ToolChoice(label, i in selected, enabled) { add ->
                            selected = if (add) selected + i else selected - i
                        }
                        TextField(note.text, { text ->
                            if (text.length <= 400) raw = Json.encodeToString(notes.mapIndexed { j, old ->
                                if (i == j) old.copy(text = text) else old
                            })
                        }, Modifier.fillMaxWidth(), label = label, minLines = 2, enabled = enabled)
                        SourceText(page, session, note.sources)
                    }
                    if (notes.isNotEmpty()) {
                        val length = next.recap.length + next.pinned.length + next.attitude.length
                        SectionTitle(tr(R.string.rp_digest_result, length, SessionMemory.MAX_TEXT))
                        if (!next.fits()) Text(tr(R.string.rp_mem_long), color = MaterialTheme.colorScheme.error)
                        if (next.recap.isNotEmpty()) Text(tr(R.string.rp_recap) + " · " + next.recap)
                        if (next.pinned.isNotEmpty()) Text(tr(R.string.rp_pinned) + " · " + next.pinned)
                        if (next.attitude.isNotEmpty()) Text(tr(R.string.rp_attitude) + " · " + next.attitude)
                    }
                    OcTextButtonEx(tr(R.string.rp_digest_reset), {
                        raw = null
                        reviewed = null
                        selected = emptyList()
                        failure = null
                    }, enabled = enabled)
                }
                failure?.let { Text(tr(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            when {
                running != null -> OcTextButtonEx(tr(R.string.rp_stop), { running?.cancel() })
                stale -> Unit
                notes == null -> OcTextButtonEx(tr(R.string.rp_digest_run), {
                    failure = null
                    running = scope.launch {
                        try {
                            val result = vm.dialogue.summarize(expected, page, config, account)
                            ensureActive()
                            reviewed = fingerprint
                            raw = Json.encodeToString(result)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure = when ((e as? ApiException)?.status) {
                                401, 403 -> R.string.rp_unavailable
                                402, 429 -> R.string.rp_quota
                                409 -> R.string.rp_stale
                                else -> R.string.rp_digest_error
                            }
                        } finally {
                            running = null
                        }
                    }
                }, enabled = enabled && provider != null)
                else -> OcTextButtonEx(tr(R.string.rp_digest_append), {
                    saving = true
                    scope.launch {
                        val ok = runCatching { vm.roleplay.updateMemory(session, next, expected.turns) }.getOrDefault(false)
                        saving = false
                        if (ok) close() else failure = R.string.rp_stale
                    }
                }, enabled = enabled && next.fits() && next != session.memory &&
                    selected.all { notes[it].text.isNotBlank() })
            }
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { dismiss() }, enabled = !saving) },
    )
}

@Composable
private fun SourceText(page: MemoryPage, session: RoleplaySession, sources: List<Int>? = null) {
    var expanded by remember(page) { mutableStateOf(false) }
    val label = when {
        expanded -> tr(R.string.rp_digest_fold)
        sources == null -> tr(R.string.rp_digest_preview)
        else -> tr(R.string.rp_digest_sources, sources.joinToString(", "))
    }
    OcTextButtonEx(label, { expanded = !expanded })
    if (!expanded) return
    val user = session.identity.contact?.name ?: tr(R.string.rp_you)
    val character = session.persona.name.ifBlank { tr(R.string.label_untitled) }
    for (n in sources ?: (page.start..page.end).toList()) {
        val turn = page.turns[n - page.start]
        Hint(tr(R.string.rp_digest_quote, n, user))
        Text(turn.input)
        Hint(tr(R.string.rp_digest_quote, n, character))
        Text(turn.reply)
    }
}
