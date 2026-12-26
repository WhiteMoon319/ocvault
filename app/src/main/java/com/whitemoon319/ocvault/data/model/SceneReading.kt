package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import com.whitemoon319.ocvault.data.roleplay.SliceClock

/** Author-side reference only. A missing scene anchor never falls back to the chapter date. */
internal data class SceneReading(
    val anchor: SliceAnchor, val participants: List<Oc>, val cast: Map<String, Oc>,
    val relations: List<Relation>, val events: List<TimelineEvent>,
) {
    val date get() = anchor.stamp
}

internal fun SceneIndex.reading(scene: ChapterScene, linked: List<String>, people: List<Oc>,
    relations: List<Relation>, before: Boolean = false): SceneReading? {
    val focus = event(scene.eventId) ?: return null
    val date = focus.stamp
    val index = BondIndex(axis)
    if (date.day == 0 || index.resolvedStamp(date) == null) return null
    val key = index.key(date) ?: return null
    val anchor = SliceAnchor(date, before, focus.id.takeIf { DayIndex(axis).groups(date) != null })
    val clock = SliceClock(axis, anchor)
    if (clock.cutoff == null) return null
    val history = axis.chronological().filter { clock.includes(it.stamp, it.id) }
    val cast = TimelineMath.castThrough(people.filter { it.projectId == axis.projectId }, history).associateBy { it.id }
    val ids = (listOfNotNull(scene.viewpointId) + focus.actorIds + linked).toSet()
    val bonds = relations.filter { it.projectId == axis.projectId && (it.fromId in ids || it.toId in ids) &&
        it.fromId in cast && it.toId in cast }.mapNotNull { index.history(it).at(clock) }
    val sameDay = history.filter { it.id != focus.id && index.key(it.stamp) == key && event(it.id) != null }
    return SceneReading(anchor, ids.mapNotNull { cast[it] }, cast, bonds, listOf(focus) + sameDay)
}
