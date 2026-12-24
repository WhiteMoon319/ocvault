package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** One sync unit per project and world entry. Identical offline creations collide deliberately. */
internal fun reignsId(projectId: String, countryId: String): String {
    val key = "${projectId.length}:$projectId$countryId"
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    return "reigns-" + digest.take(24).joinToString("") { "%02x".format(it) }
}

@Serializable
internal data class CountryReigns(
    val projectId: String,
    val countryId: String,
    val id: String = reignsId(projectId, countryId),
    val periods: List<ReignPeriod> = emptyList(),
    val updatedAt: Long = 0,
) {
    fun validIdentity() = projectId.isNotBlank() && countryId.isNotBlank() &&
        id == reignsId(projectId, countryId) && periods.all { it.id.isNotBlank() && it.name.isNotBlank() } &&
        periods.distinctBy { it.id }.size == periods.size

    /** The predecessor and successor are always committed together. */
    fun replace(period: ReignPeriod, predecessor: String? = null): CountryReigns {
        val rows = periods.filterNot { it.id == period.id }.map {
            if (it.id == predecessor && !period.draft && !period.office && !it.office)
                it.copy(until = period.start) else it
        }
        return copy(periods = rows + period)
    }
}

/** An office has its own dates, independent of changes of era name. */
@Serializable
internal data class ReignPeriod(
    val name: String,
    val start: Stamp,
    val id: String = newId(),
    val until: Stamp? = null,
    val office: Boolean = false,
    val rulerId: String? = null,
    val sourceId: String? = null,
    val note: String = "",
    val draft: Boolean = false,
) {
    fun sourceChanged(events: Map<String, TimelineEvent>, eras: List<Era>): Boolean {
        if (sourceId == null) return false
        val event = events[sourceId] ?: return true
        val original = start.reignRange(eras) ?: return true
        return original != event.stamp.reignRange(eras)
    }
}

// An empty event era means the first era at selection time. Freeze its ID when copying a date.
internal fun Stamp.pinEra(eras: List<Era>): Stamp =
    if (eraId.isEmpty() && eras.isNotEmpty()) copy(eraId = eras.first().id) else this

/** Compare the project's existing 1..12 / 1..31 coordinates without assuming a Gregorian calendar. */
internal data class ReignDay(val year: Long, val month: Int, val day: Int) : Comparable<ReignDay> {
    override fun compareTo(other: ReignDay) = compareValuesBy(this, other, { it.year }, { it.month }, { it.day })

    fun inEra(era: Era): Stamp? = try {
        val relative = Math.addExact(Math.subtractExact(year, era.startAbsolute), 1L)
        Stamp(era.id, relative, month, day).takeIf { relative != 0L && TimelineMath.orderKey(listOf(era), it) != null }
    } catch (_: ArithmeticException) { null }
}

/** Half-open bounds. A partial event date spans every possible date at that precision. */
internal data class ReignRange(val from: ReignDay, val until: ReignDay) {
    fun overlaps(other: ReignRange) = from < other.until && other.from < until
    fun covers(other: ReignRange) = from <= other.from && other.until <= until
    fun intersect(other: ReignRange) = if (overlaps(other))
        ReignRange(maxOf(from, other.from), minOf(until, other.until)) else null
}

internal fun Stamp.reignRange(eras: List<Era>): ReignRange? {
    if (year == 0L || year !in -9007199254740991L..9007199254740991L || month !in 0..12 || day !in 0..31 || month == 0 && day != 0 ||
        TimelineMath.orderKey(eras, this) == null) return null
    val y = TimelineMath.absoluteYear(eras, this) ?: return null
    val start = ReignDay(y, month.coerceAtLeast(1), day.coerceAtLeast(1))
    val end = when {
        day in 1..30 -> ReignDay(y, month, day + 1)
        month in 1..11 -> ReignDay(y, month + 1, 1)
        else -> ReignDay(y + 1, 1, 1)
    }
    return ReignRange(start, end)
}

internal data class ReignMatch(val period: ReignPeriod, val number: Long, val certain: Boolean)

internal class ReignIndex(val table: CountryReigns, val eras: List<Era>) {
    private val ranges = table.periods.filterNot { it.draft }.mapNotNull { row ->
        val start = row.start.reignRange(eras)?.from ?: return@mapNotNull null
        val end = if (row.until == null) ReignDay(Long.MAX_VALUE, 1, 1)
            else row.until.reignRange(eras)?.from ?: return@mapNotNull null
        if (end <= start) null else row to ReignRange(start, end)
    }.sortedBy { it.second.from }
    private val names = ranges.filterNot { it.first.office }
    private val byId = ranges.associate { it.first.id to it.second }
    val invalid = table.periods.filterNot { it.draft || it.id in byId }
    val overlap = names.zipWithNext().any { (a, b) -> a.second.overlaps(b.second) }

    // A long reign can contain several shorter ones. Compare every intersecting pair,
    // not just neighbours, and never trade an old conflict for a new one.
    private fun conflictPairs() = buildSet {
        for (i in names.indices) {
            val (period, span) = names[i]
            for (j in i + 1 until names.size) {
                val (other, next) = names[j]
                if (next.from >= span.until) break
                add(minOf(period.id, other.id) to maxOf(period.id, other.id))
            }
        }
    }

    fun canSaveOver(previous: CountryReigns?): Boolean {
        if (!overlap) return true
        val old = previous?.let { ReignIndex(it, eras).conflictPairs() } ?: return false
        val next = conflictPairs()
        return next.size < old.size && old.containsAll(next)
    }
    fun range(row: ReignPeriod) = byId[row.id]

    fun lookup(stamp: Stamp): List<ReignMatch> {
        val query = stamp.reignRange(eras) ?: return emptyList()
        if (overlap) return emptyList()
        // Non-overlapping names have strictly increasing end boundaries.
        var lo = 0
        var hi = names.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (names[mid].second.until <= query.from) lo = mid + 1 else hi = mid
        }
        return buildList {
            for (i in lo until names.size) {
                val (row, span) = names[i]
                if (span.from >= query.until) break
                // Both years have already passed orderKey's checked multiplication by 10,000.
                add(ReignMatch(row, query.from.year - span.from.year + 1, span.covers(query)))
            }
        }
    }

    /** Intersect first. The caller may only insert a date when its entire precision fits. */
    fun reverse(row: ReignPeriod, number: Long): ReignRange? {
        if (number < 1 || overlap || row.office) return null
        val span = range(row) ?: return null
        val y = try { Math.addExact(span.from.year, number - 1) } catch (_: ArithmeticException) { return null }
        if (y !in Long.MIN_VALUE / 10000..Long.MAX_VALUE / 10000) return null
        return span.intersect(ReignRange(ReignDay(y, 1, 1), ReignDay(y + 1, 1, 1)))
    }
}
