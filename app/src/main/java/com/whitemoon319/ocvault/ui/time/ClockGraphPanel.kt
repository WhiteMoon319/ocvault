package com.whitemoon319.ocvault.ui.time

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.relation.GraphArea
import com.whitemoon319.ocvault.ui.relation.RelationExportState
import com.whitemoon319.ocvault.ui.text.tr

@Composable internal fun ClockGraphPanel(c: DeskContext, overview: ClockOverview, query: String) {
    val book = c.book
    val graph = remember(overview, book) { overview.graph(book) }
    val lines = book.lines.associate { it.id to it.label() }
    val types = mapOf(ClockEdgeKind.Control to tr(R.string.mt_controls), ClockEdgeKind.Cause to tr(R.string.mt_story_cause),
        ClockEdgeKind.Meeting to tr(R.string.mt_meet), ClockEdgeKind.Image to tr(R.string.mt_image),
        ClockEdgeKind.Participant to tr(R.string.mt_graph_actor))
    fun label(v: ClockVertex) = graph.labels.getValue(v) + " · " + lines.getValue(v.line)
    fun label(e: ClockEdge) = listOfNotNull(types[e.kind], e.label.takeIf { it.isNotBlank() }).joinToString(" · ")
    Small(tr(R.string.mt_graph_hint))
    val matches = remember(graph, query, lines, types) {
        graph.edges.filter { edge -> query.isEmpty() || listOf(label(edge.source), label(edge.target), label(edge))
            .any { it.contains(query, ignoreCase = true) } }
    }
    if (matches.isEmpty()) return Small(tr(R.string.mt_graph_empty))
    // Bound force layout work even when a large history has thousands of edges.
    var page by remember(matches) { mutableIntStateOf(0) }
    val size = 12
    val edges = matches.drop(page * size).take(size)
    if (matches.size > size) Actions {
        if (page > 0) TextButton("← ${page}", { page-- })
        Small("${page + 1} / ${(matches.size + size - 1) / size}")
        if ((page + 1) * size < matches.size) TextButton("${page + 2} →", { page++ })
    }
    key(graph, edges, page) {
        val keys = edges.flatMap { listOf(it.source, it.target) }.distinct()
        val ids = keys.withIndex().associate { it.value to "clock-${it.index}" }
        val cast = keys.map { v -> Oc(ids.getValue(v), book.projectId, graph.labels.getValue(v),
            role = lines.getValue(v.line), createdAt = 0, updatedAt = 0) }
        val links = edges.mapIndexed { i, edge -> Relation("edge-$i", book.projectId, ids.getValue(edge.source),
            ids.getValue(edge.target), type = label(edge), updatedAt = 0) }
        var selected by remember { mutableStateOf<String?>(null) }
        var positions by remember { mutableStateOf(emptyMap<String, List<Float>>()) }
        GraphArea(cast, links, selected, { selected = if (selected == it) null else it },
            { selected = it.first }, positions, { positions = it }, edges, exportState = remember { RelationExportState() },
            modifier = Modifier.fillMaxWidth().height(344.dp).testTag("clock-network"))
        fun locate(key: ClockVertex) {
            graph.at(key, overview)?.let { c.vm.projectLines.locate(book, it, c.leave) }
        }
        for (edge in edges) {
            if (selected != null && selected != ids[edge.source] && selected != ids[edge.target]) continue
            Small(label(edge))
            Actions {
                TextButton(label(edge.source), { locate(edge.source) })
                Small("→")
                TextButton(label(edge.target), { locate(edge.target) })
            }
        }
    }
}
