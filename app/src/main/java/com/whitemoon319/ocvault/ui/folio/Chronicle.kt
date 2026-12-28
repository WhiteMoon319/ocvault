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
                    val labels = book.lines.map { it.label() }
                    val index = book.lines.indexOf(book.active)
                    val select: (Int) -> Unit = { i -> if (!state.busy && i != index) a.vm.projectLines.run(book) { it.select(book, book.lines[i].id) } }
                    if (labels.size <= 3) Tabs(labels, index, select) else {
                        val scroll = rememberScrollState()
                        val width = with(androidx.compose.ui.platform.LocalDensity.current) { 118.dp.roundToPx() }
                        LaunchedEffect(index) { scroll.scrollTo(index * width) }
                        Row(Modifier.horizontalScroll(scroll)) { Box(Modifier.width(118.dp * labels.size)) { Tabs(labels, index, select) } }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (book.active.base != null) tr(R.string.folio_active, fixed.size) else tr(R.string.folio_amount_events, main.events.size),
                            Modifier.weight(1f), muted, style = face.labelMedium)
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
    val other = book.active.takeIf { it.base != null } ?: book.lines.firstOrNull { it.base != null }
    val red = cinnabar
    val tint = bookInk
    val reduced = LocalReduceMotion.current
    val sweep = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) { if (reduced) sweep.snapTo(1f) else sweep.animateTo(1f, tween(420)) }
    Box(Modifier.fillMaxWidth().height(if (other != null) 109.dp else 74.dp).testTag("branch-map")) {
        Wash(R.drawable.wash_sky, Modifier.matchParentSize(), .12f)
        Canvas(Modifier.matchParentSize()) {
            val y = size.height * .32f
            val dy = size.height * .83f
            val start = size.width * .06f
            val end = size.width * .93f
            val count = main.events.size.coerceIn(1, 12)
            val split = ((other?.base?.past?.events?.size ?: 1).toFloat() / main.events.size.coerceAtLeast(1)).coerceIn(.15f, .60f)
            val x = start + (end-start)*split
            clipRect(right = size.width * sweep.value) {
                drawLine(red, Offset(start,y), Offset(end,y), 1.3.dp.toPx())
                for (i in 1..count) drawCircle(red, 2.6.dp.toPx(), Offset((if (i == 1 && other != null && count > 1) x else start + (end-start)*i/count),y))
                if (other != null) {
                    val curve = Path().apply {
                        moveTo(x,y); cubicTo(x + (end-x)*.25f,y, x + (end-x)*.26f,dy, x + (end-x)*.52f,dy); lineTo(end,dy)
                    }
                    drawPath(curve, tint, style = Stroke(1.8.dp.toPx()))
                    drawCircle(red, 5.dp.toPx(), Offset(x,y), style = Stroke(1.4.dp.toPx()))
                    drawCircle(tint, 4.dp.toPx(), Offset(end,dy))
                }
                drawCircle(if (book.active.base == null) red else tint, 9.dp.toPx(),
                    Offset(end, if (book.active.base == null) y else dy), style = Stroke(1.dp.toPx()))
            }
        }
        Text(other?.originTitle ?: main.events.firstOrNull()?.title.orEmpty(), Modifier.fillMaxWidth(.58f), style = face.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (other != null) Text(tr(if (other.base?.cut?.before == true) R.string.lines_before else R.string.folio_split), Modifier.align(Alignment.CenterStart).padding(top = 32.dp).fillMaxWidth(.37f),
            color = muted, style = face.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(book.main.label(), Modifier.align(Alignment.TopEnd).padding(end = 12.dp), color = red, style = face.bodySmall)
        if (other != null) Text(other.label(), Modifier.align(Alignment.CenterEnd).padding(top = 12.dp, end = 12.dp).fillMaxWidth(.42f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End, color = tint, style = face.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
