package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*

internal enum class PinStatus { Unaligned, Unpinned, Changed, Ready }
internal data class ClockSlice(val line: String, val tick: Long?, val status: PinStatus,
    val pin: Focus? = null, val cast: Map<String, String> = emptyMap(), val places: List<String> = emptyList(),
    val bonds: List<String> = emptyList(), val events: List<Focus> = emptyList(),
    val relations: List<ClockEdge> = emptyList())
internal data class ClockOverview(val rows: List<ClockSlice>, val frame: CastFrame?, val links: List<Encounter>,
    val causes: List<Pair<Focus, Focus>> = emptyList())

/** An hour count has no calendar meaning. Only explicit event pins can supply an as-of snapshot.
 * Neither the search index nor the display model retains notes, dialogue or private knowledge. */
internal fun TimePacket.overview(main: Timeline, node: Int): ClockOverview {
    require(node in 0..book.studio.end)
    val records = source.map { it.entity() }
    val read = readMainline(Treaty.owner, book.projectId, records, emptySet()) as? MainlineRead.Ready ?: throw TrialConflict()
    if (!read.matches(main)) throw TrialConflict()
    val studio = book.studio
    val pins = studio.nodes.getOrNull(node - 1)?.events.orEmpty().associateBy { it.line }
    val live by lazy { HistoryFacts.read(main, records, emptySet()) }
    val reached = mutableSetOf<Focus>()
    val rows = book.lines.map { line ->
        val hours = studio.tick(line.id, node) ?: return@map ClockSlice(line.id, null, PinStatus.Unaligned)
        val pin = pins[line.id] ?: return@map ClockSlice(line.id, hours, PinStatus.Unpinned)
        val selected = book.at(line.id)
        val cut = selected.anchorAt(main, pin.event, false)
        if (cut == null || line.base != null && line.base.facts == null)
            return@map ClockSlice(line.id, hours, PinStatus.Changed)
        val local = selected.resolveAt(main, cut, if (line == book.main) live else null,node)
        val names = local.facts.people.associate { it.id to it.name }
        val events = local.events.map { Focus(line.id, it) }
        reached.addAll(events)
        ClockSlice(line.id, hours, PinStatus.Ready, pin, names, local.facts.worlds.map { it.title },
            local.facts.relations.map { bond ->
                listOf(names.getValue(bond.fromId), bond.typeList.joinToString(" / "), names.getValue(bond.toId)).joinToString(" · ")
            }, events, local.facts.relations.map { bond ->
                ClockEdge(ClockVertex(line.id, bond.fromId, true), ClockVertex(line.id, bond.toId, true),
                    ClockEdgeKind.Bond, bond.typeList.joinToString(" / "))
            })
    }
    val valid = book.staleActs(main).none { it.node <= node }
    return ClockOverview(rows, if (valid) studio.replay(book, node) else null,
        studio.links.filter { it.from in reached && it.to in reached && it.isCurrent(book,main) && it.image?.expires?.let { end -> Focus(it.to.line,end) !in reached } != false },
        studio.causes.filter { it.from in reached && it.to in reached && it.current(book, main) }.map { it.from to it.to })
}
