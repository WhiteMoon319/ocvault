package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import kotlinx.serialization.Serializable

/** Only the anchor and title are needed. Never copy prompts, messages or frozen personas into a preview. */
@Serializable
internal data class OpeningLink(
    val id: String, val projectId: String, val anchor: SliceAnchor,
    val title: String = "", val eventId: String? = null,
)

internal data class EvidenceLink(val id: String, val person: String, val event: String)
internal data class DateSources(
    val axis: Timeline,
    val works: List<StoryWork> = emptyList(),
    val chapters: List<Article> = emptyList(),
    val relations: List<Relation> = emptyList(),
    val reigns: List<CountryReigns> = emptyList(),
    val knowledge: List<EvidenceLink> = emptyList(),
    val worldNotes: List<WorldNote> = emptyList(),
    val openings: List<OpeningLink> = emptyList(),
    val incomplete: Boolean = false,
    val versions: Map<String, DateVersion> = emptyMap(),
)

internal enum class DateEffect { Blocked, Review, Follows, Fixed }
internal enum class LinkType {
    Order, Cause, DayGroups, Duration, Relation, Start, End, Phase, Dialogue,
    Chapter, Scene, Work, Plan, Override, Disputed, Knowledge, Office, Reign, WorldRule, Opening, SameDay,
}
internal data class DateImpact(
    val effect: DateEffect, val type: LinkType, val id: String, val title: String = "",
    val people: List<String> = emptyList(), val sourceEvent: String? = null, val owner: String? = null,
)
internal data class DateReview(
    val original: TimelineEvent, val proposed: Stamp, val impacts: List<DateImpact>, val incomplete: Boolean,
    val orders: List<DayOrder>, val undoId: String?,
)

/** The picker and preview accept exactly the same dates, including dates in a different era. */
internal fun Stamp.trialTarget(eras: List<Era>, original: Stamp): Stamp? {
    if (day == 0) return null
    val dates = BondIndex(eras, emptyList())
    val old = dates.resolvedStamp(original)?.reignRange(eras) ?: return null
    val next = dates.resolvedStamp(this) ?: return null
    val range = next.reignRange(eras) ?: return null
    return next.takeUnless { range == old }
}

/** Author-only trial. Use the same date resolvers as the editors. Do not persist the trial timeline. */
internal fun DateSources.previewDate(id: String, proposed: Stamp): DateReview? {
    val original = SceneIndex(axis).event(id) ?: return null
    val target = proposed.trialTarget(axis.eras, original.stamp) ?: return null
    return reviewMove(original, target, null)
}

