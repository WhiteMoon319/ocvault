package com.whitemoon319.ocvault.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.data.repo.CopyReport
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.time.*
import kotlinx.coroutines.*

@Composable internal fun RecoveryPanel(report: CopyReport, packet: TimePacket?, preview: (String?) -> Unit,
    install: (TimePacket) -> Unit) {
    if (report.problemCount != 0 || report.conflicts != 0) return Small(tr(R.string.mt_recover_blocked))
    if (report.recoverable.isEmpty()) return
    Section(tr(R.string.mt_recover))
    if (packet == null) {
        Small(tr(R.string.mt_recover_check))
        for (entry in report.recoverable) TextButton(entry.title + " · " + entry.id,
            { preview(entry.id) }, Modifier.testTag("copy-inspect-${entry.id}"))
        return
    }
    val original = packet.book
    var selected by remember(packet) { mutableStateOf(original.selected) }
    val book = remember(selected, packet) { original.at(selected) }
    val line = book.active
    val main = remember(packet) { (readMainline(Treaty.owner, original.projectId,
        packet.source.map { it.entity() }, emptySet()) as MainlineRead.Ready).axis }
    Text(packet.title + " · " + original.projectId)
    Text(tr(R.string.trial_summary, book.lines.size, book.lines.sumOf { it.versions.size }))
    Actions {
        for (item in book.lines) Pick(item.label(), item.id == selected, "copy-line-${item.id}") { selected = item.id }
    }
    val events = remember(line, main) { line.axis(main).chronological() }
    val links = book.studio.links.filter { it.from.line == selected || it.to.line == selected }
    Small(tr(R.string.mt_recover_info, events.size, line.clips.size, links.size))
    for (event in events.takeLast(8)) Text(event.title)
    if (line.clips.isNotEmpty()) Section(tr(R.string.mt_cut))
    for (clip in line.clips.take(8)) Small(clip.events.take(8).joinToString(" · ") { it.title })
    if (links.isNotEmpty()) Section(tr(R.string.mt_link))
    for (link in links.take(8)) Small(link.from.event.title + " → " + link.to.event.title + " · " + link.caption)
    Small(tr(R.string.mt_export_hint))
    Small(tr(R.string.mt_recover_scope))
    val proposal = packet.copy(book = book)
    SaveRecoveredProject(proposal)
    Apply(R.string.mt_recover_open, "copy-confirm") { install(proposal) }
    TextButton(tr(R.string.label_cancel), { preview(null) })
}

@Composable private fun SaveRecoveredProject(packet: TimePacket) {
    val files = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var status by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<TimePacket?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val chosen = pending
        if (uri == null || chosen == null) pending = null
        else scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = TimeArchive.encode(chosen)
                    checkNotNull(files.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    check(checkNotNull(files.openInputStream(uri)).use(TimeArchive::read) == chosen)
                }
                status = R.string.trial_exported
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = R.string.copy_write_fail }
            finally { pending = null }
        }
    }
    if (status != 0) Small(tr(status))
    TextButton(tr(R.string.trial_export), {
        pending = packet
        status = 0
        try { launcher.launch("chisu-lines-${packet.book.projectId}.json") }
        catch (_: RuntimeException) { pending = null; status = R.string.copy_no_picker }
    }, enabled = pending == null)
}
