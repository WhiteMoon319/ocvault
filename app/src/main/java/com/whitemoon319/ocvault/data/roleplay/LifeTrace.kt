package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*

/** These rows are for the author. In particular, a source title never becomes a casting option. */
internal enum class TraceKind { Name, Role, Subtitle, Field, Bond, Learned, Forgotten, Office, Experience, Pending }
internal data class TraceRow(
    val kind: TraceKind, val label: String, val from: String?, val to: String?,
    val events: List<String>, val date: Stamp? = null, val noteId: String? = null,
    val relationId: String? = null, val countryId: String? = null, val termId: String? = null,
    val slot: String? = null, val disputed: Boolean = false,
)
internal data class LifeTrace(
    val rows: List<TraceRow>, val uncertain: Boolean, val stale: List<KnowledgeNote>,
    val left: CharacterSlice, val right: CharacterSlice,
)

internal fun CharacterArchive.compareMoments(first: SliceAnchor, last: SliceAnchor, tables: List<CountryReigns>): LifeTrace? {
    if (timeline.projectId != project.id || subject.projectId != project.id) return null
    val left = (resolve(first) as? SliceResult.Ready)?.value ?: return null
    val right = (resolve(last) as? SliceResult.Ready)?.value ?: return null
    val start = SliceClock(timeline, first)
    val end = SliceClock(timeline, last)
    val index = BondIndex(timeline)
    fun unresolved(date: Stamp?) = start.uncertain(date) || end.uncertain(date)
    val days = DayIndex(timeline)
    val atStart = days.disputes(subject.id, start::includes)
    val atEnd = days.disputes(subject.id, end::includes)
    val history = days.sorted()
    val across = history.filter { start.includes(it.stamp, it.id) != end.includes(it.stamp, it.id) }
    val rows = mutableListOf<TraceRow>()
    fun change(kind: TraceKind, key: String, a: String?, b: String?, label: String = "") {
        val disputed = atStart[key].orEmpty() + atEnd[key].orEmpty()
        if (a == b && disputed.isEmpty()) return
        val sources = across.filter { e -> e.overrides[subject.id]?.keys?.any {
            it == key || key == "f:" + it.removePrefix("-") && it.startsWith("-") ||
                it.startsWith("+") && key == "f:ov-" + it.drop(1)
        } == true }.map { it.id }
        rows += TraceRow(kind, label, a, b, (sources + disputed.map { it.id }).distinct(),
            slot = key, disputed = disputed.isNotEmpty())
    }
    change(TraceKind.Name, "name", left.name, right.name)
    change(TraceKind.Role, "role", left.role, right.role)
    change(TraceKind.Subtitle, "subtitle", left.subtitle, right.subtitle)
    val aFields = left.fields.associateBy { it.id }
    val bFields = right.fields.associateBy { it.id }
    for (id in aFields.keys + bFields.keys) change(TraceKind.Field, "f:$id", aFields[id]?.value, bFields[id]?.value,
        bFields[id]?.name ?: aFields[id]?.name.orEmpty())
    val aBonds = left.relations.associateBy { it.id }
    val bBonds = right.relations.associateBy { it.id }
    fun Connection.summary() = (types + address + view).filter { it.isNotBlank() }.joinToString(" · ")
    for (r in relations) {
        val a = aBonds[r.id]
        val b = bBonds[r.id]
        val historyOfBond = index.history(r)
        val times = listOfNotNull(r.since.takeIf { r.startEventId == null }, r.until.takeIf { r.endEventId == null }) +
            r.phases.mapNotNull { it.since }
        if (historyOfBond.issue != null || times.any(::unresolved)) {
            val peer = cast[if (r.fromId == subject.id) r.toId else r.fromId]
            rows += TraceRow(TraceKind.Pending, peer?.name.orEmpty(), null, null, emptyList(),
                times.firstOrNull(::unresolved), relationId = r.id)
            continue
        }
        if (a == b) continue
        val source = across.filter { e -> r.hasBoundary(e.id) || e.overrides[b?.peerId ?: a?.peerId]?.containsKey("name") == true }
        rows += TraceRow(TraceKind.Bond, b?.name ?: a?.name.orEmpty(), a?.let { it.name + " · " + it.summary() },
            b?.let { it.name + " · " + it.summary() }, source.map { it.id }, times.firstOrNull { start.includes(it) != end.includes(it) },
            relationId = r.id)
    }
    val aNotes = left.known.mapTo(hashSetOf()) { it.id }
    val bNotes = right.known.mapTo(hashSetOf()) { it.id }
    val notes = knowledge.filter { it.ocId == subject.id && it.projectId == project.id }
    val (valid, stale) = notes.partition { it.fact.validFor(timeline) }
    for (n in valid) {
        val fact = n.fact
        val uncertain = fact.until?.takeIf(::unresolved) ?: fact.from.takeIf {
            unresolved(it) && fact.startEvent(index) == null
        }
        if (uncertain != null) {
            rows += TraceRow(TraceKind.Pending, fact.text, null, null, listOfNotNull(fact.eventId), uncertain, n.id)
            continue
        }
        if ((n.id in aNotes) == (n.id in bNotes)) continue
        val gained = n.id in bNotes
        val at = fact.until?.takeIf { start.includes(it) != end.includes(it) } ?: fact.from
        rows += TraceRow(if (gained) TraceKind.Learned else TraceKind.Forgotten, "", fact.text.takeUnless { gained },
            fact.text.takeIf { gained }, listOfNotNull(fact.eventId), at, n.id)
    }
    for (table in tables.filter { it.projectId == project.id && it.validIdentity() }) {
        val country = worldData.singleOrNull { it.id == table.countryId && it.projectId == project.id } ?: continue
        for (term in table.periods.filter { !it.draft && it.rulerId == subject.id }) {
            val uncertain = listOfNotNull(term.start, term.until).firstOrNull(::unresolved)
            if (uncertain != null) {
                rows += TraceRow(TraceKind.Pending, country.title + " · " + term.name, null, null,
                    listOfNotNull(term.sourceId), uncertain, countryId = country.id, termId = term.id)
                continue
            }
            val a = start.active(term.start, term.until)
            val b = end.active(term.start, term.until)
            if (a != b) rows += TraceRow(TraceKind.Office, country.title, term.name.takeIf { a }, term.name.takeIf { b },
                listOfNotNull(term.sourceId), term.until?.takeIf { start.includes(it) != end.includes(it) } ?: term.start,
                countryId = country.id, termId = term.id)
        }
    }
    for (e in across) if (subject.id in e.actorIds || subject.id in e.overrides) {
        val included = end.includes(e.stamp, e.id)
        val text = e.title.ifBlank { e.action.ifBlank { "#" + e.id.take(8) } }
        rows += TraceRow(TraceKind.Experience, "", text.takeUnless { included }, text.takeIf { included }, listOf(e.id))
    }
    return LifeTrace(rows, start.between || end.between, stale, left, right)
}
