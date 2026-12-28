package com.whitemoon319.ocvault.ui.time

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.*

@Composable internal fun ImportProject(vm: VaultViewModel, timeline: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(tr(R.string.mt_import), { open = true })
    if (open) LineDialog(tr(R.string.mt_import), { open = false }) {
        PacketPanel(vm, null, { open = false }, timeline)
    }
}

private data class Proposal(val packet: TimePacket, val expected: TimePacket?, val plan: TimeExchange.Plan? = null)

@Composable internal fun PacketPanel(vm: VaultViewModel, book: ProjectLines?, dismiss: () -> Unit, timeline: () -> Unit = {}) {
    val host = LocalContext.current
    val files = host.contentResolver
    val scope = rememberCoroutineScope()
    val controller = vm.projectLines
    var busy by remember { mutableStateOf(false) }
    var proposal by remember(book) { mutableStateOf<Proposal?>(null) }
    var status by remember { mutableIntStateOf(0) }
    fun work(error: Int, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = 0
        proposal = null
        scope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                status = when (failure) {
                    is TrialConflict -> R.string.mt_conflict
                    is TrialFull -> R.string.lines_full
                    else -> error
                }
            } finally { busy = false }
        }
    }
    val read = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) work(R.string.mt_file_error) {
            proposal = withContext(Dispatchers.IO) {
                val incoming = requireNotNull(files.openInputStream(uri)).use(TimeArchive::read)
                if (book == null) Proposal(incoming, null) else {
                    val local = controller.packet(book)
                    Proposal(local.merge(incoming), local)
                }
            }
        }
    }
    val write = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null && book != null) work(R.string.mt_file_error) {
            withContext(Dispatchers.IO) {
                val current = controller.packet(book)
                val bytes = TimeArchive.encode(current)
                requireNotNull(files.openOutputStream(uri, "wt")).use { it.write(bytes) }
                check(requireNotNull(files.openInputStream(uri)).use(TimeArchive::read) == current)
            }
            status = R.string.trial_exported
        }
    }
    Small(tr(R.string.mt_export_hint))
    if (status != 0) Text(tr(status))
    if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
    val ready = proposal
    if (ready != null) {
        val packet = ready.packet
        Section(packet.title)
        Text(tr(R.string.trial_summary, packet.book.lines.size, packet.book.lines.sumOf { it.versions.size }))
        for (line in packet.book.lines) Small(line.label())
        val local = ready.expected
        val plan = ready.plan
        if (plan != null) {
            Small(plan.path)
            Text(tr(if (plan.uploads) R.string.trial_upload else R.string.trial_download))
        }
        val label = when {
            plan != null -> R.string.trial_sync_ok
            local == null -> R.string.mt_new
            else -> R.string.mt_merge
        }
        Apply(label, "confirm-copy", !busy) {
            if (local == null) work(R.string.mt_file_error) {
                withContext(Dispatchers.IO) { controller.importNew(packet) }
                dismiss()
                vm.openInProject(packet.book.projectId, timeline)
            } else controller.run(local.book, {
                if (plan != null) Toast.makeText(host, R.string.trial_synced, Toast.LENGTH_LONG).show()
                dismiss()
            }) { store ->
                val next = plan?.commit(store.packet(local.book)) ?: packet
                store.install(next, local)
            }
        }
        TextButton(tr(R.string.trial_cancel), { proposal = null })
        return
    }
    if (book != null) Apply(R.string.trial_export, "time-export", !busy) {
        write.launch("chisu-lines-${book.projectId}.json")
    }
    Apply(R.string.trial_import, "time-import", !busy) {
        read.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }
    if (book == null) return
    Section(tr(R.string.trial_sync))
    Small(tr(R.string.mt_web))
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    Input(address, tr(R.string.trial_url), "time-url") { address = it }
    Input(user, tr(R.string.trial_user), "time-user") { user = it }
    OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
        label = { Text(tr(R.string.trial_pass)) }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Apply(R.string.trial_check, "time-check", !busy && address.isNotBlank()) {
        val url = address
        val username = user
        val password = pass
        work(R.string.trial_dav_error) {
            val plan = withContext(Dispatchers.IO) {
                TimeExchange.connect(url, username, password).prepare(controller.packet(book))
            }
            proposal = Proposal(plan.next, plan.local, plan)
        }
    }
}
