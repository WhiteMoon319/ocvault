package com.whitemoon319.ocvault.data.time

import android.app.Instrumentation
import android.os.Bundle
import android.os.Debug
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.system.measureNanoTime

/** Measures a reopened Room store, a persisted cursor change and a resolved slice, excluding UI rendering. */
@RunWith(AndroidJUnit4::class)
class DeviceScaleTest {
    @Test fun tenTimelinesAndOneHundredRoundsInRoom() = runBlocking<Unit> {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val file = "scale-${newId()}.db"
        val pid = "ten_histories"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        fun events(n: Int) = List(100) { i -> TimelineEvent("e_${n}_$i", Stamp(year = i + 1L), "纪事 $n · $i",
            actorIds = listOf("actor"), updatedAt = 0, overrides = mapOf("actor" to mapOf("role" to "职务 $n · $i"))) }
        val axis = Timeline(pid, events = events(0), updatedAt = 1)
        var db = open()
        try {
            val repo = VaultRepo(db)
            repo.saveProject(Project(id = pid, name = "时钟"))
            repo.saveOc(Oc("actor", pid, "见证人"))
            repo.saveTimeline(axis)
            var store = ProjectLineStore(db, repo.uid)
            val initial = store.load(pid)
            val live = requireNotNull(store.facts(initial, axis))
            var book = initial
            repeat(10) { track ->
                if (track > 0) book = book.parallel(axis, "历史 $track")
                repeat(10) { run ->
                    if (run > 0) {
                        val past = book.active.axis(axis).events
                        book = book.rewind(axis, past.first(), past.last(), true, emptyMap(), true, "终章")
                    }
                    val current = book.active
                    if (current.base != null) book = book.copy(lines = book.lines.dropLast(1) +
                        current.copy(base = current.base.copy(facts = live), added = events(track * 10 + run)))
                }
            }
            val saved = store.enroll(store.applyChange(initial, axis, book))
            val wire = TimeTrack.pack(saved)
            db.close()
            db = open()
            store = ProjectLineStore(db, repo.uid)
            val load = measureNanoTime { book = store.load(pid) }
            check(book == saved)
            assertEquals(10, book.latest().size)
            assertEquals(100, book.lines.size)
            val times = mutableListOf<Long>()
            val slices = mutableListOf<Long>()
            book.lines.forEachIndexed { i, line ->
                times += measureNanoTime { book = store.select(book, line.id) }
                slices += measureNanoTime {
                    val result = book.resolveAt(axis, TimeAnchor(line.history, Stamp(year = 100)), live)
                    assertEquals(100, result.events.size)
                    assertEquals("职务 $i · 99", result.facts.people.single().role)
                }
            }
            val result = "scale raw=${wire.size} base64=${wire.data.length} open_us=${load/1000} " +
                "select_p95_us=${times.sorted()[94]/1000} slice_p95_us=${slices.sorted()[94]/1000} pss_kib=${Debug.getPss()}"
            runner.sendStatus(2, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$result\n") })
        } finally { db.close(); context.deleteDatabase(file) }
    }
}
