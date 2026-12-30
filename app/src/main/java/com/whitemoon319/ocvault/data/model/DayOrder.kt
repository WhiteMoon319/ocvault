package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/** A complete partition of one calendar day. Members of the same group have no relative order. */
@Serializable
data class DayOrder(val day: Stamp, val groups: List<List<String>>)

internal data class EventBoundary(val key: Long, val groups: List<List<String>>, val index: Int) {
    val included = groups.take(index).flatten().toSet()
    val between get() = index in 1 until groups.size
    fun has(id: String?) = if (id == null) index == groups.size else id in included
}

/** Resolve against the full project timeline, never against a filtered list of participants. */
internal class DayIndex(val axis: Timeline) {
    private val dates = BondIndex(axis.eras, axis.events)
    private val byId = axis.events.groupBy { it.id }
    private val pending = axis.pendingEvents.mapTo(hashSetOf()) { it.id }
    private val days = axis.events.groupBy { dates.key(it.stamp) }
    private val orders = axis.dayOrders.groupBy { dates.key(it.day) }
    private val claims = axis.dayOrders.flatMap { order -> order.groups.flatten().map { it to order } }.groupBy({ it.first }, { it.second })
    private fun eligible(e: TimelineEvent) = e.id.isNotBlank() && e.id !in pending && byId[e.id]?.size == 1 &&
        e.stamp.day != 0 && dates.resolvedStamp(e.stamp) != null && dates.key(e.stamp) != null
    fun event(id: String?) = byId[id]?.singleOrNull()?.takeIf(::eligible)
    fun sameDay(day: Stamp): List<TimelineEvent> = dates.key(day)?.let { days[it] }.orEmpty().sortedBy { it.id }
    // Only declarations filed under this day may be removed, even after an event moved.
    fun filed(day: Stamp): List<DayOrder> = dates.key(day)?.let { orders[it].orEmpty() }
        ?: axis.dayOrders.filter { it.day == day }
    fun records(day: Stamp): List<DayOrder> {
        val key = dates.key(day) ?: return emptyList()
        return (orders[key].orEmpty() + days[key].orEmpty().flatMap { claims[it.id].orEmpty() }).distinct()
    }

    fun valid(day: Stamp, groups: List<List<String>>): Boolean {
        val key = dates.key(day) ?: return false
        val rows = days[key] ?: return false
        if (day.day == 0 || dates.resolvedStamp(day) == null || groups.isEmpty() || groups.any { it.isEmpty() } ||
            rows.any { !eligible(it) }) return false
        val ids = groups.flatten()
        if (ids.size != rows.size || ids.toSet() != rows.mapTo(hashSetOf()) { it.id }) return false
        val rank = groups.flatMapIndexed { i, group -> group.map { it to i } }.toMap()
        for ((i, group) in groups.withIndex()) {
            val written = mutableMapOf<Pair<String, String>, Pair<String, String>>()
            for (id in group) {
                val row = byId.getValue(id).single()
                for (cause in row.causeIds) {
                    val sameDayRank = rank[cause]
                    if (sameDayRank != null) {
                        if (sameDayRank >= i) return false
                    } else {
                        val previous = byId[cause]?.singleOrNull() ?: return false
                        if (cause in pending || (dates.key(previous.stamp) ?: return false) >= key) return false
                    }
                }
                for ((target, fields) in row.overrides) for ((field, value) in fields) {
                    // Edits and deletions to the same custom field cannot be ordered by ID.
                    val slot = target to field.orderSlot()
                    val change = field to value
                    if (written.put(slot, change)?.let { it != change } == true) return false
                }
            }
        }
        return true
    }

