package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.*

@Composable internal fun OverviewPanel(c: DeskContext) {
    val b = c.book
    var node by remember(b.studio.end) { mutableIntStateOf(b.studio.end) }
    var query by remember { mutableStateOf("") }
    Small(tr(R.string.mt_overview_hint))
    Points(c.studio, node) { node = it }
    Input(query, tr(R.string.mt_slice_find), "overview-search") { query = it }
    key(b, c.main, c.live, c.relations, node) {
        var result by remember { mutableStateOf<ClockOverview?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            try {
                val packet = c.vm.projectLines.packet(b)
                result = withContext(Dispatchers.Default) { packet.overview(c.main, node) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
        if (failed) Small(tr(R.string.mt_slice_error))
        else result?.let { ClockResults(c, it, query.trim()) } ?: LinearProgressIndicator()
    }
}

@Composable private fun ClockResults(c: DeskContext, result: ClockOverview, query: String) {
    val b = c.book
    val frame = result.frame
    val names = mutableMapOf<HistoryRef, String>()
    for (line in b.lines) names[line.history] = line.label()
    val index = result.rows.associateBy { b.line(it.line).history }
    val unknown = tr(R.string.mt_not_set)
    fun identify(ref: BodyRef) = names[ref.history] + " · " + (index[ref.history]?.cast?.get(ref.id) ?: unknown)
    if (frame == null) Small(tr(R.string.mt_overview_missing))
    var graph by remember { mutableStateOf(false) }
    Pick(tr(R.string.mt_graph), graph, "clock-graph") { graph = !graph }
    if (graph) ClockGraphPanel(c, result, query)
    fun hit(value: String) = value.contains(query, ignoreCase = true)
    fun locate(focus: Focus) = c.vm.projectLines.locate(b, focus, c.leave)
    for (row in result.rows) key(row.line) {
        val line = b.line(row.line)
        HorizontalDivider()
        val title = line.label() + " · " + (row.tick?.let { tr(R.string.mt_hours, it) } ?: unknown)
        val pin = row.pin
        if (pin == null) {
            Small(title + when (row.status) {
                PinStatus.Changed -> " · " + tr(R.string.mt_changed)
                PinStatus.Unpinned -> " · " + tr(R.string.mt_overview_unpinned)
                else -> ""
            })
        } else {
            Section(title)
            TextButton(pin.event.title.ifBlank { tr(R.string.mt_jump) }, { locate(pin) })
            val details = buildList {
                for ((id, name) in row.cast) {
                    val body = BodyRef(line.history, id)
                    val suffix = if (frame == null) "" else {
                        val controller = frame[body].controller
                        val control = when {
                            controller == body.nativeMind -> ""
                            controller == null -> " · " + tr(R.string.mt_vacant)
                            else -> " · " + tr(R.string.mt_controls) + " " + identify(controller.origin)
                        }
                        val where = frame.location(body)
                        control + if (where == body.history) "" else " · " + tr(R.string.mt_location) + " " + names[where]
                    }
                    add(name + suffix)
                }
                addAll(row.places)
                addAll(row.bonds)
            }.filter(::hit)
            val events = row.events.asReversed().filter { it != pin && hit(it.event.title) }
            var limit by remember(query) { mutableIntStateOf(24) }
            for (detail in details.take(limit)) Small(detail)
            for (event in events.take((limit - details.size).coerceAtLeast(0))) TextButton(event.event.title, { locate(event) })
            if (details.size + events.size > limit) TextButton("+ ${minOf(24, details.size + events.size - limit)}", { limit += 24 })
        }
    }
    for (link in result.links) if (hit(link.caption)) {
        Section(link.caption)
        Actions {
            for (end in listOf(link.from, link.to)) TextButton(b.line(end.line).label() + " · " + end.event.title, { locate(end) })
        }
    }
}
