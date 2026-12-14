package com.whitemoon319.ocvault.ui.roleplay

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.repo.RoleplayStore
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.launch

internal fun quoteReply(name: String, reply: String): String {
    val quote = reply.trim().replace(Regex("\\s+"), " ")
    val end = quote.take(500).dropLastWhile { it.isHighSurrogate() }
    val speaker = name.take(80).dropLastWhile { it.isHighSurrogate() }
    return "> $speaker · $end" + (if (quote.length > end.length) "…" else "") + "\n"
}

@Composable
internal fun TurnActions(
    chat: Transcript, turn: RoleplayTurn, name: String, user: String, store: RoleplayStore,
    busy: Boolean, canReuse: Boolean, reuse: (String) -> Unit, onPin: (String) -> Unit,
) {
    val context = LocalContext.current
    val copyFailed = tr(R.string.rp_copy_failed)
    val copied = tr(R.string.rp_copied)
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Transcript?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val editable = !chat.readOnly && !busy && !saving
    val reusable = editable && canReuse
    fun copy(text: String) {
        expanded = false
        val ok = runCatching {
            val clipboard = requireNotNull(context.getSystemService(ClipboardManager::class.java))
            clipboard.setPrimaryClip(ClipData.newPlainText("OC Vault", text))
        }.isSuccess
        if (!ok || android.os.Build.VERSION.SDK_INT < 33)
            Toast.makeText(context, if (ok) copied else copyFailed, Toast.LENGTH_SHORT).show()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!chat.archived && turn.usableBy(chat.session)) {
            OcTextButtonEx(tr(R.string.rp_pin), { onPin(turn.excerpt(user, name, limit = 300)) }, enabled = editable)
        }
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Outlined.MoreVert, tr(R.string.rp_turn_actions))
            }
            OcDropdownMenu(expanded, { expanded = false }) {
                OcDropdownMenuItem({ Text(tr(R.string.rp_copy_input)) }, { copy(turn.input) })
                if (turn.reply.isNotBlank())
                    OcDropdownMenuItem({ Text(tr(R.string.rp_copy_reply)) }, { copy(turn.reply) })
                if (!chat.archived) {
                    OcDropdownMenuItem({ Text(tr(R.string.rp_reuse)) },
                        { expanded = false; reuse(turn.input) },
                        enabled = reusable && turn.input.length <= RoleplayPrompt.MAX_INPUT)
                    if (turn.reply.isNotBlank()) OcDropdownMenuItem({ Text(tr(R.string.rp_quote)) },
                        { expanded = false; reuse(quoteReply(name, turn.reply)) }, enabled = reusable)
                    OcDropdownMenuItem({ Text(tr(R.string.rp_delete_turn), color = MaterialTheme.colorScheme.error) },
                        { expanded = false; failed = false; deleting = chat }, enabled = editable)
                }
            }
        }
    }
    deleting?.let { expected ->
        val stale = expected != chat || failed
        OcDialog(
            onDismissRequest = { if (!saving) deleting = null },
            title = { Text(tr(R.string.rp_delete_turn)) },
            text = { Text(tr(if (stale) R.string.rp_stale else R.string.rp_delete_turn_hint)) },
            confirmButton = {
                OcTextButtonEx(tr(R.string.label_delete), {
                    saving = true
                    scope.launch {
                        failed = !runCatching { store.removeTurn(expected, turn) }.getOrDefault(false)
                        saving = false
                        if (!failed) deleting = null
                    }
                }, enabled = editable && !stale, contentColor = MaterialTheme.colorScheme.error)
            },
            dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { deleting = null }, enabled = !saving) },
        )
    }
}
