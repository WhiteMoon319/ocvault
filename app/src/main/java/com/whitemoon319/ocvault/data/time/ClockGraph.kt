package com.whitemoon319.ocvault.data.time

/** Keep the author graph independent of biographies, private side notes and live profile images. */
internal enum class ClockEdgeKind { Bond, Control, Meeting, Image, Cause, Participant }
internal data class ClockVertex(val line: String, val key: String, val person: Boolean)
internal data class ClockEdge(val source: ClockVertex, val target: ClockVertex, val kind: ClockEdgeKind, val label: String = "")
internal data class ClockGraph(val labels: Map<ClockVertex, String>, val edges: List<ClockEdge>) {
    fun at(vertex: ClockVertex, overview: ClockOverview): Focus? {
        if (vertex !in labels) return null
        val row = overview.rows.singleOrNull { it.line == vertex.line } ?: return null
        return if (vertex.person) row.pin else row.events.singleOrNull { it.event.id == vertex.key }
    }
}

internal fun ClockOverview.graph(book: ProjectLines): ClockGraph {
    val names = linkedMapOf<ClockVertex, String>()
    val edges = linkedSetOf<ClockEdge>()
    val aligned = rows.filter { it.status == PinStatus.Ready && it.pin != null }
    val byHistory = book.lines.associate { it.history to it.id }
    val reached = aligned.flatMap { it.events }.associateBy { it.line to it.event.id }
    fun person(line: String, id: String) = ClockVertex(line, id, true)
    fun occurrence(focus: Focus): ClockVertex {
        val key = ClockVertex(focus.line, focus.event.id, false)
        if (key !in names) {
            names[key] = focus.event.title
            for (id in focus.event.actorIds.distinct()) {
                val actor = person(focus.line, id)
                if (actor in names) edges += ClockEdge(actor, key, ClockEdgeKind.Participant)
            }
        }
        return key
    }
    for (row in aligned) for ((id, name) in row.cast) names[person(row.line, id)] = name
    for (row in aligned) {
        for (edge in row.relations) if (edge.source in names && edge.target in names) edges += edge
        if (frame != null) for (id in row.cast.keys) {
            val body = BodyRef(book.line(row.line).history, id)
            val origin = frame[body].controller?.origin ?: continue
            if (origin == body) continue
            val controller = person(byHistory.getValue(origin.history), origin.id)
            if (controller in names) edges += ClockEdge(controller, person(row.line, id), ClockEdgeKind.Control)
        }
    }
    fun connect(from: Focus, to: Focus, kind: ClockEdgeKind, label: String = "") {
        if (reached[from.line to from.event.id] != from || reached[to.line to to.event.id] != to) return
        edges += ClockEdge(occurrence(from), occurrence(to), kind, label)
    }
    for (link in links) connect(link.from, link.to, if (link.projection) ClockEdgeKind.Image else ClockEdgeKind.Meeting, link.caption)
    for ((from, to) in causes) connect(from, to, ClockEdgeKind.Cause)
    val used = edges.flatMapTo(hashSetOf()) { listOf(it.source, it.target) }
    return ClockGraph(names.filterKeys { it in used }, edges.toList())
}
