package com.whitemoon319.ocvault.ui.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.LazyListScope
import com.whitemoon319.ocvault.ui.timeline.TimelineZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.ProjectLines
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import com.whitemoon319.ocvault.ui.time.*
import com.whitemoon319.ocvault.ui.timeline.stampText

@Composable internal fun Chronicle(a: LeafActions, main: Timeline, state: LineState, zoom: TimelineZoom,
    events: List<TimelineEvent>, cut: Boolean, create: () -> Unit,
    fromMain: ((TimelineEvent) -> Unit)?, options: @Composable () -> Unit, rows: LazyListScope.() -> Unit) {
    val book = state.book
    val line = book?.active
    val fixed = line?.base?.past?.events.orEmpty().mapTo(hashSetOf()) { it.id }
    var compare by remember { mutableStateOf(false) }
    var pick by remember(line?.id) { mutableStateOf(false) }
    if (pick && fromMain != null) OcDialog(onDismissRequest = { pick = false },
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
    if (compare && book != null) CompareDialog(book, main) { compare = false }
    Folio(a, 3, tr(R.string.folio_amount_events, events.size), if (cut) null else R.string.folio_add_event, create, zoom) {
        item { options() }
        if (book != null) item {
            Column(Modifier.panel().background(ink.copy(.032f)).padding(horizontal = 11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                    Text(tr(if (book.lines.size > 1) R.string.folio_forks else R.string.trial_title), Modifier.weight(1f), cinnabar, style = face.labelLarge)
                    Text(tr(R.string.folio_lines, book.lines.size), color = muted, style = face.bodySmall)
                }
                if (book.lines.size > 1) BranchMap(book, main)
                if (book.lines.size > 1) {
                    val visible = book.lines.filter { !it.local.archived || it.id == book.selected }
                    val labels = visible.map { it.label() }
                    val index = visible.indexOf(book.active)
                    val select: (Int) -> Unit = { i -> if (!state.busy && i != index) a.vm.projectLines.run(book) { it.select(book, visible[i].id) } }
                    if (labels.size <= 3) Tabs(labels, index, select) else {
                        val scroll = rememberScrollState()
                        val width = with(androidx.compose.ui.platform.LocalDensity.current) { 118.dp.roundToPx() }
                        LaunchedEffect(index) { scroll.scrollTo(index * width) }
                        Row(Modifier.horizontalScroll(scroll)) { Box(Modifier.width(118.dp * labels.size)) { Tabs(labels, index, select) } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val activeLine = book.active
                        val round = activeLine.round
                        val note = when {
                            activeLine.base != null && !activeLine.independent && round == null -> tr(R.string.folio_active, fixed.size)
                            round != null -> tr(R.string.mt_round, round.number) + " · " + tr(R.string.folio_amount_events, events.size)
                            else -> tr(R.string.folio_amount_events, events.size)
                        }
                        Text(note, Modifier.weight(1f), muted, style = face.labelMedium)
                        Link(tr(R.string.folio_compare), Glyph.Branch) { compare = true }
                    }
                }
            }
            LineHeader(a.vm, state, book, main, inline = true)
            if (fromMain != null && main.events.isNotEmpty()) Link(tr(R.string.trial_fork), Glyph.Branch) { pick = true }
            Rule()
            Spacer(Modifier.height(14.dp))
        }
        if (events.isEmpty()) item { EmptyLeaf(Glyph.Time, tr(R.string.folio_none_history)) }
        rows()
    }
}

@Composable private fun BranchMap(book: ProjectLines, main: Timeline) {
    Column(Modifier.fillMaxWidth().testTag("branch-map").padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (line in book.lines) {
            val active = line.id == book.selected
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(3.dp).height(32.dp).background(if (active) cinnabar else bookInk.copy(alpha = .35f)))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(line.kindLabel(), style = face.labelSmall, color = if (active) cinnabar else muted)
                        Text(line.label(), style = face.bodyMedium, color = bookInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (line.base != null) Text(line.origin(book), style = face.bodySmall, color = muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(tr(R.string.folio_amount_events, line.axis(main).events.size), style = face.labelSmall, color = muted)
            }
        }
    }
}
