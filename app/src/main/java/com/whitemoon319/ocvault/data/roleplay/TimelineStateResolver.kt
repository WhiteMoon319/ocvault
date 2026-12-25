package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*

/** 之前排除同刻整组事件，包括该刻开始和结束的区间边界。 */
@kotlinx.serialization.Serializable
internal data class SliceAnchor(val stamp: Stamp, val before: Boolean = false)

internal data class Connection(
    val id: String, val name: String, val types: List<String>, val view: String,
    val peerId: String, val intensity: Int, val address: String = "",
)
@kotlinx.serialization.Serializable
internal data class Contact(val id: String, val name: String, val age: Int?)
internal data class Experience(val id: String, val stamp: Stamp, val title: String, val action: String, val eraName: String)
internal data class SettingAt(
    val id: String, val title: String, val category: String, val content: String,
    val sections: List<WorldSection> = emptyList(),
)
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
    val contacts: List<Contact>,
)

internal class SliceClock(private val eras: List<Era>, private val anchor: SliceAnchor) {
    fun key(stamp: Stamp): Long? {
        if (stamp.year == 0L || stamp.month !in 0..12 || stamp.day !in 0..31 ||
            (stamp.month == 0 && stamp.day != 0)) return null
        return TimelineMath.orderKey(eras, stamp)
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

internal fun CharacterArchive.resolve(anchor: SliceAnchor?, scopedCast: Map<String, Oc>? = null): SliceResult {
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
    val projected = scopedCast ?: TimelineMath.castAt(cast.values.toList(), timeline.copy(events = events), anchor?.stamp)
        .associateBy { it.id }
    val oc = projected.getValue(subject.id)
    val bonds = BondIndex(timeline)
    val links = relations.mapNotNull { raw ->
        val history = bonds.history(raw)
        if (history.issue != null) {
            missing = true
            return@mapNotNull null
        }
        val rel = if (anchor == null) {
            raw.takeIf { history.span.since == null && history.span.until == null }
        } else history.at(clock?.cutoff ?: return@mapNotNull null, anchor.before)
        if (rel == null) return@mapNotNull null
        val outgoing = rel.fromId == oc.id
        val other = projected[if (outgoing) rel.toId else rel.fromId] ?: return@mapNotNull null
        if (clock != null && other.birth?.let { !clock.includes(it) } == true) {
            missing = true
            return@mapNotNull null
        }
        Connection(rel.id, other.name, rel.typeList, if (outgoing) rel.fromView else rel.toView,
            other.id, rel.intensity.coerceIn(1, 5), if (outgoing) rel.fromAddress else rel.toAddress)
    }
    val places = projectWorlds(worlds.filter { active(it.founded, it.ended) }, events).map { w ->
        SettingAt(w.id, w.title, w.category, w.content, w.sections.filter { it.body.isNotBlank() })
    }
    val history = events.filter { oc.id in it.actorIds || oc.id in it.overrides }.map {
        Experience(it.id, it.stamp, it.title, if (oc.id in it.actorIds) it.action else "",
            requireNotNull(TimelineMath.eraOf(eras, it.stamp.eraId)).name)
    }
    val titles = articles.filter { a ->
        if (a.stamp == null) a.eventId == null && anchor == null else {
            if (clock != null && clock.key(a.stamp) == null) missing = true
            clock?.includes(a.stamp) == true
        }
    }.map { it.title }
    fun ageAt(person: Oc) = anchor?.let {
        val birth = person.birth ?: return@let null
        val years = TimelineMath.ageYears(eras, birth, it.stamp) ?: return@let null
        val birthday = birth.month > 0 && birth.day > 0 &&
            birth.month == it.stamp.month && birth.day == it.stamp.day
        if (it.before && birthday && years > 0) years - 1 else years
    }
    // Use the same projected cast and the same inclusive/exclusive boundary for both people.
    val contacts = if (clock == null) emptyList() else projected.values.asSequence()
        .filter { it.projectId == project.id && it.id != oc.id && it.name.isNotBlank() &&
            clock.active(it.birth, it.death) }
        .map { Contact(it.id, it.name, ageAt(it)) }
        .sortedWith(compareBy(Contact::name, Contact::id)).toList()
    return SliceResult.Ready(CharacterSlice(oc.name, oc.role, oc.subtitle, oc.fields, ageAt(oc),
        links, places, history, titles, anchor?.let(::knownAt).orEmpty(), missing, contacts))
}
