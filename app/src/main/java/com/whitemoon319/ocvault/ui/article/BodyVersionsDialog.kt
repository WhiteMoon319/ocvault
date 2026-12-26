package com.whitemoon319.ocvault.ui.article

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.db.BodyHeading
import com.whitemoon319.ocvault.data.db.BodyVersion
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.ReignHint
import com.whitemoon319.ocvault.ui.timeline.ReignLink
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** Linear comparison even for a long repeated paragraph. Kotlin's common ends respect surrogate pairs. */
internal fun changedText(old: String, current: String): Pair<String, String> {
    val start = old.commonPrefixWith(current).length
    val end = old.drop(start).commonSuffixWith(current.drop(start)).length
    return old.substring(start, old.length - end) to current.substring(start, current.length - end)
}

@Composable
private fun versionLabel(slot: String, createdAt: Long, label: String): String {
    val kind = when {
        slot.startsWith("day:") -> tr(R.string.body_day)
        slot.startsWith("before:") -> tr(R.string.body_pre)
        else -> label
    }
    val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(createdAt))
    return "$kind · $time · #${slot.substringAfter(':').take(10)}"
}

@Composable
internal fun BodyVersionsDialog(vm: VaultViewModel, writer: VaultViewModel.ArticleWriter, article: Article,
    close: () -> Unit, restored: (Article) -> Unit) = OpaqueTheme {
    val archive = vm.bodyArchive
    val scope = rememberCoroutineScope()
    val app = LocalContext.current.applicationContext
    val suffix = tr(R.string.art_copy_suffix)
    val success = tr(R.string.body_copied)
    val failure = saveFailure()
    var name by rememberSaveable { mutableStateOf("") }
    var headings by remember { mutableStateOf<List<BodyHeading>?>(null) }
    var selected by remember { mutableStateOf<BodyVersion?>(null) }
    var confirm by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val exit = { if (!busy) close() }
    suspend fun refresh() {
        headings = archive.list(article)
        if (headings == null) { failure(); close() }
    }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { action() } finally { busy = false } }
    }
    LaunchedEffect(article) { refresh() }
    OcDialog(onDismissRequest = exit, title = { Text(tr(R.string.body_archive)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 465.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item {
                ReignHint(tr(R.string.body_note))
                TextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                    label = tr(R.string.body_name))
                TextButton(tr(R.string.body_mark), { perform {
                    if (archive.mark(article, name)) { name = ""; refresh() } else failure()
                } }, enabled = !busy && name.isNotBlank() && headings != null)
            }
            items(headings.orEmpty(), key = { it.slot }) { heading ->
                WorkDivider()
                ReignLink(versionLabel(heading.slot, heading.createdAt, heading.label)) { perform {
                    val entry = archive.read(article, heading.slot)
                    if (entry == null || entry.createdAt != heading.createdAt) { failure(); refresh() } else selected = entry
                } }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), exit, enabled = !busy) })
    selected?.let { entry ->
        val label = versionLabel(entry.slot, entry.createdAt, entry.label)
        val cancel = { if (!busy) selected = null }
        val same = article.body == entry.body
        val diff = remember(entry, article.body) { changedText(entry.body, article.body) }
        var full by remember(entry) { mutableStateOf(same) }
        fun restore(copy: Boolean) = perform {
            val saved = writer.restoreBody(article, entry, if (copy) suffix else null)
            if (saved == null) { failure(); selected = null; refresh() }
            else {
                if (copy) Toast.makeText(app, success, Toast.LENGTH_LONG).show() else restored(saved)
                close()
            }
        }
        OcDialog(onDismissRequest = cancel, title = { Text(tr(R.string.body_compare)) }, text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(label)
                if (same) ReignHint(tr(R.string.body_same)) else {
                    TextButton(tr(R.string.body_replace), { confirm = R.string.body_replace_ask }, enabled = !busy)
                    ReignLink(tr(if (full) R.string.body_part else R.string.body_full)) { full = !full }
                    if (!full) ReignHint(tr(R.string.body_range))
                }
                ReignHint(tr(R.string.body_then))
                Text((if (full) entry.body else diff.first).ifEmpty { tr(R.string.body_empty) }, style = MaterialTheme.typography.bodyMedium)
                if (!same) {
                    ReignHint(tr(R.string.body_now))
                    Text((if (full) article.body else diff.second).ifEmpty { tr(R.string.body_empty) }, style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(tr(R.string.tl_delete), { confirm = R.string.body_delete_ask }, enabled = !busy)
            }
        }, confirmButton = { TextButton(tr(R.string.body_copy), { restore(true) }, enabled = !busy) },
            dismissButton = { TextButton(tr(R.string.ed_back), cancel, enabled = !busy) })
        confirm?.let { question ->
            val dismiss = { confirm = null }
            val remove = question == R.string.body_delete_ask
            OcDialog(onDismissRequest = dismiss, title = { Text(article.title.ifBlank { tr(R.string.art_untitled) }) },
                text = { Text(label + "\n" + tr(question), Modifier.verticalScroll(rememberScrollState())) }, confirmButton = {
                TextButton(tr(if (remove) R.string.tl_delete else R.string.body_replace), {
                    dismiss()
                    if (remove) perform {
                        if (!archive.remove(article, entry)) failure()
                        selected = null
                        refresh()
                    } else restore(false)
                }, enabled = !busy)
            }, dismissButton = { TextButton(tr(R.string.cancel), dismiss) })
        }
    }
}
