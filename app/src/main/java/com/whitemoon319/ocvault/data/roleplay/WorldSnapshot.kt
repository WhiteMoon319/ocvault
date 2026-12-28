package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*

internal class WorldSnapshot(val index: WorldIndex, val at: SliceAnchor?) {
    private val axis = index.timeline
    private val clock = at?.let { SliceClock(axis, it) }
    private val events = axis.chronological().filter { it.id in index.events && !index.foreign(it) &&
        (clock == null || clock.includes(it.stamp, it.id)) }
    val entries = (if (clock == null) index.entries.values.toList() else projectWorlds(
        index.entries.values.filter { clock.active(it.founded, it.ended) }, events)).associateBy { it.id }
    private val active = index.cast.filterValues { clock == null || clock.active(it.birth, it.death) }
    private val chapters = ChapterTimeline(axis)
    private fun visible(id: String?): Boolean {
        if (clock == null) return true
        val a = index.articles[id] ?: return false
        val time = if (a.eventId != null) chapters.moment(a) else a.stamp
        return time != null && clock.includes(time, a.eventId)
    }
    val notes = index.valid.filter { n ->
        n.ownerId in entries && n.inTime(index.events, clock) &&
            (n.target != TargetKind.World || n.targetId in entries) &&
            (n.target != TargetKind.Oc || n.targetId in active) &&
            (n.target != TargetKind.Article || visible(n.targetId)) &&
            (n.sourceId == null || visible(n.sourceId)) &&
            (at == null || n.kind != NoteKind.Template)
    }
    val docs = (index.articles.values.filter { a -> a.linkedWorldIds.any(entries::containsKey) }.map { it.id } +
        notes.mapNotNull { it.sourceId } + notes.filter { it.target == TargetKind.Article }.mapNotNull { it.targetId })
        .distinct().filter(::visible).mapNotNull(index.articles::get)
    // A source citation or a start date alone is not permission to disclose an event.
    private val bound = notes.filter { it.confirmed && it.target == TargetKind.Event }.mapNotNull { it.targetId }.toSet()
    val explicit = events.filter { it.id in bound || it.overrides.keys.any(entries::containsKey) }
        .mapTo(hashSetOf()) { it.id }
    val localEvents = events.filter { it.id in explicit ||
        it.overrides.keys.none(index.shared::contains) && it.actorIds.none(index.shared::contains) }
    private val identities = notes.filter { it.confirmed && it.kind == NoteKind.Identity }.groupBy { it.targetId }
    val ambiguous = identities.filterValues { it.size > 1 }.keys
    private val base = active.values.map { oc ->
        if (oc.id !in index.shared) oc else oc.copy(fields = emptyList(), role = "", subtitle = "", tags = emptyList(),
            gallery = emptyList(), avatar = "", birth = null, death = null)
    }
    private val people = (if (at == null) base else TimelineMath.castThrough(base, localEvents)).associate { oc ->
        val identity = identities[oc.id]?.singleOrNull()
        oc.id to if (identity == null) oc else oc.copy(name = identity.label, role = identity.text)
    }
    val cast = (entries.values.flatMap { it.linkedOcIds } + notes.filter { it.target == TargetKind.Oc }
        .mapNotNull { it.targetId }).distinct().mapNotNull(people::get)
    private val references = docs.mapNotNull { it.eventId }.toSet() + notes.mapNotNull { it.eventId } +
        notes.filter { it.target == TargetKind.Event }.mapNotNull { it.targetId }
    private val visiblePeople = cast.mapTo(hashSetOf()) { it.id }
    val history = index.history.filter { e -> clock == null || clock.includes(e.stamp, e.id) &&
        (e.id in explicit || e.actorIds.any { it in visiblePeople && it !in index.shared } ||
            e.overrides.keys.any { it in visiblePeople && it !in index.shared } ||
            e.id in references) }
    val eventNames = history.associate { it.id to it.title.ifBlank { it.action } }
    val story = index.causes.filter { it.from in eventNames && it.to in eventNames }.groupBy({ it.to }, { it.from })
    val effects = history.flatMap { e -> e.causeIds.filter { it in eventNames && it !in story[e.id].orEmpty() }
        .map { it to e.id } }.groupBy({ it.first }, { it.second })
    val byId = notes.associateBy { it.id }
    val adjacent = notes.flatMap { n ->
        listOfNotNull(n.ownerId, n.targetId, n.eventId, n.sourceId).distinct().map { it to n }
    }.groupBy({ it.first }, { it.second })

    fun heading(n: WorldNote): String {
        val from = entries[n.ownerId]?.title.orEmpty().ifBlank { n.ownerId.take(8) }
        val to = when (n.target) {
            TargetKind.World -> entries[n.targetId]?.title
            TargetKind.Oc -> people[n.targetId]?.name
            TargetKind.Event -> eventNames[n.targetId]
            TargetKind.Article -> index.articles[n.targetId]?.title
            null -> return "$from · ${n.label}"
        }.orEmpty().ifBlank { n.targetId.orEmpty().take(8) }
        return when {
            n.mutual -> "$from ↔ $to · ${n.label}"
            n.reverse -> "$to → $from · ${n.label}"
            else -> "$from → $to · ${n.label}"
        }
    }

    fun changes(other: WorldSnapshot): List<Pair<String,String>> = buildList {
        for (id in entries.keys + other.entries.keys) {
            val a = entries[id]
            val b = other.entries[id]
            if (a == b) continue
            val rows = buildList {
                fun diff(name: String, x: String?, y: String?) {
                    if (x != y) add("$name  ${x ?: "∅"} → ${y ?: "∅"}")
                }
                diff("", a?.title, b?.title)
                diff("", a?.category, b?.category)
                diff("", a?.content, b?.content)
                val before = a?.sections.orEmpty().associateBy { it.id }
                val after = b?.sections.orEmpty().associateBy { it.id }
                for (key in before.keys + after.keys) diff((before[key] ?: after.getValue(key)).title,
                    before[key]?.body, after[key]?.body)
            }
            add((b ?: a)!!.title to rows.joinToString("\n"))
        }
        val beforePeople = cast.associateBy { it.id }
        val afterPeople = other.cast.associateBy { it.id }
        for (id in beforePeople.keys + afterPeople.keys) {
            val a = beforePeople[id]
            val b = afterPeople[id]
            fun describe(c: Oc?) = c?.let { listOf(it.name,it.role,it.subtitle).filter(String::isNotBlank).joinToString(" · ") } ?: "∅"
            if (describe(a) != describe(b)) add((b ?: a)!!.name to (describe(a) + " → " + describe(b)))
        }
        for (n in notes) if (n.id !in other.byId) add("− " + heading(n) to n.text)
        for (n in other.notes) if (n.id !in byId) add("+ " + other.heading(n) to n.text)
    }

    fun guide(): String = buildString {
        for (w in entries.values) {
            appendLine("## " + w.title + " · " + w.category)
            appendLine(w.describedText())
            for (n in adjacent[w.id].orEmpty()) if (n.ownerId == w.id && n.confirmed && n.kind != NoteKind.Template) {
                appendLine("- " + heading(n) + "  " + n.text)
                n.sourceId?.let { appendLine("  ↳ " + index.articles[it]?.title) }
            }
            appendLine()
        }
        for (e in history) if (e.id in index.eventIds || e.overrides.keys.any(index.ids::contains)) {
            appendLine("- " + TimelineMath.timelineStampLabel(axis.eras, e.stamp) + " · " + e.title + " " + e.action)
        }
    }
}
