package com.whitemoon319.ocvault.data.model

/** An editor owns one source. Its initial fields stay fixed across debounce, undo and exit. */
internal class EventEdit private constructor(
    val expected: Timeline,
    val event: TimelineEvent,
    val target: String,
    val exact: Boolean,
    val unordered: Boolean,
    val simultaneous: Boolean,
    private val previous: Map<String, String>,
    private val displayed: Map<String, String>,
    private val original: Map<String, String>,
) {
    companion object {
        // No ID means a new date. Never use list order, a title or the last writer as an ID.
        fun open(axis: Timeline, target: String, day: Stamp, id: String?): EventEdit? {
            val key = BondIndex(axis).key(day) ?: return null
            val index = DayIndex(axis)
            val same = index.sameDay(day)
            val row = if (id == null) {
                if (index.records(day).isNotEmpty()) return null
                TimelineEvent(stamp = day)
            } else axis.events.singleOrNull { it.id == id }?.takeIf {
                id.isNotBlank() && it.stamp == day && axis.pendingEvents.none { p -> p.id == id }
            } ?: return null
            val boundary = index.boundary(day, row.id, before = false)
            // Unordered days have no event-time projection. Edit just this source against prior dates.
            val through = index.sorted().filter {
                val at = TimelineMath.orderKey(axis.eras, it.stamp)
                at != null && (at < key || at == key && (it.id == row.id || boundary?.has(it.id) == true))
            }
            fun fields(list: List<TimelineEvent>) = TimelineMath.overridesAt(axis.eras, list, day, target, chronological = true)
            return EventEdit(axis, row, target, boundary != null, boundary == null && same.size > (if (id == null) 0 else 1),
                boundary?.groups?.any { row.id in it && it.size > 1 } == true,
                fields(through.filterNot { it.id == row.id }), fields(through), row.overrides[target].orEmpty())
        }
    }

    fun project(base: Oc) = TimelineMath.applyOverrides(base, displayed)
    fun project(base: WorldEntry) = TimelineMath.applyOverrides(base, displayed)

    fun edit(base: Oc, draft: Oc): Timeline? {
        if (base.id != target || draft.id != target || base.projectId != expected.projectId || draft.projectId != base.projectId) return null
        return patch(TimelineMath.overlayDiff(base, previous, project(base)), TimelineMath.overlayDiff(base, previous, draft))
    }
    fun edit(base: WorldEntry, draft: WorldEntry): Timeline? {
        if (base.id != target || draft.id != target || base.projectId != expected.projectId || draft.projectId != base.projectId) return null
        return patch(TimelineMath.overlayDiff(base, previous, project(base)), TimelineMath.overlayDiff(base, previous, draft))
    }

    // Compare the same two projections against the same prior state. Even redundant or unknown
    // keys must survive an unrelated edit. Returning to the opening value restores its exact source.
    private fun patch(before: Map<String, String>, after: Map<String, String>): Timeline? {
        val fields = original.toMutableMap()
        for (key in before.keys + after.keys) if (before[key] != after[key]) {
            val value = after[key]
            if (value == null) fields.remove(key) else fields[key] = value
        }
        return write(fields)
    }

    fun clear() = write(emptyMap())

    private fun write(fields: Map<String, String>): Timeline? {
        val result = TimelineMath.replaceMoment(expected, target, event, fields)
        if (simultaneous && DayIndex(result).groups(event.stamp) == null) return null
        return result
    }

    /** Advance only the optimistic version and current row, keeping the original diff baseline. */
    fun submitted(next: Timeline) = EventEdit(next, next.events.singleOrNull { it.id == event.id } ?: event,
        target, exact || DayIndex(next).groups(event.stamp) != null, unordered, simultaneous, previous, displayed, original)
}
