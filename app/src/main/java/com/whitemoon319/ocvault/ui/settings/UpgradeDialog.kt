package com.whitemoon319.ocvault.ui.settings

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLocale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.*
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

// Keep the pickers outside lazy rows. A document result can return after those rows have left composition.
@Composable
internal fun rememberUpgradeDialog(vm: VaultViewModel): () -> Unit {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var show by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var damaged by remember { mutableStateOf(emptyList<CopyBlock>()) }
    var report by remember { mutableStateOf<CopyReport?>(null) }
    var selected by remember { mutableStateOf<android.net.Uri?>(null) }
    var recovery by remember { mutableStateOf<TimePacket?>(null) }
    fun perform(export: Boolean, run: suspend () -> CopyReport?) {
        if (busy) return
        busy = true
        show = true
        report = null
        recovery = null
        damaged = emptyList()
        message = R.string.copy_working
        scope.launch {
            try {
                report = withContext(Dispatchers.IO) { run() }
                message = if (export) R.string.copy_saved else null
            } catch (e: CancellationException) { throw e }
            catch (e: DamagedCopy) { message = R.string.copy_damaged; damaged = e.blocks }
            catch (_: Exception) { message = if (export) R.string.copy_write_fail else R.string.copy_read_fail }
            finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) perform(true) {
            val file = File.createTempFile("oc-upgrade-", ".zip", ctx.cacheDir)
            try {
                vm.writeUpgradeCopy(file)
                checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
            } finally { file.delete() }
            null
        }
    }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) selected = uri
        if (uri != null) perform(false) {
            checkNotNull(ctx.contentResolver.openInputStream(uri)).use { rehearseUpgrade(ctx, it) }
        }
    }
    fun selectDocument(launch: () -> Unit) {
        try {
            launch()
            return
        } catch (error: RuntimeException) {
            if (error !is android.content.ActivityNotFoundException && error !is SecurityException) throw error
        }
        report = null
        recovery = null
        damaged = emptyList()
        message = R.string.copy_no_picker
    }
    fun close() {
        show = false
        selected = null
        report = null
        recovery = null
        damaged = emptyList()
        message = null
    }
    fun recover(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = R.string.copy_working
        damaged = emptyList()
        scope.launch {
            try {
                work()
                if (message == R.string.copy_working) message = null
            } catch (e: CancellationException) { throw e }
            catch (e: DamagedCopy) { message = R.string.copy_damaged; damaged = e.blocks }
            catch (_: Exception) {
                message = if (recovery == null) R.string.copy_read_fail else R.string.mt_recover_failed
            } finally { busy = false }
        }
    }
    if (show) UpgradeDialog(busy, message, damaged, report,
        { selectDocument { save.launch("ocvault-upgrade-${LocalDate.now()}.zip") } },
        { selectDocument { read.launch(arrayOf("*/*")) } },
        ::close) {
        val reviewed = report
        val uri = selected
        if (BuildConfig.MULTI_TIMELINE && reviewed != null && uri != null && !busy) {
            if (recovery == null && reviewed.projects > 0 && reviewed.problemCount == 0 && reviewed.conflicts == 0) {
                var confirm by remember(reviewed, uri) { mutableStateOf(false) }
                if (!confirm) TextButton(tr(R.string.mt_restore_library), { confirm = true }, Modifier.testTag("library-restore"))
                else {
                    Text(tr(R.string.mt_restore_library_scope))
                    Actions {
                        TextButton(tr(R.string.label_cancel), { confirm = false })
                        TextButton(tr(R.string.mt_restore_library_confirm), {
                            confirm = false
                            recover {
                                try {
                                    withContext(Dispatchers.IO) {
                                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use {
                                            (ctx as com.whitemoon319.ocvault.OcApp).db.restoreLibrary(ctx, it, reviewed)
                                        }
                                    }
                                } catch (cancel: CancellationException) { throw cancel }
                                catch (bad: DamagedCopy) { throw bad }
                                catch (_: Exception) { message = R.string.mt_restore_library_failed; return@recover }
                                selected = null
                                report = null
                                message = R.string.mt_restore_library_done
                            }
                        }, Modifier.testTag("library-confirm"))
                    }
                }
            }
            RecoveryPanel(reviewed, recovery, { pid ->
                if (pid == null) { recovery = null; message = null }
                else recover {
                    recovery = withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use { recoverProject(ctx, it, reviewed, pid) }
                    }
                }
            }) { packet ->
                recover {
                    withContext(Dispatchers.IO) { vm.projectLines.importNew(packet) }
                    close()
                    vm.setCurrentProject(packet.book.projectId)
                }
            }
        }
    }
    return { show = true }
}

@Composable
private fun blockTitle(block: CopyBlock) = tr(when (block) {
    CopyBlock.Items -> R.string.copy_items
    CopyBlock.Bodies -> R.string.copy_bodies
    CopyBlock.Versions -> R.string.copy_versions
    CopyBlock.Conflicts -> R.string.copy_conflicts
    CopyBlock.Bases -> R.string.copy_bases
    CopyBlock.Progress -> R.string.copy_progress
})

@Composable
internal fun UpgradeDialog(busy: Boolean, message: Int?, damaged: List<CopyBlock>, report: CopyReport?,
    save: () -> Unit, read: () -> Unit, close: () -> Unit, recovery: @Composable () -> Unit = {}) = OpaqueTheme {
    OcDialog(onDismissRequest = { if (!busy) close() }, title = { Text(tr(R.string.copy_title)) }, text = {
        key(message, report) {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (message != null) {
                    val failed = !busy && message != R.string.copy_saved
                    Text(tr(message), Modifier.testTag("copy-message").semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                for (block in damaged) Text(blockTitle(block), color = MaterialTheme.colorScheme.error)
                if (report != null) CopyDetails(report)
                recovery()
                Text(tr(R.string.copy_boundary), style = MaterialTheme.typography.bodySmall)
                TextButton(tr(R.string.copy_read), read, Modifier.testTag("copy-read"), enabled = !busy)
                Text(tr(R.string.copy_scope), style = MaterialTheme.typography.bodySmall)
                TextButton(tr(R.string.copy_save), save, Modifier.testTag("copy-save"), enabled = !busy)
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close, enabled = !busy) })
}

@Composable
private fun CopyDetails(r: CopyReport) {
    Text(if (r.problemCount == 0) tr(R.string.copy_success) else tr(R.string.copy_problems, r.problemCount),
        Modifier.testTag("copy-result").semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleSmall)
    if (r.problems.isNotEmpty()) Text(r.problems.joinToString(" · "), color = MaterialTheme.colorScheme.error)
    val locale = LocalLocale.current.platformLocale
    val time = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.DEFAULT, DateFormat.DEFAULT, locale) }
    Text(time.format(Date(r.created)))
    Text(tr(R.string.copy_totals, r.projects, r.people, r.orders, r.revisions, r.sessions, r.attachments))
    Text(tr(R.string.copy_status, r.dirty, r.conflicts, r.since?.toString() ?: "—"))
    for ((block, count) in r.counts) Text(blockTitle(block) + " · $count", style = MaterialTheme.typography.bodySmall)
    Text(tr(R.string.copy_samples), style = MaterialTheme.typography.titleSmall)
    for (s in r.samples) Text(tr(R.string.copy_sample, s.person, s.event.ifBlank { "—" }, s.experiences, s.relations, s.known))
}