    private val confirmed by lazy {
        orders.mapNotNull { (key, records) ->
            val order = records.singleOrNull() ?: return@mapNotNull null
            if (key == null || order.groups.flatten().any { claims[it]?.size != 1 } || !valid(order.day, order.groups)) null
            else key to order.groups
        }.toMap()
    }
    fun groups(day: Stamp): List<List<String>>? {
        val key = dates.key(day) ?: return null
        if (day.day == 0 || dates.resolvedStamp(day) == null) return null
        confirmed[key]?.let { return it }
        val only = days[key]?.singleOrNull() ?: return null
        if (!eligible(only) || key in orders || only.id in claims) return null
        return listOf(listOf(only.id))
    }
    fun boundary(day: Stamp, id: String, before: Boolean): EventBoundary? {
        val key = dates.key(day) ?: return null
        val groups = groups(day) ?: return null
        val position = groups.indexOfFirst { id in it }
        if (position < 0) return null
        return EventBoundary(key, groups, position + if (before) 0 else 1)
    }
    private val ranks by lazy {
        confirmed.values.flatMap { order -> order.flatMapIndexed { i, group -> group.map { it to i } } }.toMap()
    }
    fun rank(id: String?) = id?.let { ranks[it] }
    // A whole-day display can retain legacy ordering. A roleplay selection must not rely on
    // one of two different writes to a slot when neither was confirmed to be last.
    fun disputedFields(included: (Stamp, String) -> Boolean): Map<String, Set<String>> {
        val uncertain = mutableMapOf<String, MutableSet<String>>()
        val last = mutableMapOf<Pair<String, String>, Pair<Long, Pair<String, String>>>()
        for (event in sorted()) {
            if (event.overrides.isEmpty() || !included(event.stamp, event.id)) continue
            val key = dates.key(event.stamp) ?: continue
            for ((target, changes) in event.overrides) for ((field, value) in changes) {
                val slot = field.orderSlot()
                val write = field to value
                val previous = last.put(target to slot, key to write)
                if (previous?.first != key || rank(event.id) != null) uncertain[target]?.remove(slot)
                else if (previous.second != write) uncertain.getOrPut(target) { mutableSetOf() }.add(slot)
            }
        }
        return uncertain.filterValues { it.isNotEmpty() }
    }

    /** Latest unresolved writes only, with their sources for author-side review. */
    fun disputes(target: String, included: (Stamp, String) -> Boolean): Map<String, List<TimelineEvent>> {
        val slots = disputedFields(included)[target].orEmpty()
        if (slots.isEmpty()) return emptyMap()
        val rows = sorted().filter { target in it.overrides && included(it.stamp, it.id) }
        return slots.associateWith { slot ->
            val writes = rows.filter { e -> e.overrides.getValue(target).keys.any { it.orderSlot() == slot } }
            val day = writes.lastOrNull()?.stamp
            writes.filter { dates.key(it.stamp) == dates.key(day) }
        }
    }

    /** All events on this axis. Display-only filters must not change the history of an event. */
    val orderedEvents by lazy { sorted() }

    fun sorted(): List<TimelineEvent> {
        if (axis.dayOrders.isEmpty()) return TimelineMath.sorted(axis.eras, axis.events)
        return axis.events.sortedWith(compareBy({ TimelineMath.orderKey(axis.eras, it.stamp) ?: Long.MAX_VALUE },
            { ranks[it.id] ?: 0 }, { it.id }))
    }
    fun preview(day: Stamp, groups: List<List<String>>?): Timeline? {
        if (dates.key(day) == null || day.day == 0 || dates.resolvedStamp(day) == null) return null
        if (groups != null && !valid(day, groups)) return null
        val replaced = records(day).toSet()
        // Resolving a stale cross-day claim requires checking both days, outside a single-day preview.
        if (replaced.any { dates.key(it.day) != dates.key(day) }) return null
        val next = axis.dayOrders.filterNot { it in replaced } + listOfNotNull(groups?.let { DayOrder(day.pinEra(axis.eras), it) })
        return axis.copy(dayOrders = next)
    }
}

private fun String.orderSlot() = when {
    startsWith("-") -> "f:" + drop(1)
    startsWith("+") -> "f:ov-" + drop(1)
    else -> this
}

internal fun Timeline.chronological() = if (dayOrders.isEmpty()) TimelineMath.sorted(eras, events) else DayIndex(this).sorted()

/** A null partition explicitly removes the reviewed declaration. Never infer an edit from event order. */
internal class DayOrderChange(val shown: Timeline, val day: Stamp, groups: List<List<String>>?) {
    val groups = groups?.map { it.toList() }

    fun apply(live: Timeline): Timeline? {
        if (live.projectId.isBlank() || live != shown) return null
        val index = DayIndex(live)
        val previous = index.filed(day)
        if (groups == null) {
            if (previous.isEmpty()) return null
            return live.copy(dayOrders = live.dayOrders.filterNot { it in previous })
        }
        if (index.sameDay(day).size < 2 || previous.singleOrNull()?.groups == groups) return null
        return index.preview(day, groups)
    }
}

internal enum class OrderResult { Saved, Stale, Conflict, Storage }

/** Report the original dates so the author can review them before a move or an era merge.
 * These edits keep the declarations in their original list order, even when dates change. */
internal fun Timeline.invalidatedDays(next: Timeline): List<Stamp> {
    if (dayOrders.isEmpty()) return emptyList()
    val before = DayIndex(this)
    val after = DayIndex(next)
    return dayOrders.mapIndexedNotNull { index, old ->
        val moved = next.dayOrders.getOrNull(index)
        old.day.takeIf { before.groups(old.day) == old.groups &&
            (moved == null || after.groups(moved.day) != moved.groups) }
    }.distinct()
}
