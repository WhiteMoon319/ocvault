package com.whitemoon319.ocvault.ui.roleplay

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.RoleplaySession
import com.whitemoon319.ocvault.data.roleplay.usableBy
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatActions(vm: VaultViewModel, id: String, chat: Transcript?, busy: Boolean) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val you = tr(R.string.rp_you)
    val unnamed = tr(R.string.label_untitled)
    val success = tr(R.string.set_export_ok)
    val failure = tr(R.string.set_export_fail)
    val changed = tr(R.string.rp_export_changed)
    var expanded by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<RoleplaySession?>(null) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var approved by rememberSaveable { mutableStateOf<String?>(null) }
    var stamp by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val digest = approved
        approved = null
        if (uri == null || digest == null) return@rememberLauncherForActivityResult
        writing = true
        scope.launch {
            val status = runCatching {
                withContext(Dispatchers.IO) {
                    val fresh = vm.roleplay.observe(id).first()
                    if (fresh == null || fresh.blocked || fresh.exportDigest(stamp, you, unnamed) != digest)
                        return@withContext changed
                    val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    output.bufferedWriter(Charsets.UTF_8).use { writer ->
                        fresh.writeChatText(stamp, you, unnamed) { writer.write(it); writer.newLine() }
                    }
                    success
                }
            }.getOrDefault(failure)
            writing = false
            Toast.makeText(context, status, Toast.LENGTH_LONG).show()
        }
    }
    if (chat == null) return
    val session = chat.session
    val moment = moment(session)
    val count = remember(chat) { chat.turns.count { it.usableBy(session) } }
    val enabled = !busy && !writing && approved == null && !chat.blocked
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(Icons.Outlined.MoreVert, tr(R.string.proj_more_cd))
        }
        OcDropdownMenu(expanded && enabled, { expanded = false }) {
            if (!chat.archived) OcDropdownMenuItem({ Text(tr(R.string.rp_manage)) },
                { expanded = false; edit = session })
            OcDropdownMenuItem({ Text(tr(R.string.rp_export)) },
                { expanded = false; confirming = true }, enabled = count > 0)
        }
    }
    edit?.let { target ->
        ManageSessionDialog(vm, target, !enabled || chat.archived || target != session) { edit = null }
    }
    if (confirming) OcDialog(
        onDismissRequest = { confirming = false },
        title = { Text(tr(R.string.rp_export)) },
        text = { Text(tr(R.string.rp_export_hint, count, chat.turns.size - count)) },
        confirmButton = {
            OcTextButtonEx(tr(R.string.rp_save_as), {
                confirming = false
                writing = true
                stamp = moment
                scope.launch {
                    approved = withContext(Dispatchers.Default) { chat.exportDigest(moment, you, unnamed) }
                    writing = false
                    runCatching { picker.launch("chat-${session.createdAt}.txt") }.onFailure {
                        approved = null
                        Toast.makeText(context, failure, Toast.LENGTH_LONG).show()
                    }
                }
            }, enabled = enabled && count > 0)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirming = false }) },
    )
}
