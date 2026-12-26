package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.ChapterScene
import com.whitemoon319.ocvault.data.model.EventOrder
import com.whitemoon319.ocvault.data.model.PendingEvent
import com.whitemoon319.ocvault.data.model.WorkClue
import com.whitemoon319.ocvault.data.model.newId

/** Only used after the author reviews the latest values and chooses to keep local edits.
 * Unedited fields follow the live entry. Nothing here writes a row or replaces an ID. */
private fun <T> reviewed(base: T, mine: T, live: T) = if (mine == base) live else mine

internal fun PendingEvent.review(base: PendingEvent, mine: PendingEvent) = copy(
    title = reviewed(base.title, mine.title, title),
    order = EventOrder(reviewed(base.order.afterId, mine.order.afterId, order.afterId),
        reviewed(base.order.beforeId, mine.order.beforeId, order.beforeId)),
)

internal fun ChapterScene.review(base: ChapterScene, mine: ChapterScene) = copy(
    title = reviewed(base.title, mine.title, title),
    place = reviewed(base.place, mine.place, place),
    viewpointId = reviewed(base.viewpointId, mine.viewpointId, viewpointId),
    eventId = reviewed(base.eventId, mine.eventId, eventId),
    note = reviewed(base.note, mine.note, note),
    quote = reviewed(base.quote, mine.quote, quote),
)

/** A competing edit to the same field can be kept as a separate card after review. */
internal fun ChapterScene.conflictsWith(base: ChapterScene, mine: ChapterScene): Boolean {
    fun <T> both(old: T, local: T, live: T) = old != local && old != live && local != live
    return both(base.title, mine.title, title) || both(base.place, mine.place, place) ||
        both(base.viewpointId, mine.viewpointId, viewpointId) || both(base.eventId, mine.eventId, eventId) ||
        both(base.note, mine.note, note) || both(base.quote, mine.quote, quote)
}

/** The scene form is separate from the article draft. Keep both when the local title
 * or prose and the remote edit are independent. Never choose between competing texts. */
internal fun Article.reviewChapter(base: Article, mine: Article): Article? {
    if (id != base.id || projectId != base.projectId ||
        mine.copy(body = base.body, title = base.title, updatedAt = base.updatedAt) != base) return null
    if (mine.body != base.body && body != base.body && mine.body != body ||
        mine.title != base.title && title != base.title && mine.title != title) return null
    return copy(title = reviewed(base.title, mine.title, title), body = reviewed(base.body, mine.body, body))
}

internal fun WorkClue.reviewLinks(base: WorkClue, mine: WorkClue): WorkClue {
    val setup = reviewed(base.setupId, mine.setupId, setupId)
    val payoff = reviewed(base.payoffId, mine.payoffId, payoffId)
    // The flag describes the pair of endpoints, never a different pairing.
    val reverse = when {
        setup == base.setupId && payoff == base.payoffId && setupId == base.setupId && payoffId == base.payoffId ->
            reviewed(base.intentionalReverse, mine.intentionalReverse, intentionalReverse)
        setup == mine.setupId && payoff == mine.payoffId -> mine.intentionalReverse
        setup == setupId && payoff == payoffId -> intentionalReverse
        else -> false
    }
    return copy(setupId = setup, payoffId = payoff, intentionalReverse = reverse)
}

/** Keep the in-progress card in an independent draft if both versions changed the body. */
internal fun Article.withSceneDraft(edit: Pair<ChapterScene?, ChapterScene>?, untitled: String): Article {
    val (original, mine) = edit ?: return this
    if (original == mine || original == null && mine == ChapterScene(id = mine.id)) return this
    val card = mine.copy(title = mine.title.ifBlank { original?.title ?: untitled })
    val next = if (original != null && scenes.singleOrNull { it.id == original.id } == original)
        scenes.map { if (it.id == original.id) card else it }
    else scenes + if (scenes.any { it.id == mine.id }) card.copy(id = newId()) else card
    return copy(scenes = next)
}
