package com.whitemoon319.ocvault.data.model

/** Author-side reference only. A missing scene anchor never falls back to the chapter date. */
internal data class SceneReading(
    val date: Stamp, val participants: List<Oc>, val cast: Map<String, Oc>,
    val relations: List<Relation>, val events: List<TimelineEvent>,
)

internal fun SceneIndex.reading(scene: ChapterScene, linked: List<String>, people: List<Oc>,
    relations: List<Relation>): SceneReading? {
    val focus = event(scene.eventId) ?: return null
    val date = focus.stamp
    val index = BondIndex(axis)
    if (date.day == 0 || index.resolvedStamp(date) == null) return null
    val key = index.key(date) ?: return null
    val cast = TimelineMath.castAt(people.filter { it.projectId == axis.projectId }, axis, date).associateBy { it.id }
    val ids = (listOfNotNull(scene.viewpointId) + focus.actorIds + linked).toSet()
    val bonds = relations.filter { it.projectId == axis.projectId && (it.fromId in ids || it.toId in ids) &&
        it.fromId in cast && it.toId in cast }.mapNotNull { index.history(it).at(key) }
    val sameDay = axis.events.filter { it.id != focus.id && index.key(it.stamp) == key && event(it.id) != null }
    return SceneReading(date, ids.mapNotNull { cast[it] }, cast, bonds, listOf(focus) + sameDay)
}
