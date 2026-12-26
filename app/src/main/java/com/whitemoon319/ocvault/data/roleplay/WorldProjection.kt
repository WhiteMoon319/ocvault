package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.chronological
import com.whitemoon319.ocvault.data.model.WorldEntry

/** Project only the requested entries. A null anchor here means author baseline. */
internal fun Timeline.worldsAt(entries: List<WorldEntry>, anchor: SliceAnchor?): List<WorldEntry> {
    val own = entries.filter { it.projectId == projectId }
    if (anchor == null || own.isEmpty()) return own
    val clock = SliceClock(this, anchor)
    val active = own.filter { clock.active(it.founded, it.ended) }
    return projectWorlds(active, chronological().filter { clock.includes(it.stamp, it.id) })
}

/** Callers supply chronological events already bounded by their SliceClock. */
internal fun projectWorlds(entries: List<WorldEntry>, history: List<TimelineEvent>): List<WorldEntry> {
    if (entries.isEmpty()) return entries
    val targets = entries.associate { it.id to mutableMapOf<String, String>() }
    history.forEach { event ->
        event.overrides.forEach { (id, changes) -> targets[id]?.putAll(changes) }
    }
    return entries.map { TimelineMath.applyOverrides(it, targets.getValue(it.id)) }
}
