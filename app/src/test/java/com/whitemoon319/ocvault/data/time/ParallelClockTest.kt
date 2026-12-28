package com.whitemoon319.ocvault.data.time

import org.junit.Assert.*
import org.junit.Test

class ParallelClockTest {
    private val harbor = HistoryRef.main("p")
    private val mirror = harbor.copy(trackId = "mirror")
    private val tower = harbor.copy(trackId = "tower")

    @Test fun fogHarborIncludesEveryFrozenCheckpointAndResumesOnItsOwnClock() {
        val stopped = HistoryClock(listOf(0L, 1L, 1L, 1L, 2L).mapIndexed { i, tick -> ClockMark(i.toLong(), tick) })
        val clocks = ParallelClock("p", mapOf(
            harbor to HistoryClock(listOf(ClockMark(0, 0, true), ClockMark(4, 4))),
            mirror to HistoryClock(listOf(ClockMark(0, 0, true), ClockMark(4, 8))),
            tower to stopped,
        ))
        val table = listOf(listOf(0L, 0L, 0L), listOf(1L, 2L, 1L), listOf(2L, 4L, 1L),
            listOf(3L, 6L, 1L), listOf(4L, 8L, 2L))
        for (node in table.indices.reversed()) {
            val position = clocks.positions(node.toLong())
            assertEquals(table[node], listOf(position[harbor], position[mirror], position[tower]))
        }
        assertEquals(listOf(1L, 2L, 3L), stopped.checkpoints(1))
        assertNull(clocks.at(tower.copy(runId = "second"), 1))
        assertNull(clocks.at(harbor, -1))
        assertNull(clocks.at(mirror, 5))
    }

    @Test fun unknownOrFractionalPositionsDoNotBorrowNearbyDates() {
        val clock = HistoryClock(listOf(ClockMark(4, 6), ClockMark(0, 4, true), ClockMark(5, null), ClockMark(7, 7)))
        assertNull(clock.at(1))
        assertEquals(5L, clock.at(2))
        assertNull(clock.at(5))
        assertNull(clock.at(6))
        val unrelated = HistoryClock(listOf(ClockMark(0, 0), ClockMark(2, 2)))
        assertNull(unrelated.at(1))
    }

    @Test fun exactArithmeticSurvivesWideTicksAndStationarySegments() {
        val marks = listOf(ClockMark(Long.MIN_VALUE, Long.MIN_VALUE, true), ClockMark(Long.MAX_VALUE, Long.MAX_VALUE))
        val full = HistoryClock(marks)
        for (tick in listOf(Long.MIN_VALUE, -9L, 0L, 17L, Long.MAX_VALUE)) assertEquals(tick, full.at(tick))
        val paused = HistoryClock(listOf(ClockMark(-10, 7, true), ClockMark(10, 7)))
        assertEquals(7L, paused.at(0))
    }

    @Test fun ambiguousReversedAndForeignMappingsAreRejected() {
        fun invalid(vararg marks: ClockMark) = assertThrows(IllegalArgumentException::class.java) { HistoryClock(marks.toList()) }
        invalid(ClockMark(1, 1), ClockMark(1, 2))
        invalid(ClockMark(1, 1), ClockMark(2, null), ClockMark(3, 0))
        invalid(ClockMark(1, 1, true), ClockMark(2, null))
        invalid(ClockMark(1, 1, true))
        assertThrows(IllegalArgumentException::class.java) { ParallelClock("other", mapOf(harbor to HistoryClock(emptyList()))) }
    }

    @Test fun aPowerCutCountsOnceAcrossLanesAndSeparatelyInOtherHistories() {
        val city = StoryLane("城内", harbor, listOf("outage"))
        val sea = StoryLane("海上", harbor, listOf("outage", "rescue"))
        val far = StoryLane("远港", mirror, listOf("outage"))
        val visible = listOf(city, sea, far).occurrences("p")
        assertEquals(setOf(OccurrenceRef(harbor, "outage"), OccurrenceRef(harbor, "rescue"), OccurrenceRef(mirror, "outage")), visible)
        assertEquals(visible, listOf(far, sea).occurrences("p"))
        assertThrows(IllegalArgumentException::class.java) { listOf(city).occurrences("other") }
    }
}
