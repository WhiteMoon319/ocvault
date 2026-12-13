package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*

/** 之前排除同刻整组事件，包括该刻开始和结束的区间边界。 */
internal data class SliceAnchor(val stamp: Stamp, val before: Boolean = false)

internal data class Connection(val id: String, val name: String, val types: List<String>, val view: String)
internal data class Experience(val id: String, val stamp: Stamp, val title: String, val action: String)
internal data class SettingAt(val id: String, val title: String, val category: String, val content: String)
internal data class CharacterSlice(
    val name: String,
    val role: String,
    val subtitle: String,
    val fields: List<OcField>,
    val age: Int?,
    val relations: List<Connection>,
    val worlds: List<SettingAt>,
    val experiences: List<Experience>,
    val articleTitles: List<String>,
    val known: List<KnownFact>,
    val incomplete: Boolean,
)

internal class SliceClock(private val eras: List<Era>, private val anchor: SliceAnchor) {
    fun key(stamp: Stamp): Long? {
        if (stamp.year == 0L || stamp.month !in 0..12 || stamp.day !in 0..31 ||
            (stamp.month == 0 && stamp.day != 0)) return null
        val era = TimelineMath.eraOf(eras, stamp.eraId) ?: return null
        // Reject malformed imports that would wrap the existing ordering key.
        return try {
            val year = Math.addExact(era.startAbsolute, Math.subtractExact(stamp.year, 1L))
            Math.addExact(Math.multiplyExact(year, 10000L), stamp.month * 100L + stamp.day)
            TimelineMath.orderKey(eras, stamp)
        } catch (_: ArithmeticException) { null }
    }

    val cutoff = key(anchor.stamp)
    fun includes(stamp: Stamp): Boolean {
        val time = key(stamp) ?: return false
        val limit = cutoff ?: return false
        return time < limit || (!anchor.before && time == limit)
    }

    fun valid(from: Stamp?, until: Stamp?): Boolean {
        val start = from?.let { key(it) ?: return false }
        val end = until?.let { key(it) ?: return false }
        return start == null || end == null || start < end
    }

    fun active(from: Stamp?, until: Stamp?) = cutoff != null && valid(from, until) &&
        (from == null || includes(from)) && (until == null || !includes(until))
}

internal enum class SliceError { INVALID_TIME, BEFORE_BIRTH, DECEASED }

internal sealed interface SliceResult {
    data class Blocked(val reason: SliceError) : SliceResult
    data class Ready(val value: CharacterSlice) : SliceResult
}

internal fun CharacterArchive.resolve(anchor: SliceAnchor?): SliceResult {
    val eras = timeline.eras
    val clock = anchor?.let { SliceClock(eras, it) }
    var missing = incomplete
    if (clock != null) {
        if (clock.cutoff == null || !clock.valid(subject.birth, subject.death))
            return SliceResult.Blocked(SliceError.INVALID_TIME)
        if (subject.birth?.let { !clock.includes(it) } == true)
            return SliceResult.Blocked(SliceError.BEFORE_BIRTH)
        if (subject.death?.let(clock::includes) == true)
            return SliceResult.Blocked(SliceError.DECEASED)
    }
    fun active(start: Stamp?, end: Stamp?): Boolean {
        if (clock == null) return start == null && end == null
        if (!clock.valid(start, end)) missing = true
        return clock.active(start, end)
    }
    val events = if (clock == null) emptyList() else TimelineMath.sorted(eras, timeline.events.filter {
        if (clock.key(it.stamp) == null) missing = true
        clock.includes(it.stamp)
    })
    val projected = TimelineMath.castAt(cast.values.toList(), timeline.copy(events = events), anchor?.stamp)
        .associateBy { it.id }
    val oc = projected.getValue(subject.id)
    val links = relations.filter { active(it.since, it.until) }.mapNotNull { rel ->
        val outgoing = rel.fromId == oc.id
        val other = projected[if (outgoing) rel.toId else rel.fromId] ?: return@mapNotNull null
        if (clock != null && other.birth?.let { !clock.includes(it) } == true) {
            missing = true
            return@mapNotNull null
        }
        Connection(rel.id, other.name, rel.typeList, if (outgoing) rel.fromView else rel.toView)
    }
    val places = worlds.filter { active(it.founded, it.ended) }.map { base ->
        val w = if (anchor == null) base else TimelineMath.applyOverrides(base,
            TimelineMath.overridesAt(eras, events, anchor.stamp, base.id))
        SettingAt(w.id, w.title, w.category, w.content)
    }
    val history = events.filter { oc.id in it.actorIds || oc.id in it.overrides }.map {
        Experience(it.id, it.stamp, it.title, if (oc.id in it.actorIds) it.action else "")
    }
    val titles = articles.filter { a ->
        if (a.stamp == null) anchor == null else {
            if (clock != null && clock.key(a.stamp) == null) missing = true
            clock?.includes(a.stamp) == true
        }
    }.map { it.title }
    val age = anchor?.let {
        val birth = oc.birth ?: return@let null
        val years = TimelineMath.ageYears(eras, birth, it.stamp) ?: return@let null
        val birthday = birth.month > 0 && birth.day > 0 &&
            birth.month == it.stamp.month && birth.day == it.stamp.day
        if (it.before && birthday && years > 0) years - 1 else years
    }
    return SliceResult.Ready(CharacterSlice(oc.name, oc.role, oc.subtitle, oc.fields, age,
        links, places, history, titles, anchor?.let(::knownAt).orEmpty(), missing))
}
