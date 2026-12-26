package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** Narrative order lives only in Article.scenes. An event may be shared across chapters. */
@Serializable
data class ChapterScene(
    val id: String = newId(), val title: String = "", val place: String = "",
    val viewpointId: String? = null, val eventId: String? = null, val note: String = "",
    val quote: DialogueSource? = null,
)

@Serializable
data class EventOrder(val afterId: String? = null, val beforeId: String? = null)

/** Reserve the eventual event ID now. No timestamp, actor, override or knowledge payload. */
@Serializable
data class PendingEvent(val id: String = newId(), val title: String = "", val order: EventOrder = EventOrder())

internal enum class OrderIssue { Missing, InvalidDate, NoGap, Outside }

/** Only an unambiguous ID resolves. The two sets must never silently shadow one another. */
internal class SceneIndex(val axis: Timeline) {
    private val events = axis.events.groupBy { it.id }
    private val pending = axis.pendingEvents.groupBy { it.id }
    fun event(id: String?) = events[id]?.singleOrNull()?.takeIf { id !in pending && it.id.isNotBlank() }
    fun draft(id: String?) = pending[id]?.singleOrNull()?.takeIf { id !in events && it.id.isNotBlank() }
    fun has(id: String) = event(id) != null || draft(id) != null

    /** Strictly after the last possible day and before the first possible day. No inferred same-day order. */
    fun problem(bounds: EventOrder, date: Stamp? = null): OrderIssue? {
        fun range(id: String?): ReignRange? {
            val stamp = event(id)?.stamp ?: return null
            val era = stamp.eraId.ifEmpty { axis.eras.firstOrNull()?.id ?: return null }
            if (era.isBlank() || axis.eras.count { it.id == era } != 1) return null
            return stamp.reignRange(axis.eras)
        }
        val lower = range(bounds.afterId)?.until
        val upper = range(bounds.beforeId)?.from
        if (bounds.afterId != null && lower == null || bounds.beforeId != null && upper == null) return OrderIssue.Missing
        if (lower != null && upper != null && lower >= upper) return OrderIssue.NoGap
        if (date == null) return null
        if (date.day == 0 || date.eraId.isBlank() || axis.eras.count { it.id == date.eraId } != 1)
            return OrderIssue.InvalidDate
        val chosen = date.reignRange(axis.eras) ?: return OrderIssue.InvalidDate
        if (lower != null && chosen.from < lower || upper != null && chosen.until > upper) return OrderIssue.Outside
        return null
    }
}

/** Reject newly broken constraints only. Existing damaged links must remain repairable. */
internal fun Timeline.invalidatedOrders(id: String, stamp: Stamp): List<String> {
    val original = events.singleOrNull { it.id == id } ?: return emptyList()
    if (stamp == original.stamp) return emptyList()
    val before = SceneIndex(this)
    val after = SceneIndex(copy(events = events.map { if (it.id == id) it.copy(stamp = stamp) else it }))
    fun broken(bounds: EventOrder, at: Stamp?) = (bounds.afterId == id || bounds.beforeId == id) &&
        before.problem(bounds, at) == null && after.problem(bounds, at) != null
    return buildList {
        for (e in events) if (e.id != id && e.orderBounds?.let { broken(it, e.stamp) } == true)
            add(e.title + " · #" + e.id.take(8))
        for (e in pendingEvents) if (broken(e.order, null)) add(e.title + " · #" + e.id.take(8))
    }
}

/** Save, remove or date one draft against the original preview. Promotion is a single timeline write. */
internal data class PendingEdit(
    val shown: Timeline, val original: PendingEvent?, val next: PendingEvent?, val date: Stamp? = null,
) {
    fun apply(live: Timeline, now: Long = nowMs()): Timeline? {
        if (live.projectId.isBlank() || live.copy(updatedAt = shown.updatedAt) != shown) return null
        val id = original?.id ?: next?.id ?: return null
        val index = SceneIndex(live)
        if (id.isBlank() || live.events.any { it.id == id } || (next != null && next.id != id)) return null
        if (original == null && live.pendingEvents.any { it.id == id } || index.draft(id) != original) return null
        if (next != null && (next.title.isBlank() || index.problem(next.order, date) != null)) return null
        if (date != null) {
            if (original == null || next != original) return null
            val event = TimelineEvent(id = id, title = original.title, stamp = date, updatedAt = now,
                orderBounds = original.order.takeUnless { it == EventOrder() })
            return live.copy(events = live.events + event, pendingEvents = live.pendingEvents - original, updatedAt = now)
        }
        val drafts = when {
            next == null -> live.pendingEvents.filterNot { it.id == id }
            original == null -> live.pendingEvents + next
            else -> live.pendingEvents.map { if (it.id == id) next else it }
        }
        return live.copy(pendingEvents = drafts, updatedAt = now)
    }
}

internal fun List<ChapterScene>.moveScene(id: String, target: Int): List<ChapterScene> {
    val index = indexOfFirst { it.id == id }
    if (index < 0 || target !in indices || index == target) return this
    return toMutableList().apply { add(target, removeAt(index)) }
}