/** An undo can restore a formerly imprecise date. Its checks use the restored partition. */
internal fun DateSources.reviewMove(original: TimelineEvent, target: Stamp, undo: DateRevision?): DateReview? {
    val id = original.id
    val pid = axis.projectId
    val prior = BondIndex(axis)
    val newRange = target.reignRange(axis.eras) ?: return null
    val oldRange = original.stamp.reignRange(axis.eras) ?: return null
    if (pid.isBlank() || newRange == oldRange) return null
    val days = DayIndex(axis)
    val orders = axis.ordersForMove(days, original.stamp, target, undo)
    val trial = axis.copy(events = axis.events.map { if (it.id == id) it.copy(stamp = target) else it },
        dayOrders = orders ?: axis.dayOrders)
    val scenes = SceneIndex(trial)
    val moved = scenes.event(id) ?: return null
    val bonds = BondIndex(trial)
    val periods = DurationIndex(trial)
    val result = mutableListOf<DateImpact>()
    val blocked = DateEffect.Blocked
    val review = DateEffect.Review
    val follows = DateEffect.Follows
    val fixed = DateEffect.Fixed
    fun event(effect: DateEffect, kind: LinkType, e: TimelineEvent) {
        result += DateImpact(effect, kind, e.id, e.title, sourceEvent = e.id)
    }
    fun bounds(owner: String, title: String, rule: EventOrder, date: Stamp?) {
        if (id != owner && rule.afterId != id && rule.beforeId != id) return
        val bad = rule.afterId == owner || rule.beforeId == owner || scenes.problem(rule, date) != null
        result += DateImpact(if (bad) blocked else review, LinkType.Order, owner, title,
            sourceEvent = owner.takeIf { scenes.event(it) != null })
    }
    fun cause(first: TimelineEvent, second: TimelineEvent, other: TimelineEvent) {
        val a = prior.resolvedStamp(first.stamp)?.reignRange(axis.eras)
        val b = prior.resolvedStamp(second.stamp)?.reignRange(axis.eras)
        val bad = first.id == second.id || a == null || b == null || a.from >= b.until
        event(if (bad) blocked else review, LinkType.Cause, other)
    }
    // Moving one member invalidates a stored partition. Never infer the new position from IDs.
    val group = days.rank(id)
    val oldDay = days.sameDay(original.stamp)
    val newDay = days.sameDay(target)
    val affectedDays = (oldDay + newDay).mapTo(mutableSetOf()) { it.id }
    // Losing the order can expose conflicting edits made by two *other* events. Compare
    // just these days, before later writes to the same field could hide the ambiguity.
    val trialDays = DayIndex(trial)
    fun checkWrites(day: Stamp) {
        val key = prior.key(day)
        fun conflicts(index: DayIndex) = index.disputedFields { stamp, _ -> prior.key(stamp) == key }
        val after = conflicts(trialDays)
        if (after.isEmpty()) return
        val before = conflicts(days)
        for ((person, fields) in after) if (!before[person].orEmpty().containsAll(fields)) {
            result += DateImpact(review, LinkType.Disputed, person, people = listOf(person))
        }
    }
    if (oldDay.size > 2 && group != null) checkWrites(original.stamp)
    if (newDay.isNotEmpty()) checkWrites(target)
    if (orders == null || undo?.removedOrders?.any { trialDays.groups(it.day) != it.groups } == true) {
        event(blocked, LinkType.DayGroups, original)
    } else if (orders != axis.dayOrders) {
        event(review, LinkType.DayGroups, original)
    }
    for (e in trial.events) {
        e.orderBounds?.let { bounds(e.id, e.title, it, e.stamp) }
        if (e.id == id) {
            for (source in e.causeIds.distinct()) {
                val earlier = scenes.event(source)
                if (earlier == null) result += DateImpact(blocked, LinkType.Cause, source)
                else cause(earlier, e, earlier)
            }
            for (key in e.overrides.keys) result += DateImpact(follows, LinkType.Override, key, people = listOf(key))
        } else {
            if (id in e.causeIds) cause(moved, e, e)
            if (prior.key(e.stamp) == prior.key(original.stamp)) {
                val rank = days.rank(e.id)
                val reversed = group != null && rank != null && (group < rank && newRange.from > oldRange.from ||
                    group > rank && newRange.from < oldRange.from)
                event(if (reversed) blocked else fixed, if (reversed) LinkType.Order else LinkType.SameDay, e)
            }
        }
        if (e.duration != null && (e.id == id || e.duration.endEventId == id)) {
            event(if (periods.period(e)?.issue != null) blocked else follows, LinkType.Duration, e)
        }
    }
    for (draft in trial.pendingEvents) bounds(draft.id, draft.title, draft.order, null)
    for (a in chapters.filter { it.projectId == pid }) {
        if (a.eventId == id) result += DateImpact(follows, LinkType.Chapter, a.id, a.title)
        else if (a.eventId == null && prior.key(a.stamp) == prior.key(original.stamp))
            result += DateImpact(fixed, LinkType.Chapter, a.id, a.title)
        for (s in a.scenes.filter { it.eventId == id })
            result += DateImpact(follows, LinkType.Scene, s.id, "${a.title} · ${s.title}", owner = a.id)
    }
    for (work in works) {
        if (id in work.eventIds) result += DateImpact(follows, LinkType.Work, work.id, work.title)
        for (plan in work.plans.filter { it.eventId == id })
            result += DateImpact(follows, LinkType.Plan, plan.id, "${work.title} · ${plan.title}", owner = work.id)
    }
    for (r in relations.filter { it.projectId == pid }) {
        val linked = r.hasBoundary(id)
        val pair = listOf(r.fromId, r.toId)
        if (linked || r.startEventId in affectedDays || r.endEventId in affectedDays ||
            r.phases.any { it.eventId in affectedDays }) {
            // A different bond can lose its same-day start/end order on the destination day.
            if (bonds.history(r).issue != null && (linked || prior.history(r).issue == null))
                result += DateImpact(blocked, LinkType.Relation, r.id, r.type, pair)
        }
        if (r.startEventId == id) result += DateImpact(follows, LinkType.Start, r.id, r.type, pair)
        if (r.endEventId == id) result += DateImpact(follows, LinkType.End, r.id, r.type, pair)
        for (phase in r.phases.filter { it.eventId == id })
            result += DateImpact(follows, LinkType.Phase, phase.id, phase.name, pair, owner = r.id)
        if (r.dialogueLinks.any { it.eventId == id })
            result += DateImpact(review, LinkType.Dialogue, r.id, r.type, pair)
    }
    for (table in reigns.filter { it.projectId == pid }) for (p in table.periods.filter { it.sourceId == id }) {
        result += DateImpact(review, if (p.office) LinkType.Office else LinkType.Reign, p.id, p.name, listOf(table.countryId), owner = table.id)
    }
    for (n in knowledge.filter { it.event == id })
        result += DateImpact(review, LinkType.Knowledge, n.id, people = listOf(n.person))
    for (n in worldNotes.filter { it.projectId == pid }) {
        if (n.eventId == id) {
            val end = bonds.key(n.until)
            val bad = n.until != null && (end == null || end <= checkNotNull(bonds.key(target)))
            result += DateImpact(if (bad) blocked else follows, LinkType.WorldRule, n.id, n.label)
        } else if (n.target == TargetKind.Event && n.targetId == id) {
            result += DateImpact(review, LinkType.WorldRule, n.id, n.label)
        }
    }
    for (chat in openings.filter { it.projectId == pid }) {
        if (chat.eventId == id || chat.anchor.eventId in affectedDays)
            result += DateImpact(fixed, LinkType.Opening, chat.id, chat.title)
    }
    // Missing identifiers cannot be recorded or synchronized as a reliable source.
    val missing = result.any { it.id.isBlank() || it.owner?.isBlank() == true }
    return DateReview(original, target, result.distinct().sortedBy { it.effect }, incomplete || missing, trial.dayOrders, undo?.id)
}
