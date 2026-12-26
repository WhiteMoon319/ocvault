package com.whitemoon319.ocvault.ui.article

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ExportSelection(
    val actor: String?, val available: List<Article>, val directory: List<Article> = available,
    val excluded: Set<String> = emptySet(), val format: Boolean = false,
) {
    val chapters get() = available.filterNot { it.id in excluded }
    fun matches(filter: String?, visible: List<Article>, all: List<Article>) =
        actor == filter && available == visible && directory == all
}

private data class ExportFile(
    val name: String, val mime: String, val bytes: () -> ByteArray,
    val success: String, val failure: String,
)

internal class ArticleExport(private val app: Application, private val scope: CoroutineScope) {
    private var pending: ExportFile? = null
    var busy by mutableStateOf(false)
        private set

    fun start(
        name: String, mime: String, bytes: () -> ByteArray, success: String, failure: String,
        choose: (Intent) -> Unit,
    ) {
        if (busy) return
        busy = true
        pending = ExportFile(name, mime, bytes, success, failure)
        if (Build.VERSION.SDK_INT >= 29) write(null)
        else runCatching {
            choose(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mime
                putExtra(Intent.EXTRA_TITLE, name)
            })
        }.onFailure {
            cancel()
            Toast.makeText(app, failure, Toast.LENGTH_LONG).show()
        }
    }

    fun cancel() {
        pending = null
        busy = false
    }

    fun write(uri: Uri?) {
        val file = pending ?: return
        pending = null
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
                busy = false
            }
        }
    }
}

@Composable
internal fun articleExporter(
    exporter: ArticleExport, base: String, chapters: List<Article>, singleCast: List<Oc>? = null,
): (String) -> Unit {
    val app = LocalContext.current.applicationContext
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val uri = it.data?.data
        if (it.resultCode == android.app.Activity.RESULT_OK && uri != null) exporter.write(uri)
        else exporter.cancel()
    }
    val success = tr(if (Build.VERSION.SDK_INT >= 29) R.string.art_export_ok else R.string.export_saved)
    val failure = tr(R.string.art_export_fail)
    val running = tr(R.string.export_running)
    return { kind ->
        val mime = when (kind) {
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        }
        Toast.makeText(app, running, Toast.LENGTH_SHORT).show()
        if (!exporter.busy) exporter.start("$base.$kind", mime, {
            when (kind) {
                "txt" -> (if (singleCast == null) textOfAll(chapters) else textOf(chapters.single())).toByteArray()
                "md" -> (if (singleCast == null) markdownOfAll(chapters) else markdownOf(chapters.single(), singleCast)).toByteArray()
                else -> docxOfAll(chapters)
            }
        }, success, failure) { chooser.launch(it) }
    }
}
