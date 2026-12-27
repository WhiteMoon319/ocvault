package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.ui.platform.LocalLocale
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.TimelineEditor
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DateHistoryDialog(axis: Timeline, close: () -> Unit, preview: (DateRevision) -> Unit) = OpaqueTheme {
    val index = remember(axis) { SceneIndex(axis) }
    val records = remember(axis) { axis.dateRevisions.asReversed() }
    val latest = remember(records) { records.filter { it.undoneAt == null }.distinctBy { it.eventId }.map { it.id }.toSet() }
    val locale = LocalLocale.current.platformLocale
    val time = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    OcDialog(onDismissRequest = close, title = { Text(tr(R.string.rev_log)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 470.dp).testTag("revision-list"),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            for (record in records) {
                val event = index.event(record.eventId)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                        Text(listOfNotNull(event?.title?.takeIf { it.isNotBlank() }, "#${record.eventId.take(8)}").joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall)
                        ReignHint(time.format(Date(record.changedAt)))
                        DatePair(axis, record.before, record.after)
                        when {
                            record.undoneAt != null -> ReignHint(tr(R.string.rev_done) + " · " + time.format(Date(record.undoneAt)))
                            record.id !in latest || event?.stamp != record.after -> {
                                if (event != null) ReignHint(tr(R.string.rev_now, stampText(axis.eras, event.stamp)))
                                ReignHint(tr(R.string.rev_replaced), true)
                            }
                            else -> TextButton(tr(R.string.rev_undo), { preview(record) }, Modifier.testTag("revision-undo"))
                        }
                        if (record.references.isNotEmpty()) ReignLink(tr(R.string.rev_refs, record.references.size)) {
                            expanded = if (expanded == record.id) null else record.id
                        }
                    }
                }
                if (expanded == record.id) items(record.references) { ref ->
                    val kind = LinkType.entries.firstOrNull { it.name == ref.type }
                    val group = DateEffect.entries.firstOrNull { it.name == ref.effect }
                    val type = if (kind == null) ref.type else linkName(kind)
                    val effect = if (group == null) ref.effect else effectName(group)
                    ReignHint("$effect · $type · #${ref.id.take(8)}" + (ref.owner?.let { " · #${it.take(8)}" } ?: ""))
                }
            }
        }
    }, confirmButton = { TextButton(tr(R.string.label_close), close) })
}

@Composable
internal fun DatePair(axis: Timeline, from: Stamp, to: Stamp) {
    Text(stampText(axis.eras, from) + " → " + stampText(axis.eras, to), style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun DateConfirmation(editor: TimelineEditor, change: DateChange, live: DateSources,
    back: () -> Unit, close: () -> Unit) {
    val report = change.report
    val undo = report.undoId != null
    val axis = change.shown.axis
    val label = tr(if (undo) R.string.rev_restore else R.string.rev_commit)
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<DateResult?>(null) }
    val stale = live != change.shown || failure == DateResult.Stale
    OcDialog(onDismissRequest = { if (!saving) back() }, title = { Text(label) }, text = {
        val warning = when {
            stale -> R.string.rev_check_changed
            failure == DateResult.Storage -> R.string.rev_write_error
            failure == DateResult.TooLarge -> R.string.rev_size
            else -> null
        }
        val scroll = rememberLazyListState()
        LaunchedEffect(warning) { if (warning != null) scroll.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).testTag("review-summary"), state = scroll,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (warning != null) item {
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { ReignHint(tr(warning), true) }
            }
            item {
                Text(report.original.title.ifBlank { "#${report.original.id.take(8)}" }, style = MaterialTheme.typography.titleSmall)
                DatePair(axis, report.original.stamp, report.proposed)
            }
            item { ReignHint(tr(if (undo) R.string.rev_undo_body else R.string.rev_confirm_body)) }
            for ((effect, entries) in report.impacts.groupBy { it.effect }) item {
                ReignHint(effectName(effect) + " · ${entries.size}")
            }
            if (axis.dayOrders != report.orders) {
                val before = if (undo) report.orders else axis.dayOrders
                val after = if (undo) axis.dayOrders else report.orders
                item { ReignHint(tr(if (undo) R.string.rev_orders_back else R.string.rev_orders_clear), true) }
                items(before - after.toSet()) { order -> Text(stampText(axis.eras, order.day)) }
            }
        }
    }, dismissButton = {
        TextButton(tr(if (stale) R.string.rev_recheck else R.string.label_back), back, Modifier.testTag("review-back"), !saving)
    }, confirmButton = {
        if (!stale) TextButton(if (saving) tr(R.string.rev_processing) else label, {
            if (!saving) {
                failure = null
                saving = true
                editor.saveDate(change) { result ->
                    saving = false
                    if (result == DateResult.Saved) close() else failure = result
                }
            }
        }, Modifier.testTag("review-confirm"), !saving && failure != DateResult.TooLarge)
    })
}
