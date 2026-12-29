package com.whitemoon319.ocvault.ui.folio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.LazyListScope
import com.whitemoon319.ocvault.ui.timeline.TimelineZoom
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.time.*
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable internal fun Chronicle(a: LeafActions, main: Timeline, state: LineState, zoom: TimelineZoom,
    events: List<TimelineEvent>, cut: Boolean, filtered: Boolean, create: () -> Unit,
    fromMain: ((TimelineEvent) -> Unit)?, options: @Composable () -> Unit, rows: LazyListScope.() -> Unit) {
    val book = state.book
    var compare by remember { mutableStateOf(false) }
    var pick by remember(book?.selected) { mutableStateOf(false) }
    if (pick && fromMain != null) OpaqueTheme {
        OcDialog(onDismissRequest = { pick = false },
            title = { Text(tr(R.string.trial_fork)) }, text = {
                Column {
                    Text(tr(R.string.folio_pick_main), color = muted, style = face.bodyMedium)
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        itemsIndexed(main.events, key = { _, e -> e.id }) { _, event ->
                            Passage(event.title, stampText(main.eras, event.stamp), { Mark(Glyph.Branch) }) {
                                pick = false
                                fromMain(event)
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton(tr(R.string.label_cancel), { pick = false }) })
    }
    if (compare && book != null) CompareDialog(book, main) { compare = false }
    val add = if (cut || book?.active?.base != null && !state.canWrite) null else R.string.folio_add_event
    Folio(a, 3, tr(R.string.folio_amount_events, events.size), add, create, zoom) {
        item { options() }
        if (book != null) item {
            RouteOverview(book,main,state.busy,select={ id ->
                if (!state.busy && id != book.selected) a.vm.projectLines.run(book) { it.select(book,id) }
            },compare={ compare=true })
            LineHeader(a.vm, state, book, main, inline = true)
            if (cut) {
                Small(tr(R.string.mt_cut_locked))
                StudioEntry(a.vm, Desk.Cut)
            }
            if (fromMain != null && main.events.isNotEmpty()) Link(tr(R.string.trial_fork), Glyph.Branch) { pick = true }
            Rule()
            Spacer(Modifier.height(14.dp))
        }
        if (events.isEmpty()) item {
            EmptyLeaf(Glyph.Time, tr(when {
                filtered -> R.string.mt_empty_lane
                cut -> R.string.mt_empty_cut
                else -> R.string.folio_none_history
            }))
        }
        rows()
    }
}
