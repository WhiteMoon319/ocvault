package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DateRevisionSyncTest {
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("meet", ten, "会盟", updatedAt = 1)
    private val base = Timeline("p", updatedAt = 1, events = listOf(meet, meet.copy(id = "letter")),
        dayOrders = listOf(DayOrder(ten, listOf(listOf("letter"), listOf("meet")))))
    private val data = DateSources(base)
    private fun move(day: Int) = DateChange(data, data.previewDate("meet", ten.copy(day = day))!!).apply(data, 42)!!
    private val codec = Json { encodeDefaults = true }

    @Test fun revisionsMoveWithTheWholeTimelineIncludingLegacyOmissionAndUndo() {
        val moved = move(12)
        val old = Json.encodeToString(base)
        assertFalse(old.contains("dateRevisions"))
        assertTrue(codec.decodeFromString<Timeline>(old).dateRevisions.isEmpty())
        val received = DateSources(moved)
        val undo = DateChange(received, received.previewUndo(moved.dateRevisions.single().id)!!).apply(received, 43)!!
        val local = Json.encodeToString(moved)
        for (other in listOf(old, Json.encodeToString(move(13)), Json.encodeToString(undo),
            Json.encodeToString(moved.copy(dateRevisions = emptyList())))) {
            val server = codec.decodeFromString<Timeline>(other)
            val keys = ConflictMerge.choices(local, other).map { it.key }
            assertEquals(listOf("/eras"), keys.filterNot { it == "/updatedAt" })
            assertEquals(moved.copy(updatedAt = server.updatedAt),
                codec.decodeFromString<Timeline>(ConflictMerge.merge(local, other, setOf("/eras"))))
            assertEquals(server, codec.decodeFromString<Timeline>(ConflictMerge.merge(local, other, emptySet())))
        }
    }

    @Test fun replayBeforeTheFirstRevisionPreservesNestedArraysAndNumericMapKeys() {
        val a = move(12)
        val more = a.dateRevisions.single().copy(id = "more", removedOrders = listOf(
            DayOrder(ten, listOf(listOf("one", "two"), listOf("three"))), DayOrder(ten.copy(day = 12), listOf(listOf("x")))))
        val b = a.copy(dateRevisions = a.dateRevisions + more, dayOrders = base.dayOrders,
            events = a.events.map { it.copy(overrides = mapOf("0" to mapOf("1" to "甲"))) })
        val empty = base.copy(dayOrders = emptyList())
        for (start in listOf(Json.encodeToString(empty), codec.encodeToString(empty), codec.encodeToString(base), codec.encodeToString(a))) {
            var state = PayloadDelta.flat(start)
            for (next in listOf(a, b, empty, base, b)) {
                val target = codec.encodeToString(next)
                state = PayloadDelta.apply(state, PayloadDelta.diff(state, PayloadDelta.flat(target)))
                val replayed = PayloadDelta.rebuild(start, state)
                assertEquals(Json.parseToJsonElement(target), Json.parseToJsonElement(replayed))
                assertEquals(next, codec.decodeFromString<Timeline>(replayed))
            }
        }
    }

    @Test fun davConcurrentDateChangesConflictAndOtherDeviceCanUndoAReopenedRecord() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val one = memoryDav(files)
        val two = memoryDav(files)
        fun op(t: Timeline, rev: Int) = ItemEntity("local", "timeline-p", Kind.Timeline.wire,
            rev = rev, payload = codec.encodeToString(t)).toSyncOp(codec.encodeToString(base))
        assertEquals("ok", one.push("A", listOf(op(base, 0))).results.single().status)
        two.pull(0, 100)
        two.confirmPull()
        val first = move(12)
        assertNull(op(first, 1).basePayload)
        assertEquals("ok", one.push("A", listOf(op(first, 1))).results.single().status)
        assertEquals("conflict", two.push("B", listOf(op(move(14), 1))).results.single().status)
        val row = two.pull(1, 100).changes.single()
        two.confirmPull()
        val second = DateSources(codec.decodeFromString<Timeline>(row.payload.toString()))
        assertEquals(first, second.axis)
        val restored = DateChange(second, second.previewUndo(first.dateRevisions.single().id)!!).apply(second, 43)!!
        assertEquals("ok", two.push("B", listOf(op(restored, row.rev))).results.single().status)
        val fresh = memoryDav(files)
        val back = codec.decodeFromString<Timeline>(fresh.pull(0, 100).changes.single().payload.toString())
        fresh.confirmPull()
        assertEquals(restored, back)
        assertEquals(ten, back.events.first().stamp)
        assertEquals(base.dayOrders, back.dayOrders)
        assertEquals(43L, back.dateRevisions.single().undoneAt)
    }
}
