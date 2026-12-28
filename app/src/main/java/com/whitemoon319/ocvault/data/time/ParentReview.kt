package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*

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
    val sourceFacts = if (active == main) live else active.base?.facts
    return ForkBase(cut.copy(history = active.history), past, people, event.id, sourceFacts?.through(axis, cut))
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
    if (next.copy(sourceId = old.sourceId, past = next.past.copy(updatedAt = old.past.updatedAt)) == old &&
        event.title == line.originTitle) return null
    val before = old.past.events.associateBy { it.id }
    val after = next.past.events.associateBy { it.id }
    val removed = before.filterKeys { it !in after }.values.toList()
    val added = after.filterKeys { it !in before }.values.toList()
    val changed = before.values.mapNotNull { a -> after[a.id]?.takeIf { it != a }?.let { a to it } }
    val affected = (removed + changed.map { it.first }).mapTo(hashSetOf()) { it.id }
    val candidate = line.copy(base = next, originTitle = event.title)
    val safe = old.past.eras == next.past.eras && line.clips.none { c -> c.events.any { it.id in affected } } &&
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
