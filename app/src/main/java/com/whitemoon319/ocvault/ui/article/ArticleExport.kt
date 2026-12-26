package com.whitemoon319.ocvault.ui.article

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.data.model.newId
import kotlinx.coroutines.CoroutineScope
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ExportSelection(
    val actor: String?, val chapters: List<Article>, val directory: List<Article> = chapters,
    val excluded: Set<String> = emptySet(), val format: Boolean = false,
) {
    val selected get() = chapters.filterNot { it.id in excluded }
    fun matches(filter: String?, visible: List<Article>, all: List<Article>) =
        actor == filter && chapters == visible && directory == all
}

internal data class ExportFile(
    val name: String, val mime: String, val bytes: () -> ByteArray,
    val success: String, val failure: String, val id: String = newId(),
)

/** Main-thread handoff from either editor to the shared writer. A late picker result
 * cannot cancel another request or release a file while its bytes are being written. */
internal class ExportSession {
    private var active by mutableStateOf<ExportFile?>(null)
    private var writing = false
    val busy get() = active != null

    fun tryStart(file: ExportFile): Boolean {
        if (busy) return false
        active = file
        return true
    }

    fun claim(id: String): ExportFile? = active?.takeIf { it.id == id && !writing }?.also { writing = true }

    fun cancel(id: String): ExportFile? = active?.takeIf { it.id == id && !writing }?.also { active = null }

    fun finish(file: ExportFile) {
        if (active === file && writing) {
            writing = false
            active = null
        }
    }
}

internal class ArticleExport(private val app: Application, private val scope: CoroutineScope) {
    private val session = ExportSession()
    val busy get() = session.busy

    fun tryStart(file: ExportFile, choose: (Intent) -> Unit): Boolean {
        if (!session.tryStart(file)) return false
        if (Build.VERSION.SDK_INT >= 29) write(file.id, null)
        else try {
            choose(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = file.mime
                putExtra(Intent.EXTRA_TITLE, file.name)
            })
        } catch (_: Exception) {
            session.cancel(file.id)
            Toast.makeText(app, file.failure, Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }

    fun cancel(id: String, message: String) {
        val file = session.cancel(id) ?: return
        Toast.makeText(app, "$message · ${file.name}", Toast.LENGTH_SHORT).show()
    }

    fun write(id: String, uri: Uri?) {
        val file = session.claim(id) ?: return
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = file.bytes()
                        if (uri == null) saveBytes(app, file.name, file.mime, bytes)
                        else app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes); true } == true
                    }.getOrDefault(false)
                }
                Toast.makeText(app, if (ok) file.success else file.failure, Toast.LENGTH_LONG).show()
            } finally {
                session.finish(file)
            }
        }
    }
}

@Composable
internal fun articleExporter(
    exporter: ArticleExport, base: String, chapters: List<Article>, singleCast: List<Oc>? = null,
): (String) -> Boolean {
    val app = LocalContext.current.applicationContext
    var waiting by rememberSaveable { mutableStateOf<String?>(null) }
    val cancelled = tr(R.string.export_cancelled)
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = waiting ?: return@rememberLauncherForActivityResult
        waiting = null
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) exporter.write(id, uri)
        else exporter.cancel(id, cancelled)
    }
    val success = tr(if (Build.VERSION.SDK_INT >= 29) R.string.art_export_ok else R.string.export_saved)
    val failure = tr(R.string.art_export_fail)
    val running = tr(R.string.export_running)
    val previous = tr(R.string.export_previous)
    return { kind ->
        val mime = when (kind) {
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        }
        val name = "$base.$kind"
        val file = ExportFile(name, mime, {
            when (kind) {
                "txt" -> (if (singleCast == null) textOfAll(chapters) else textOf(chapters.single())).toByteArray()
                "md" -> (if (singleCast == null) markdownOfAll(chapters) else markdownOf(chapters.single(), singleCast)).toByteArray()
                else -> docxOfAll(chapters)
            }
        }, "$success · $name", "$failure · $name")
        val accepted = exporter.tryStart(file) {
            waiting = file.id
            chooser.launch(it)
        }
        if (accepted) Toast.makeText(app, "$running · $name", Toast.LENGTH_SHORT).show()
        else if (exporter.busy) Toast.makeText(app, previous, Toast.LENGTH_LONG).show()
        else waiting = null
        accepted
    }
}
