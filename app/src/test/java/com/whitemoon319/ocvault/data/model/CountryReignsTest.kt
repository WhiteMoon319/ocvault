package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CountryReignsTest {
    private val eras = listOf(Timeline.DEFAULT_ERA, Era("other", "北历", 625))
    private val before = ReignPeriod("景和", Stamp(year = 618), id = "a")
    private val after = ReignPeriod("承明", Stamp(year = 630, month = 7, day = 1), id = "b", sourceId = "new")
    private val north = ReignPeriod("永安", Stamp("other", 1), id = "c")
    private val table = CountryReigns("project_1", "country_1").replace(before).replace(after, before.id)
    private val south = ReignIndex(table, eras)
    private val other = ReignIndex(CountryReigns("project_1", "country_2").replace(north), eras)

    @Test fun treatyAndTransitionDatesDoNotChangeOriginalEvents() {
        val events = listOf(Stamp("",630,6,30), after.start, Stamp("",630,8,10), Stamp(year = 630), Stamp("",631,1,1))
            .mapIndexed { i, s -> TimelineEvent(id = "event$i", stamp = s) }
        // Match VaultRepo. Omitting defaults compares updatedAt with a fresh nowMs() on each pass.
        val codec = Json { encodeDefaults = true }
        val original = codec.encodeToString(events)
        fun read(index: ReignIndex) = events.map { e -> index.lookup(e.stamp).map { it.period.name + it.number } }
        assertEquals(listOf(listOf("景和13"), listOf("承明1"), listOf("承明1"), listOf("景和13", "承明1"), listOf("承明2")), read(south))
        assertEquals(listOf("永安6", "永安6", "永安6", "永安6", "永安7"), read(other).flatten())
        assertTrue(south.lookup(events[3].stamp).none { it.certain })
        assertTrue(other.lookup(events[3].stamp).single().certain)
        assertEquals(original, codec.encodeToString(events))
    }

    @Test fun reverseLookupIsClippedAndDoesNotInventDates() {
        val a = south.reverse(before, 13)!!
        assertEquals(ReignDay(630,7,1), a.until)
        assertNull(south.reverse(before, 14))
        val b = south.reverse(after, 1)!!
        assertEquals(a.until, b.from)
        assertFalse(b.covers(Stamp(year = 630).reignRange(eras)!!))
        assertTrue(b.covers(Stamp("other",6,8,10).reignRange(eras)!!))
        assertEquals(Stamp("other", 6, 7, 1), b.from.inEra(eras[1]))
        assertNull(south.reverse(after, Long.MAX_VALUE))
        assertNull(south.reverse(after, 0))
    }

    @Test fun partialMonthAndGapsRemainUncertain() {
        val p = after.copy(start = Stamp("", 630, 7, 16))
        val partial = ReignIndex(table.replace(p), eras)
        assertFalse(partial.lookup(Stamp("",630,7)).single().certain)
        assertTrue(partial.lookup(Stamp("",630,7,15)).isEmpty())
        assertTrue(partial.lookup(Stamp("",630,7,16)).single().certain)
        assertTrue(partial.lookup(Stamp("",617)).isEmpty())
    }

    @Test fun officesCanOverlapNamesButOfficialNamesCannotOverlapEachOther() {
        assertTrue(ReignIndex(table.replace(north), eras).overlap)
        val office = north.copy(office = true, rulerId = "ruler")
        val draft = north.copy(draft = true, id = "draft")
        val index = ReignIndex(table.replace(office).replace(draft), eras)
        assertFalse(index.overlap)
        assertNull(index.range(draft))
        assertTrue(index.range(office)!!.overlaps(index.range(after)!!))
        assertEquals(after, index.lookup(after.start).single().period)
    }

    @Test fun sourceMovesAndMissingErasAreVisibleWithoutMovingBoundaries() {
        val source = TimelineEvent(id = "new", stamp = after.start)
        assertFalse(after.sourceChanged(mapOf("new" to source), eras))
        assertTrue(after.sourceChanged(mapOf("new" to source.copy(stamp = Stamp(year = 631))), eras))
        assertTrue(after.sourceChanged(emptyMap(), eras))
        assertEquals(after.start, table.periods.first().until)
        assertTrue(south.lookup(Stamp("missing",630)).isEmpty())
        assertTrue(south.lookup(Stamp(year = Long.MAX_VALUE)).isEmpty())
        val missing = after.copy(until = Stamp("missing",700))
        val index = ReignIndex(table.replace(missing), eras)
        assertEquals(listOf(missing), index.invalid)
        assertTrue(index.lookup(after.start).isEmpty())
    }

    @Test fun copiedDefaultEraDoesNotFollowRemovalOfFirstEra() {
        val pinned = after.copy(start = after.start.pinEra(eras))
        val source = TimelineEvent(id = "new", stamp = after.start)
        assertFalse(pinned.sourceChanged(mapOf("new" to source), eras))
        assertTrue(pinned.sourceChanged(mapOf("new" to source), eras.drop(1)))
        assertTrue(ReignIndex(table.replace(pinned), eras.drop(1)).invalid.contains(pinned))
    }

    @Test fun overlappingTablesCanBeRepairedOneRecordAtATime() {
        val one = table.replace(north)
        val two = one.replace(north.copy(id = "second", start = Stamp(year = 627)))
        assertFalse(ReignIndex(one, eras).canSaveOver(table))
        assertFalse(ReignIndex(two, eras).canSaveOver(one))
        assertTrue(ReignIndex(one, eras).canSaveOver(two))
        assertTrue(ReignIndex(table, eras).canSaveOver(one))
    }

    @Test fun stableIdentityAndHomonyms() {
        assertEquals("reigns-e29488e262c20e1899175f9d6e84ae98af2b7fb602504c04", table.id)
        assertNotEquals(table.id, reignsId("other", table.countryId))
        assertNotEquals(reignsId("ab", "c"), reignsId("a", "bc"))
        assertFalse(table.copy(countryId = "changed").validIdentity())
        val repeated = after.copy(name = before.name)
        val index = ReignIndex(table.replace(repeated), eras)
        assertEquals(listOf("a", "b"), index.lookup(Stamp(year = 630)).map { it.period.id })
        assertEquals(630L, index.reverse(repeated, 1)!!.from.year)
        assertEquals(618L, index.reverse(before, 1)!!.from.year)
    }

    @Test fun nestedOverlapsCanBeRepairedWithoutIntroducingNewPairs() {
        fun row(name: String, start: Long, end: Long) = ReignPeriod(name, Stamp(year = start),
            id = name, until = Stamp(year = end))
        val nested = table.copy(periods = listOf(row("A",600,700), row("B",610,620), row("C",630,640)))
        val fewer = nested.replace(row("C",710,720))
        assertTrue(ReignIndex(fewer, eras).canSaveOver(nested))
        assertTrue(ReignIndex(nested.copy(periods = nested.periods.take(2)), eras).canSaveOver(nested))
        val different = nested.copy(periods = listOf(row("B",610,650), row("C",630,640)))
        assertFalse(ReignIndex(different, eras).canSaveOver(nested))
    }
}
