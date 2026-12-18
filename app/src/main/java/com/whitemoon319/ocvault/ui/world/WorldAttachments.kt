package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

import android.content.Context
import androidx.core.graphics.createBitmap
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.ui.roleplay.Hint
import kotlinx.coroutines.*
import java.io.File

private suspend fun <T> staged(ctx: Context, block: suspend (File) -> T): T = withContext(Dispatchers.IO) {
    val tmp = File.createTempFile("world-", ".tmp", ctx.cacheDir)
    try { block(tmp) } finally { tmp.delete() }
}

@Composable
internal fun ImportAttachment(vm: VaultViewModel, root: WorldEntry, owner: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pending
        pending = null
        if (uri != null && target != null) scope.launch {
            busy = true
            failed = !runCatching {
                staged(ctx) { file ->
                    val resolver = ctx.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }.orEmpty()
                    val record = requireNotNull(resolver.openInputStream(uri)).use { input ->
                        file.outputStream().use { out ->
                            WorldFile.stage(root.projectId, root.id, target, name, input, out)
                        }
                    }
                    vm.currentProjectId.value == root.projectId && vm.worldFiles.add(record, file)
                }
            }.getOrDefault(false)
            busy = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextButton(tr(if (busy) R.string.slice_loading else R.string.hub_attach), {
            pending = owner
            launcher.launch(arrayOf("*/*"))
        }, enabled = !busy)
        Hint(tr(if (failed) R.string.hub_import_error else R.string.hub_attach_hint))
    }
}

@Composable
internal fun AttachmentCard(vm: VaultViewModel, f: WorldFile, title: String, available: Int, recovering: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<File?>(null) }
    DisposableEffect(f.id) { onDispose { preview?.delete() } }
    fun execute(block: suspend () -> Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try { failed = !block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(
        if (f.pdf) "application/pdf" else "application/octet-stream")) { uri ->
        if (uri != null) execute {
            staged(ctx) { tmp ->
                if (!tmp.outputStream().use { vm.currentProjectId.value == f.projectId && vm.worldFiles.read(f, it, recovering) }) return@staged false
                requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                }
                true
            }
        }
    }
    HubCard(f.name, title + " · " + ((f.size + 1023) / 1024) + " KiB") {
        if (available < f.count) {
            Hint(tr(R.string.hub_incomplete_file, available, f.count))
            return@HubCard
        }
        if (failed) Hint(tr(R.string.hub_file_failed))
        if (busy) Hint(tr(R.string.slice_loading))
        Actions {
            if (f.pdf) TextButton(tr(R.string.hub_pdf), {
                execute {
                    val tmp = File.createTempFile("world-", ".pdf", ctx.cacheDir)
                    try {
                        if (!tmp.outputStream().use { vm.currentProjectId.value == f.projectId && vm.worldFiles.read(f, it, recovering) }) return@execute false
                        currentCoroutineContext().ensureActive()
                        preview = tmp
                        true
                    } finally { if (preview != tmp) tmp.delete() }
                }
            }, enabled = !busy)
            TextButton(tr(R.string.hub_download), { export.launch(f.name) }, enabled = !busy)
            if (!recovering) TextButton(tr(R.string.ed_delete), { deleting = true }, enabled = !busy)
        }
    }
    if (deleting) OcDialog(onDismissRequest = { deleting = false },
        title = { Text(tr(R.string.hub_delete)) }, text = { Text(f.name) },
        confirmButton = { TextButton(tr(R.string.ed_delete), {
            deleting = false
            execute { vm.currentProjectId.value == f.projectId && vm.worldFiles.remove(f) }
        }) }, dismissButton = { TextButton(tr(R.string.label_cancel), { deleting = false }) })
    preview?.let { tmp -> PdfPage(tmp, f.name) { preview = null; tmp.delete() } }
}

@Composable
private fun PdfPage(file: File, name: String, close: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, file, page) {
        val index = page
        value = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { doc ->
                        doc.openPage(index).use { p ->
                            val scale = 1500f / maxOf(p.width, p.height).coerceAtLeast(1)
                            val b = createBitmap((scale * p.width).toInt().coerceIn(1,1500),
                                (scale * p.height).toInt().coerceIn(1,1500), Bitmap.Config.ARGB_8888)
                            b.eraseColor(android.graphics.Color.WHITE)
                            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            doc.pageCount to b
                        }
                    }
                }
            }.getOrNull()
        }
        failed = result == null
        if (result != null) count = result.first
        value = result?.second
    }
    OcDialog(onDismissRequest = close, title = { Text(name, maxLines = 1) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                bitmap?.let { Image(it.asImageBitmap(), name, Modifier.fillMaxWidth().heightIn(max = 360.dp)) }
                    ?: Hint(tr(if (failed) R.string.hub_file_failed else R.string.slice_loading))
                if (count > 0) Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton("‹", { page-- }, enabled = page > 0 && (bitmap != null || failed))
                    Text("${page+1} / $count")
                    TextButton("›", { page++ }, enabled = page+1 < count && (bitmap != null || failed))
                }
            }
        },
        confirmButton = { TextButton(tr(R.string.label_close), close) })
}
