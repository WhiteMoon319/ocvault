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
import com.whitemoon319.ocvault.data.roleplay.usableBy
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatActions(vm: VaultViewModel, id: String, chat: Transcript?, busy: Boolean) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val you = tr(R.string.rp_you)
    val unnamed = tr(R.string.label_untitled)
    val failure = tr(R.string.set_export_fail)
    val messages = ChatExports.Messages(tr(R.string.rp_export_changed), tr(R.string.set_export_ok), failure)
    val exporting by vm.chatExports.active.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var edit by rememberSaveable(id) { mutableStateOf<SessionEdit?>(null) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    val writing = preparing || id in exporting
    var approved by rememberSaveable { mutableStateOf<String?>(null) }
    var stamp by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val digest = approved
        approved = null
        if (uri == null || digest == null) return@rememberLauncherForActivityResult
        vm.chatExports.write(id, uri, digest, stamp, you, unnamed, messages)
    }
    edit?.let { draft ->
        ManageSessionDialog(vm, draft, chat?.session, busy || writing || approved != null || chat?.readOnly != false) {
            edit = null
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
                { expanded = false; edit = SessionEdit(session) })
            OcDropdownMenuItem({ Text(tr(R.string.rp_export)) },
                { expanded = false; confirming = true }, enabled = count > 0)
        }
    }
    if (confirming) OcDialog(
        onDismissRequest = { confirming = false },
        title = { Text(tr(R.string.rp_export)) },
        text = { Text(tr(R.string.rp_export_hint, count, chat.turns.size - count)) },
        confirmButton = {
            OcTextButtonEx(tr(R.string.rp_save_as), {
                confirming = false
                preparing = true
                stamp = moment
                scope.launch {
                    approved = withContext(Dispatchers.Default) { chat.exportDigest(moment, you, unnamed) }
                    preparing = false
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
