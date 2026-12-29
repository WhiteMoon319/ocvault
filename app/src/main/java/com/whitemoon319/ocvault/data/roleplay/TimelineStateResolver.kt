package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.ProjectLine
import com.whitemoon319.ocvault.data.time.castAt
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** Old anchors keep whole-date semantics. A missing event must never widen a precise boundary. */
@kotlinx.serialization.Serializable
internal data class SliceAnchor(val stamp: Stamp, val before: Boolean = false, val eventId: String? = null)

// Validate the stored date without reprojecting an old session against a possibly edited timeline.
// Live casting must still resolve the complete event boundary in the current project.
internal fun SliceAnchor.validFrozenDate(era: Era) =
    (eventId == null || eventId.isNotBlank() && stamp.day > 0) &&
        SliceClock(listOf(era), copy(eventId = null)).cutoff != null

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

internal class SliceClock(private val eras: List<Era>, private val anchor: SliceAnchor,
    private val point: EventBoundary? = null) {
    constructor(axis: Timeline, anchor: SliceAnchor) : this(axis.eras, anchor,
        anchor.eventId?.let { DayIndex(axis).boundary(anchor.stamp, it, anchor.before) })

    // Bind an opening to the reviewed partition, even if reordering leaves the visible options unchanged.
    // Within a simultaneous group only membership matters. Do not persist other events in a session.
    fun orderDigest(): String? = point?.let { boundary ->
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(Json.encodeToString(anchor).toByteArray())
        val groups = boundary.groups.map { it.sorted() }
        digest.digest(Json.encodeToString(groups).toByteArray()).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
    }

    fun ageAt(person: Oc) = anchor.let {
        val birth = person.birth ?: return@let null
        val years = TimelineMath.ageYears(eras, birth, it.stamp) ?: return@let null
        val birthday = birth.month > 0 && birth.day > 0 &&
            birth.month == it.stamp.month && birth.day == it.stamp.day
        when {
            birthday && between -> null
            birthday && beforeDay && years > 0 -> years - 1
            else -> years
        }
    }

    val between get() = point?.between == true
    val beforeDay get() = point?.let { it.index == 0 } ?: anchor.before
    fun uncertain(date: Stamp?) = between && date != null && key(date) == cutoff

    fun key(stamp: Stamp): Long? {
        if (stamp.year == 0L || stamp.month !in 0..12 || stamp.day !in 0..31 ||
            (stamp.month == 0 && stamp.day != 0)) return null
        return TimelineMath.orderKey(eras, stamp)
    }

    val cutoff = if (anchor.eventId != null && point == null) null else key(anchor.stamp)
    fun includes(stamp: Stamp, eventId: String? = null): Boolean {
        val time = key(stamp) ?: return false
        val limit = cutoff ?: return false
        return time < limit || time == limit && (point?.has(eventId) ?: !anchor.before)
    }

    fun valid(from: Stamp?, until: Stamp?): Boolean {
        val start = from?.let { key(it) ?: return false }
        val end = until?.let { key(it) ?: return false }
        return start == null || end == null || start < end
    }

    fun active(from: Stamp?, until: Stamp?, source: String? = null) = cutoff != null && valid(from, until) &&
        (from == null || includes(from, source)) && !uncertain(until) && (until == null || !includes(until))
}

internal enum class SliceError { INVALID_TIME, BEFORE_BIRTH, DECEASED }

internal sealed interface SliceResult {
    data class Blocked(val reason: SliceError) : SliceResult
    data class Ready(val value: CharacterSlice) : SliceResult
}

internal fun CharacterArchive.resolve(anchor: SliceAnchor?, scopedCast: Map<String, Oc>? = null,
    clockAxis: Timeline = timeline): SliceResult {
    val eras = timeline.eras
    val clock = anchor?.let { SliceClock(clockAxis, it) }
    var missing = incomplete
    if (clock != null) {
        if (clock.cutoff == null || !clock.valid(subject.birth, subject.death))
            return SliceResult.Blocked(SliceError.INVALID_TIME)
        if (clock.uncertain(subject.birth) || clock.uncertain(subject.death)) return SliceResult.Blocked(SliceError.INVALID_TIME)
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
    // A scoped world has already been filtered in full-axis order. Sorting that subset again
    // can discard the day partition when some of the events belong to another world.
    val historyEvents = if (clockAxis === timeline && clock != null) timeline.chronological() else timeline.events
    val events = if (clock == null) emptyList() else historyEvents.filter {
        if (clock.key(it.stamp) == null) missing = true
        clock.includes(it.stamp, it.id)
    }
    val projected = scopedCast ?: TimelineMath.castThrough(cast.values.toList(), events)
        .associateBy { it.id }
    val oc = projected.getValue(subject.id)
    val bonds = BondIndex(eras, timeline.events, clockAxis)
    val links = relations.mapNotNull { raw ->
        val history = bonds.history(raw)
        if (history.issue != null) {
            missing = true
            return@mapNotNull null
        }
        val rel = if (anchor == null) {
            raw.takeIf { history.span.since == null && history.span.until == null }
        } else if (clock != null) history.at(clock) else null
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
            clock?.includes(a.stamp, a.eventId) == true
        }
    }.map { it.title }
    fun ageAt(person: Oc) = clock?.ageAt(person)
    // Use the same projected cast and the same inclusive/exclusive boundary for both people.
    val contacts = if (clock == null) emptyList() else projected.values.asSequence()
        .filter { it.projectId == project.id && it.id != oc.id && it.name.isNotBlank() &&
            clock.active(it.birth, it.death) }
        .map { Contact(it.id, it.name, ageAt(it)) }
        .sortedWith(compareBy(Contact::name, Contact::id)).toList()
    return SliceResult.Ready(CharacterSlice(oc.name, oc.role, oc.subtitle, oc.fields, ageAt(oc),
        links, places, history, titles, clock?.let { knownAt(it) }.orEmpty(), missing, contacts))
}

/** Actor names and ages for the author, after the whole group or after the whole day. */
internal fun DayIndex.eventCast(event: TimelineEvent, people: Map<String, Oc>, ordered: List<TimelineEvent>,
    line: ProjectLine? = null): Map<String, Oc> {
    val boundary = boundary(event.stamp, event.id, before = false)
    val anchor = SliceAnchor(event.stamp, eventId = event.id.takeIf { boundary != null })
    val clock = SliceClock(axis.eras, anchor, boundary)
    val cast = (event.actorIds + event.overrides.keys).distinct().mapNotNull { people[it] }.filter { it.projectId == axis.projectId }
    if (cast.isEmpty()) return emptyMap()
    val history = ordered.filter { clock.includes(it.stamp, it.id) }
    return (line?.castAt(cast, history) ?: TimelineMath.castThrough(cast, history)).associateBy { it.id }
}

internal fun DayIndex.actorLabels(event: TimelineEvent, people: Map<String, Oc>, ordered: List<TimelineEvent>): List<String> =
    actorLabels(event, eventCast(event, people, ordered))

internal fun DayIndex.actorLabels(event: TimelineEvent, cast: Map<String, Oc>): List<String> {
    val boundary = boundary(event.stamp, event.id, before = false)
    val anchor = SliceAnchor(event.stamp, eventId = event.id.takeIf { boundary != null })
    val clock = SliceClock(axis.eras, anchor, boundary)
    return event.actorIds.distinct().mapNotNull { cast[it] }.filter { it.name.isNotBlank() }.map { oc ->
        val age = clock.ageAt(oc)
        if (age == null) oc.name else "${oc.name}（$age）"
    }
}
