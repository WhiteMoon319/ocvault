package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString

private fun ForkBase.reviewStamp() = TimeTrack.hash(trialJson.encodeToString(copy(past=past.copy(updatedAt=0))).encodeToByteArray())

internal fun MainlineRead.Ready.matches(shown: Timeline) = axis == shown || version == null && shown.copy(updatedAt = 0) == axis

/** Freeze the visible parent, never its later events. Do not use mainline knowledge on a different run. */
internal fun ProjectLines.freezeParent(read: MainlineRead.Ready, event: TimelineEvent, before: Boolean, live: HistoryFacts? = null): ForkBase? {
    val axis = active.axis(read.axis)
    val cut = axis.cutAt(event, before) ?: return null
    val source = if (active == main && active.clips.isEmpty()) read
        else MainlineRead.Ready(axis, null, emptyList(), emptySet())
    val past = source.frozenPast(cut) ?: return null
    val people = if (source === read) {
        val actors = if (projectId == Treaty.project) (event.actorIds + Treaty.cast).distinct() else event.actorIds.distinct()
        actors.mapNotNull { id -> read.personAt(id, cut)?.let { id to it } }.toMap()
    } else if (active.base?.past?.events?.all { prior -> past.events.any { it.id == prior.id } } == true)
        active.base?.people.orEmpty() else emptyMap()
    val sourceFacts = if (active == main) live else active.localFacts()
    return ForkBase(cut.copy(history = active.history), past, people, event.id, sourceFacts?.through(axis, cut),
        active.freezeIdentities(past))
}

internal data class ParentReview(val original: ProjectLine, val next: ForkBase?, val title: String,
    val removed: List<TimelineEvent>, val added: List<TimelineEvent>, val changed: List<Pair<TimelineEvent, TimelineEvent>>,
    val safe: Boolean)

/** Only the original occurrence can refresh a cut. Older coarse cuts without a stable ID stay frozen. */
internal fun ProjectLines.reviewParent(read: MainlineRead.Ready, live: HistoryFacts? = null): ParentReview? {
    val line = active
    val old = line.base ?: return null
    if (line.independent || line.round != null) return null
    val parent = byHistory(old.cut.history)
    val axis = parent.axis(read.axis)
    val event = axis.events.singleOrNull { it.id == (old.sourceId ?: old.cut.occurrenceId) }
    val next = event?.let { at(parent.id).freezeParent(read, it, old.cut.before, live) }
    if (next == null) return ParentReview(line, null, line.originTitle, emptyList(), emptyList(), emptyList(), false)
    if (line.local.reviewedParent == next.reviewStamp()) return null
    if (next.copy(sourceId = old.sourceId, past = next.past.copy(updatedAt = old.past.updatedAt)) == old &&
        event.title == line.originTitle) return null
    val before = old.past.events.associateBy { it.id }
    val after = next.past.events.associateBy { it.id }
    val removed = before.filterKeys { it !in after }.values.toList()
    val added = after.filterKeys { it !in before }.values.toList()
    val changed = before.values.mapNotNull { a -> after[a.id]?.takeIf { it != a }?.let { a to it } }
    val affected = (removed + changed.map { it.first }).mapTo(hashSetOf()) { it.id }
    val candidate = line.copy(base = next, originTitle = event.title)
    val safe = line.local.replacements.keys.none { it in affected } && line.local.days == null &&
        old.past.eras == next.past.eras && line.clips.none { c -> c.events.any { it.id in affected } } &&
        line.added.none { it.id in after || it.causeIds.any(affected::contains) || it.duration?.endEventId in affected } &&
        studio.acts.none { it.at?.line == selected && it.at.event.id in affected } &&
        runCatching { candidate.added.forEach { candidate.withEvent(it, it) } }.isSuccess
    return ParentReview(line, next, event.title, removed, added, changed, safe)
}

internal fun ProjectLines.acceptParent(review: ParentReview): ProjectLines {
    require(review.original == active && review.safe)
    val next = active.copy(base = requireNotNull(review.next), originTitle = review.title)
    return copy(lines = lines.map { if (it.id == selected) next else it }).checked(projectId)
}

internal data class ParentField(val event: String, val key: String, val target: String? = null)
internal data class FieldReview(val field: ParentField, val base: String?, val child: String?, val parent: String?,
    val later: List<TimelineEvent>)

