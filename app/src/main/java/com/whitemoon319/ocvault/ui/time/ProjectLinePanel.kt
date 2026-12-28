package com.whitemoon319.ocvault.ui.time

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable
internal fun LoadingLines(controller: ProjectLineController, state: LineState) {
    Box(Modifier.fillMaxSize().padding(Spacing.lg), contentAlignment = Alignment.Center) {
        if (state.problem == 0) androidx.compose.material3.CircularProgressIndicator()
        else Column {
            Text(tr(state.problem))
            TextButton(tr(R.string.trial_retry), controller::retry)
        }
    }
}

@Composable
internal fun LineNotices(controller: ProjectLineController, state: LineState) {
    val context = LocalContext.current
    if (state.problem != 0) LaunchedEffect(state.problem) {
        Toast.makeText(context, state.problem, Toast.LENGTH_LONG).show()
        if (state.problem != R.string.lines_changed) controller.dismiss()
    }
}

@Composable
internal fun ProjectLine.label(): String {
    val title = name.ifBlank { tr(R.string.trial_main) }
    return if (round == null) title else title + " · " + tr(R.string.mt_round, round.number)
}

@Composable
internal fun ProjectLine.origin(): String {
    if (independent) return tr(R.string.mt_parallel_hint)
    val fork = base ?: return ""
    val date = stampText(fork.past.eras, fork.cut.stamp)
    val moment = tr(if (fork.cut.before) R.string.lines_origin_before else R.string.lines_origin_after,
        originTitle.ifBlank { date })
    return if (originTitle.isBlank()) moment else "$date · $moment"
}

@Composable
internal fun LineDialog(title: String, dismiss: () -> Unit, confirm: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    OpaqueTheme {
        OcDialog(onDismissRequest = dismiss, title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm), content = content)
            },
            dismissButton = if (confirm == null) null else ({ TextButton(tr(R.string.trial_cancel), dismiss) }),
            confirmButton = confirm ?: { TextButton(tr(R.string.label_close), dismiss, Modifier.testTag("lines-close")) })
    }
}

@Composable
internal fun ForkDialog(controller: ProjectLineController, book: ProjectLines, axis: Timeline,
    event: TimelineEvent, busy: Boolean, dismiss: () -> Unit) {
    var name by rememberSaveable(event.id) { mutableStateOf("") }
    var before by rememberSaveable(event.id) { mutableStateOf(true) }
    val cut = remember(axis, event, before) { axis.cutAt(event, before) }
    val count = remember(axis, cut) { cut?.let(axis::inheritedCount) }
    val valid = book.accepts(name)
    LineDialog(tr(R.string.trial_fork), { if (!busy) dismiss() }, confirm = {
        TextButton(tr(R.string.trial_fork_ok), {
            controller.run(book, dismiss) { it.fork(book, axis, event, before, name) }
        }, Modifier.testTag("lines-create"), !busy && valid && cut != null)
    }) {
        Text(event.title.ifBlank { tr(R.string.ed_untitled) }, style = MaterialTheme.typography.titleMedium)
        Text(stampText(axis.eras, event.stamp), style = MaterialTheme.typography.bodySmall)
        Actions {
            for (value in listOf(true, false)) OcFilterChip(before == value, { before = value },
                { Text(tr(if (value) R.string.lines_before else R.string.lines_after)) },
                Modifier.testTag(if (value) "lines-before" else "lines-after"), enabled = !busy)
        }
        if (count == null) Text(tr(R.string.lines_order), color = MaterialTheme.colorScheme.error)
        else Text(tr(R.string.lines_summary, count, axis.events.size - count), style = MaterialTheme.typography.bodyMedium)
        TextField(name, { name = it }, Modifier.fillMaxWidth().testTag("lines-name"),
            label = tr(R.string.trial_fork_name), singleLine = true, enabled = !busy)
        if (!valid && name.isNotEmpty()) Text(tr(R.string.trial_name_bad), color = MaterialTheme.colorScheme.error)
        Text(tr(R.string.lines_limit), style = MaterialTheme.typography.bodySmall)
    }
}
