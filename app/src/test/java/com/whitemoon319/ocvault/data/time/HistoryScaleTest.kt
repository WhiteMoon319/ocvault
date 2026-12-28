package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlin.system.measureNanoTime
import org.junit.Assert.*
import org.junit.Test

/** Reproducible JVM workload. Timings are diagnostics, never a device performance assertion. */
class HistoryScaleTest {
    @Test fun tenTracksOneHundredRunsTenThousandEvents() {
        val pid = "scale_100"
        fun events(n: Int) = List(100) { i -> TimelineEvent("e_${n}_$i", Stamp(year = i + 1L), "纪事 $n · $i",
            actorIds = listOf("actor"), updatedAt = 0, overrides = mapOf("actor" to mapOf("role" to "职务 $n · $i"))) }
        val axis = Timeline(pid, events = events(0), updatedAt = 0)
        val live = HistoryFacts(listOf(Oc("actor", pid, "见证人", createdAt = 0, updatedAt = 0)),
            emptyList(), emptyList(), emptyList(), emptyList())
        var book = ProjectLines.initial(pid)
        for (track in 0 until 10) {
            if (track > 0) book = book.parallel(axis, "历史 $track")
            for (run in 0 until 10) {
                if (run > 0) {
                    val past = book.active.axis(axis).events
                    book = book.rewind(axis, past.first(), past.last(), true, emptyMap(), true, "终章")
                }
                val current = book.active
                if (current.base != null) {
                    val written = current.copy(base = current.base.copy(facts = live), added = events(track * 10 + run))
                    book = book.copy(lines = book.lines.dropLast(1) + written).checked(pid)
                }
            }
        }
        assertEquals(10, book.latest().size)
        assertEquals(100, book.lines.size)
        assertEquals(10000, book.lines.sumOf { it.axis(axis).events.size })
        val wire = TimeTrack.pack(book)
        val result: ProjectLines
        val reopen = measureNanoTime { result = wire.unpack(wire.id) }
        assertEquals(book.at(book.main.id), result)
        val selection = mutableListOf<Long>()
        val durations = result.lines.mapIndexed { i, line ->
            val selected: ProjectLines
            selection += measureNanoTime { selected = result.at(line.id) }
            val anchor = TimeAnchor(line.history, Stamp(year = 100))
            measureNanoTime {
                val snap = selected.resolveAt(axis, anchor, live)
                assertEquals(100, snap.events.size)
                assertEquals("职务 $i · 99", snap.facts.people.single().role)
            }
        }
        println("scale raw=${wire.size} base64=${wire.data.length} reopen_us=${reopen / 1000} " +
            "select_p95_us=${selection.sorted()[94] / 1000} resolve_p95_us=${durations.sorted()[94] / 1000}")
    }
}