/** Decisions apply only to content, never to event identity, chronology or dependency edges. */
internal fun ParentReview.fields(): List<FieldReview> = buildList {
    for (event in added) add(FieldReview(ParentField(event.id,"add"),null,null,event.title,emptyList()))
    for (event in removed) add(FieldReview(ParentField(event.id,"remove"),event.title,
        original.local.replacements[event.id]?.title ?: event.title,null,original.added.filter { event.id in it.causeIds || event.id == it.duration?.endEventId }))
    for ((old,new) in changed) {
        if (old.copy(title=new.title,action=new.action,note=new.note,overrides=new.overrides,updatedAt=new.updatedAt) != new)
            add(FieldReview(ParentField(old.id,"structure"),old.title,old.title,new.title,emptyList()))
        val local = original.local.replacements[old.id] ?: old
        fun field(key: String, a: String?, b: String?, c: String?, target: String? = null) {
            if (a != c && b != c) add(FieldReview(ParentField(old.id,key,target),a,b,c,
                if (target == null) emptyList() else original.added.filter { it.overrides[target]?.containsKey(key) == true }))
        }
        field("title",old.title,local.title,new.title)
        field("action",old.action,local.action,new.action)
        field("note",old.note,local.note,new.note)
        for (id in old.overrides.keys + new.overrides.keys) {
            val a = old.overrides[id].orEmpty()
            val b = local.overrides[id].orEmpty()
            val c = new.overrides[id].orEmpty()
            for (key in a.keys + c.keys) field(key,a[key],b[key],c[key],id)
        }
    }
}

internal fun ProjectLines.decideParent(review: ParentReview, take: Set<ParentField>): ProjectLines {
    val next = requireNotNull(review.next)
    val old = requireNotNull(active.base)
    require(review.original == active && review.fields().map { it.field }.containsAll(take))
    require(old.past.eras == next.past.eras && old.cut.history == next.cut.history)
    val skip = review.added.filterNot { ParentField(it.id,"add") in take }.mapTo(hashSetOf()) { it.id }
    val retain = review.removed.filterNot { ParentField(it.id,"remove") in take }
    val held = review.changed.filter { (a,b) -> ParentField(a.id,"structure") !in take &&
        a.copy(title=b.title,action=b.action,note=b.note,overrides=b.overrides,updatedAt=b.updatedAt) != b }.associate { it.first.id to it.first }
    val rows = next.past.events.filterNot { it.id in skip }.map { held[it.id] ?: it } + retain
    val ids = rows.mapTo(hashSetOf()) { it.id }
    require(rows.all { e -> e.causeIds.all { it in ids } && e.duration?.endEventId?.let { it in ids } != false &&
        e.orderBounds?.afterId?.let { it in ids } != false && e.orderBounds?.beforeId?.let { it in ids } != false })
    val dates = (next.past.dayOrders + old.past.dayOrders).distinctBy { it.day }.mapNotNull { day ->
        val groups = day.groups.map { group -> group.filter { it in ids } }.filter { it.isNotEmpty() }
        if (groups.isEmpty()) null else day.copy(groups=groups)
    }
    val past = next.past.copy(events=rows,dayOrders=dates)
    val view = past.copy(events=past.chronological())
    require(view.events.size == rows.size && dates.all { DayIndex(view).groups(it.day) == it.groups })
    val boundary = if (old.cut.occurrenceId in held) old.cut else next.cut
    require(boundary.before || boundary.occurrenceId == null || boundary.occurrenceId in ids)
    val selectedBase = next.copy(cut=boundary,past=view)
    val overrides = active.local.replacements.toMutableMap()
    for (removed in review.removed) if (removed.id !in ids) overrides.remove(removed.id)
    for ((a,b) in review.changed) {
        val local = overrides[a.id] ?: a
        fun value(key: String, child: String, parent: String) = if (ParentField(a.id,key) in take) parent else child
        val values = local.overrides.toMutableMap()
        for (choice in take.filter { it.event == a.id }) {
            val target = choice.target ?: continue
            val map = values[target].orEmpty().toMutableMap()
            val incoming = b.overrides[target]?.get(choice.key)
            if (incoming == null) map.remove(choice.key) else map[choice.key] = incoming
            if (map.isEmpty()) values.remove(target) else values[target] = map
        }
        val source = held[a.id] ?: b
        val proposal = source.copy(title=value("title",local.title,b.title),action=value("action",local.action,b.action),
            note=value("note",local.note,b.note),overrides=values)
        val merged = if (proposal.copy(updatedAt=local.updatedAt)==local) local else proposal
        require(active.clips.none { it.events.any { e -> e.id == a.id && e != merged } })
        require(studio.acts.none { it.at?.line == selected && it.at.event.id == a.id && it.at.event != merged })
        if (merged == source) overrides.remove(a.id) else overrides[a.id] = merged
    }
    val line = active.copy(base=selectedBase,originTitle=review.title,local=active.local.copy(replacements=overrides,
        reviewedParent=next.reviewStamp()))
    val actual = line.raw(view)
    require(active.clips.all { actual.events.containsAll(it.events) })
    require(studio.acts.none { op -> listOfNotNull(op.at,op.arrival?.point).any { point ->
        point.line == selected && point.event in active.raw(old.past).events && point.event !in actual.events } })
    require(actual.pendingEvents.all { SceneIndex(actual).problem(it.order) == null })
    line.added.forEach { line.withEvent(it,it) }
    return copy(lines=lines.map { if (it.id == selected) line else it }).checked(projectId)
}
