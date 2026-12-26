package com.whitemoon319.ocvault.data.model

internal enum class ManuscriptIssue {
    Empty, Untitled, Unresolved, Early, MissingChapter, MissingEvent, MissingPerson, MissingWorld,
    Pending, InvalidOrder, MissingQuote, Address,
}

internal data class ManuscriptNotice(
    val issue: ManuscriptIssue, val subject: String, val chapter: String? = null,
    val clue: String? = null, val pair: Pair<String, String>? = null,
)

/** Receives the whole manuscript in directory order, never the currently visible search results. */
internal fun manuscriptCheck(work: StoryWork?, manuscript: List<Article>, axis: Timeline, cast: Set<String>,
    worlds: Set<String>, relations: List<Relation>, quotes: Set<DialogueSource>?): List<ManuscriptNotice> = buildList {
    val chapters = manuscript.filter { it.projectId == axis.projectId && it.workId == work?.id }
    val rank = chapters.mapIndexed { i, a -> a.id to i }.toMap()
    val index = SceneIndex(axis)
    for (clue in work?.clues.orEmpty()) {
        val a = rank[clue.setupId]
        val b = rank[clue.payoffId]
        val issue = when {
            clue.setupId != null && a == null || clue.payoffId != null && b == null -> ManuscriptIssue.MissingChapter
            a == null || b == null -> ManuscriptIssue.Unresolved
            b < a && !clue.intentionalReverse -> ManuscriptIssue.Early
            else -> continue
        }
        add(ManuscriptNotice(issue, clue.title, clue = clue.id))
    }
    val bonds = BondIndex(axis)
    fun dateKey(stamp: Stamp) = bonds.key(bonds.resolvedStamp(stamp))
    fun checkEvent(id: String, source: String, chapter: String? = null): TimelineEvent? {
        val event = index.event(id)
        val title = listOf(source, event?.title?.takeIf { it.isNotBlank() } ?: "#${id.take(8)}")
            .filter(String::isNotBlank).distinct().joinToString(" › ")
        fun flag(issue: ManuscriptIssue) { add(ManuscriptNotice(issue, title, chapter)) }
        if (event == null) {
            flag(ManuscriptIssue.MissingEvent)
            return null
        }
        if (event.actorIds.any { it !in cast }) flag(ManuscriptIssue.MissingPerson)
        if (dateKey(event.stamp) == null || event.orderBounds?.let { index.problem(it, event.stamp) } != null) {
            flag(ManuscriptIssue.InvalidOrder)
            return null
        }
        return event
    }
    if (work != null) {
        work.eventIds.forEach { checkEvent(it, work.title) }
        if (work.ocIds.any { it !in cast }) add(ManuscriptNotice(ManuscriptIssue.MissingPerson, work.title))
    }
    for (plan in work?.plans.orEmpty()) {
        plan.eventId?.let { checkEvent(it, plan.title) }
        if (plan.ocId != null && plan.ocId !in cast) add(ManuscriptNotice(ManuscriptIssue.MissingPerson, plan.title))
    }
    val histories = relations.asSequence()
        .filter { it.projectId == axis.projectId && it.fromId in cast && it.toId in cast }
        .filter { r ->
            fun valid(id: String?, date: Stamp?) = when {
                id != null -> index.event(id)?.stamp?.let(::dateKey) != null
                date != null -> dateKey(date) != null
                else -> true
            }
            valid(r.startEventId, r.since) && valid(r.endEventId, r.until) && r.phases.all { valid(it.eventId, it.since) }
        }.sortedBy { it.id }.map(bonds::history).toList()
    val previous = mutableMapOf<Pair<String, String>, Pair<Long, Set<String>>>()
    for (a in chapters) {
        fun flag(issue: ManuscriptIssue, subject: String = a.title) { add(ManuscriptNotice(issue, subject, a.id)) }
        if (a.title.isBlank()) flag(ManuscriptIssue.Untitled, "#${rank.getValue(a.id) + 1}")
        if (a.body.isBlank()) flag(ManuscriptIssue.Empty)
        if (a.linkedOcIds.any { it !in cast }) flag(ManuscriptIssue.MissingPerson)
        if (a.linkedWorldIds.any { it !in worlds }) flag(ManuscriptIssue.MissingWorld)
        fun addresses(date: Stamp, people: Set<String>, title: String) {
            if (date.day == 0) return
            val key = dateKey(date) ?: return
            // Multiple simultaneous relationships are legitimate. Compare the whole
            // directed set at each dated appearance in narrative order.
            val names = mutableMapOf<Pair<String, String>, MutableSet<String>>()
            fun collect(from: String, to: String, name: String) {
                if (name.isNotBlank()) names.getOrPut(from to to) { sortedSetOf() }.add(name.trim())
            }
            for (history in histories) {
                if (history.base.fromId !in people || history.base.toId !in people) continue
                val r = history.at(key) ?: continue
                collect(r.fromId, r.toId, r.fromAddress)
                collect(r.toId, r.fromId, r.toAddress)
            }
            for ((pair, current) in names) {
                val last = previous.put(pair, key to current) ?: continue
                if (last.first != key && last.second != current) {
                    val change = last.second.joinToString(" / ") + " → " + current.joinToString(" / ")
                    add(ManuscriptNotice(ManuscriptIssue.Address, "$title · $change", a.id, pair = pair))
                }
            }
        }
        fun checkAppearance(id: String, title: String, pov: String? = null) {
            val event = checkEvent(id, title, a.id) ?: return
            addresses(event.stamp, (event.actorIds + a.linkedOcIds + listOfNotNull(pov)).toSet(), title)
        }
        if (a.eventId != null) checkAppearance(a.eventId, a.title)
        else if (a.stamp != null) {
            if (dateKey(a.stamp) == null) flag(ManuscriptIssue.MissingEvent)
            else addresses(a.stamp, a.linkedOcIds.toSet(), a.title)
        }
        for (card in a.scenes) {
            val title = listOf(a.title, card.title).filter { it.isNotBlank() }.joinToString(" › ")
            if (card.viewpointId != null && card.viewpointId !in cast) flag(ManuscriptIssue.MissingPerson, title)
            if (card.quote != null && quotes != null && card.quote !in quotes) flag(ManuscriptIssue.MissingQuote, title)
            if (card.eventId == null) continue
            val draft = index.draft(card.eventId)
            if (draft == null) checkAppearance(card.eventId, title, card.viewpointId)
            else flag(if (index.problem(draft.order) == null) ManuscriptIssue.Pending else ManuscriptIssue.InvalidOrder, title)
        }
    }
}.distinct()
