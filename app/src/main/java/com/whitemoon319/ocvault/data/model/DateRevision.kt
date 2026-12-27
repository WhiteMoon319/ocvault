package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** Keep IDs, never chapter text, names, dialogue, prompts or an entire event snapshot. */
@Serializable
data class DateReference(val type: String, val id: String, val effect: String, val owner: String? = null)

@Serializable
data class DateRevision(
    val id: String, val eventId: String, val before: Stamp, val after: Stamp,
    val beforeStart: Long, val afterStart: Long, val changedAt: Long,
    val references: List<DateReference>, val removedOrders: List<DayOrder>, val undoneAt: Long? = null,
)

/** Include sync generations even when the rendered list of links would look the same. */
internal data class DateVersion(val rev: Int, val sequence: Long, val local: Long, val updated: Long)

internal val DateReview.allowed get() = !incomplete && impacts.none { it.effect == DateEffect.Blocked }

/** Both ordinals and era IDs matter. A renamed era is fine, a new epoch is not. */
private fun Timeline.epoch(day: Stamp) = eras.singleOrNull { it.id == day.eraId }?.startAbsolute

internal fun DateSources.previewUndo(id: String): DateReview? {
    val revision = axis.dateRevisions.singleOrNull { it.id == id } ?: return null
    val event = SceneIndex(axis).event(revision.eventId) ?: return null
    if (id.isBlank() || revision.undoneAt != null || event.stamp != revision.after ||
        axis.dateRevisions.lastOrNull { it.eventId == event.id && it.undoneAt == null } != revision ||
        revision.before.eraId.isBlank() || revision.after.eraId.isBlank() || revision.after.day == 0 ||
        axis.epoch(revision.before) != revision.beforeStart || axis.epoch(revision.after) != revision.afterStart) return null
    return reviewMove(event, revision.before, revision)
}

/** Only declarations for these two calendar days can be affected. Never remove a stale
 * claim filed elsewhere, or revive a partition whose members or constraints changed. */
internal fun Timeline.ordersForMove(days: DayIndex, from: Stamp, to: Stamp, undo: DateRevision?): List<DayOrder>? {
    val dates = BondIndex(eras, emptyList())
    val keys = setOf(dates.key(from) ?: return null, dates.key(to) ?: return null)
    val changed = days.filed(from) + days.filed(to)
    if (undo != null) {
        if (changed.isNotEmpty() || days.records(from).isNotEmpty() || days.records(to).isNotEmpty()) return null
        if (undo.removedOrders.any { dates.key(it.day) !in keys }) return null
        return dayOrders + undo.removedOrders
    }
    for (day in listOf(from, to)) {
        val filed = days.filed(day)
        if (days.records(day) != filed || filed.isNotEmpty() && days.groups(day) == null) return null
    }
    return dayOrders.filterNot { it in changed }
}

/** A confirmation is tied to one read and one report. Never apply a caller-supplied patch. */
internal class DateChange(val shown: DateSources, val report: DateReview) {
    fun apply(live: DateSources, now: Long = nowMs()): Timeline? {
        if (live != shown || live.incomplete || !report.allowed) return null
        val axis = live.axis
        val undo = report.undoId
        val checked = if (undo == null) live.previewDate(report.original.id, report.proposed) else live.previewUndo(undo)
        if (checked == null || checked != report || !checked.allowed) return null
        val original = checked.original
        val before = original.stamp.pinEra(axis.eras)
        val after = checked.proposed
        val history = if (undo == null) {
            val links = checked.impacts.map { DateReference(it.type.name, it.id, it.effect.name, it.owner) }.distinct()
            val removed = axis.dayOrders.filterNot { it in checked.orders }.map { it.copy(day = it.day.pinEra(axis.eras)) }
            axis.dateRevisions + DateRevision(newId(), original.id, before, after,
                axis.epoch(before) ?: return null, axis.epoch(after) ?: return null, now, links, removed)
        } else axis.dateRevisions.map { if (it.id == undo) it.copy(undoneAt = now) else it }
        return axis.copy(updatedAt = now, dayOrders = checked.orders, dateRevisions = history,
            events = axis.events.map { if (it.id == original.id) it.copy(stamp = after, updatedAt = now) else it })
    }
}

internal enum class DateResult { Saved, Stale, TooLarge, Storage }
