package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.EraChange

internal data class EraImpact(val event: TimelineEvent, val next: Stamp, val previousYear: Long?, val nextYear: Long?,
    val previousOrder: Int, val nextOrder: Int, val references: List<String>, val frozen: List<String>)

/** Compare actual absolute positions. A year-only entry is still year-only. Parent edits never
 * rebase an existing fork, even when a blank era ID refers to a different first era. */
internal fun EraChange.impact(book: ProjectLines?, articles: List<Article>, edges: List<Relation>,
    tables: List<CountryReigns>): List<EraImpact> {
    require(book == null || book.projectId == shown.projectId)
    val old = shown.chronological()
    val order = next.chronological().mapIndexed { index, event -> event.id to index }.toMap()
    val revised = next.events.associateBy { it.id }
    val links = mutableMapOf<String, MutableSet<String>>()
    fun add(id: String?, title: String) {
        if (id != null && title.isNotBlank()) links.getOrPut(id) { linkedSetOf() }.add(title)
    }
    for ((id, chapters) in ChapterTimeline(shown).byEvent(articles)) for (article in chapters) add(id, article.title)
    for (edge in edges.filter { it.projectId == shown.projectId }) {
        add(edge.startEventId, edge.type)
        add(edge.endEventId, edge.type)
        edge.phases.forEach { add(it.eventId, it.name) }
    }
    for (table in tables.filter { it.projectId == shown.projectId }) for (p in table.periods) add(p.sourceId, p.name)
    for (e in old) {
        add(e.duration?.endEventId, e.title)
        e.causeIds.forEach { add(it, e.title) }
    }
    val fixed = mutableMapOf<String, MutableList<String>>()
    if (book != null) {
        fun cite(focus: Focus?, title: String) { if (focus?.line == book.main.id) add(focus.event.id, title) }
        for (scene in book.studio.scenes) cite(scene.at, scene.title)
        for (room in book.studio.chats) cite(room.at, room.room.title)
        for (link in book.studio.links) { cite(link.from, link.caption); cite(link.to, link.caption) }
        for (lane in book.studio.lanes.filter { it.history == book.main.history }) lane.occurrenceIds.forEach { add(it, lane.label) }
        for (line in book.lines) {
            val base = line.base ?: continue
            if (base.cut.history != book.main.history || line.independent) continue
            for (id in base.past.events.map { it.id } + listOfNotNull(base.sourceId ?: base.cut.occurrenceId)) {
                fixed.getOrPut(id) { mutableListOf() }.add(line.id)
            }
        }
    }
    return old.mapIndexedNotNull { i, event ->
        val stamp = revised.getValue(event.id).stamp
        val j = order.getValue(event.id)
        val from = TimelineMath.absoluteYear(shown.eras, event.stamp)
        val to = TimelineMath.absoluteYear(next.eras, stamp)
        if (i == j && from == to && stamp == event.stamp) null
        else EraImpact(event, stamp, from, to, i + 1, j + 1, links[event.id].orEmpty().toList(),
            fixed[event.id].orEmpty().distinct())
    }
}
