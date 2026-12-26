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
    if (work != null) {
        if (work.eventIds.any { index.event(it) == null }) add(ManuscriptNotice(ManuscriptIssue.MissingEvent, work.title))
        if (work.ocIds.any { it !in cast }) add(ManuscriptNotice(ManuscriptIssue.MissingPerson, work.title))
    }
    for (plan in work?.plans.orEmpty()) {
        if (plan.eventId != null && index.event(plan.eventId) == null) add(ManuscriptNotice(ManuscriptIssue.MissingEvent, plan.title))
        if (plan.ocId != null && plan.ocId !in cast) add(ManuscriptNotice(ManuscriptIssue.MissingPerson, plan.title))
    }
    val bonds = BondIndex(axis)
    val histories = relations.filter { it.projectId == axis.projectId && it.fromId in cast && it.toId in cast }
        .map { bonds.history(it) }
    val addresses = mutableMapOf<Pair<String, String>, String>()
    for (a in chapters) {
        fun flag(issue: ManuscriptIssue, subject: String = a.title) { add(ManuscriptNotice(issue, subject, a.id)) }
        if (a.title.isBlank()) flag(ManuscriptIssue.Untitled, "#${rank.getValue(a.id) + 1}")
        if (a.body.isBlank()) flag(ManuscriptIssue.Empty)
        if (a.linkedOcIds.any { it !in cast }) flag(ManuscriptIssue.MissingPerson)
        if (a.linkedWorldIds.any { it !in worlds }) flag(ManuscriptIssue.MissingWorld)
        if (a.eventId != null && index.event(a.eventId) == null ||
            a.eventId == null && a.stamp != null && bonds.key(bonds.resolvedStamp(a.stamp)) == null) flag(ManuscriptIssue.MissingEvent)
        fun checkEvent(event: TimelineEvent?, pov: String?, title: String) {
            val date = event?.stamp ?: return
            val key = bonds.key(bonds.resolvedStamp(date))
            if (key == null || event.orderBounds?.let { index.problem(it, date) } != null) {
                flag(ManuscriptIssue.InvalidOrder, title)
                return
            }
            if (date.day == 0) return
            val people = (event.actorIds + a.linkedOcIds + listOfNotNull(pov)).toSet()
            fun address(from: String, to: String, name: String) {
                if (name.isBlank()) return
                val pair = from to to
                val last = addresses.put(pair, name)
                if (last != null && last != name) add(ManuscriptNotice(ManuscriptIssue.Address,
                    "$title · $last / $name", a.id, pair = pair))
            }
            for (history in histories) {
                if (history.base.fromId !in people || history.base.toId !in people) continue
                val r = history.at(key) ?: continue
                address(r.fromId, r.toId, r.fromAddress)
                address(r.toId, r.fromId, r.toAddress)
            }
        }
        checkEvent(index.event(a.eventId), null, a.title)
        for (card in a.scenes) {
            val title = listOf(a.title, card.title).filter { it.isNotBlank() }.joinToString(" › ")
            if (card.viewpointId != null && card.viewpointId !in cast) flag(ManuscriptIssue.MissingPerson, title)
            if (card.quote != null && quotes != null && card.quote !in quotes) flag(ManuscriptIssue.MissingQuote, title)
            if (card.eventId == null) continue
            val draft = index.draft(card.eventId)
            val event = index.event(card.eventId)
            when {
                draft != null -> flag(if (index.problem(draft.order) == null) ManuscriptIssue.Pending else ManuscriptIssue.InvalidOrder, title)
                event == null -> flag(ManuscriptIssue.MissingEvent, title)
                else -> checkEvent(event, card.viewpointId, title)
            }
        }
    }
}.distinct()
