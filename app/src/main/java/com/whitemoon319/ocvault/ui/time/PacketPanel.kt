package com.whitemoon319.ocvault.ui.time

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    var cycle by remember { mutableStateOf("") }
    fun work(error: Int, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        status = 0
        cycle = ""
        proposal = null
        scope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                status = when (failure) {
                    is InheritanceCycle -> {
                        cycle = failure.path.joinToString(" → ", limit = 16) { id ->
                            id.take(64).filter { it.isLetterOrDigit() || it in "_-" }
                        }
                        R.string.mt_parent_cycle
                    }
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
    if (book != null && proposal == null) StoragePanel(vm, book, busy)
    Small(tr(R.string.mt_export_hint))
    if (status != 0) Text(tr(status))
    if (cycle.isNotEmpty()) Small(cycle)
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
    if (book != null) ReadingPanel(vm, book, busy)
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

@Composable internal fun ReadingPanel(vm: VaultViewModel, book: ProjectLines, locked: Boolean, chapter: String? = null) {
    val controller = vm.projectLines
    val main by vm.timeline.collectAsStateWithLifecycle()
    if (main.projectId != book.projectId) return
    val title = tr(if (chapter == null) R.string.mt_read_copy else R.string.mt_outline)
    var open by remember(book, main, chapter) { mutableStateOf(false) }
    TextButton(title, { open = true }, enabled = !locked)
    if (!open) return
    val files = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var status by remember { mutableIntStateOf(0) }
    val heading = book.active.label()
    suspend fun text(): String {
        val packet = controller.packet(book)
        check(packet.book == book && vm.timeline.value == main && vm.currentProjectId.value == book.projectId)
        if (chapter != null) return packet.readerOutline(main, chapter)
        val history = readMainline(Treaty.owner, book.projectId, packet.source.map { it.entity() }, emptySet())
        check(history is MainlineRead.Ready && history.matches(main))
        return book.readingCopy(main, heading, ending)
    }
    var preview by remember(ending, heading) { mutableStateOf<String?>(null) }
    LaunchedEffect(ending, heading) {
        status = 0
        try {
            preview = withContext(Dispatchers.Default) { text() }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { status = R.string.mt_slice_error }
    }
    val content = preview
    val save = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        if (uri != null && content != null && !writing) {
            writing = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        check(text() == content)
                        val bytes = content.encodeToByteArray()
                        requireNotNull(files.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        check(requireNotNull(files.openInputStream(uri)).use { it.matchesReadingCopy(bytes) })
                    }
                    status = R.string.mt_read_done
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { status = R.string.mt_file_error }
                finally { writing = false }
            }
        }
    }
    LineDialog(title, { if (!writing) open = false }) {
        Small(tr(if (chapter == null) R.string.mt_read_hint else R.string.mt_outline_hint))
        if (chapter == null && book.active.ending != null) Pick(tr(R.string.mt_read_end), ending) { if (!writing) ending = !ending }
        if (status != 0) Small(tr(status))
        if (content != null) {
            var page by remember(content) { mutableIntStateOf(0) }
            val chunks = remember(content) { content.chunked(1800) }
            Text(chunks[page])
            if (chunks.size > 1) Actions {
                TextButton("‹", { page-- }, enabled = page > 0)
                Small("${page + 1} / ${chunks.size}")
                TextButton("›", { page++ }, enabled = page < chunks.lastIndex)
            }
            Apply(R.string.mt_read_save, "reading-save", !writing && !locked) {
                try { save.launch(if (chapter == null) "chisu-${book.selected}.txt" else "chisu-outline.txt") }
                catch (_: RuntimeException) { status = R.string.copy_no_picker }
            }
        }
    }
}
