package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DayOrderSyncTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val base = Timeline("project28", updatedAt = 1, events = listOf(TimelineEvent("meet", day, updatedAt = 1), TimelineEvent("letter", day, updatedAt = 1)))
    private val groups = listOf(listOf("meet"), listOf("letter"))
    private val ordered = base.copy(dayOrders = listOf(DayOrder(day, groups)))
    private val other = base.copy(dayOrders = listOf(DayOrder(day, groups.reversed())))

    @Test fun syncFeaturesAreIndependentOfKindsAndProtocolVersion() {
        val old = Json.decodeFromString<SyncStatResponse>("""{"kinds":["timeline"],"protocols":[1,2]}""")
        val current = Json.decodeFromString<SyncStatResponse>(
            """{"kinds":["timeline"],"protocols":[1,2],"features":["dayOrders","eventAnchors"]}"""
        )
        assertTrue(old.features.isEmpty())
        assertEquals(listOf("dayOrders", "eventAnchors"), current.features)
        assertEquals(old.pushProtocol(), current.pushProtocol())
        assertTrue(old.canPush(Kind.Timeline.wire) && current.canPush(Kind.Timeline.wire))
    }

    @Test fun noMixingEventsWithAnotherClientsOrderOrLegacyOmission() {
        val local = Json.encodeToString(ordered)
        for (remote in listOf(base, other, base.copy(events = base.events.take(1)))) {
            val server = Json.encodeToString(remote)
            assertEquals(listOf("/eras"), ConflictMerge.choices(local, server).map { it.key })
            assertEquals(ordered, Json.decodeFromString<Timeline>(ConflictMerge.merge(local, server, setOf("/eras"))))
            assertEquals(remote, Json.decodeFromString<Timeline>(ConflictMerge.merge(local, server, emptySet())))
        }
    }

    @Test fun twoMemoryDavClientsKeepThePartitionAndRejectStaleOrder() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val one = memoryDav(files)
        val two = memoryDav(files)
        fun op(value: Timeline, revision: Int) = ItemEntity("local", "timeline-project28", Kind.Timeline.wire,
            rev = revision, payload = Json.encodeToString(value)).toSyncOp(if (revision == 0) null else Json.encodeToString(base))
        assertEquals("ok", one.push("one", listOf(op(base, 0))).results.single().status)
        two.pull(0, 100)
        two.confirmPull()
        assertNull(op(ordered, 1).basePayload)
        assertEquals("ok", one.push("one", listOf(op(ordered, 1))).results.single().status)
        assertEquals("conflict", two.push("two", listOf(op(other, 1))).results.single().status)
        val read = Json.decodeFromString<Timeline>(two.pull(0, 100).changes.single().payload.toString())
        two.confirmPull()
        assertEquals(ordered, read)
        assertEquals(setOf("meet"), DayIndex(read).boundary(day, "letter", true)!!.included)
    }

    @Test fun offlineReorderCannotRestoreAnOrderRemovedByAnotherClient() = runBlocking {
        val files = mutableMapOf<String, Pair<ByteArray, String>>()
        val codec = Json { encodeDefaults = true }
        val one = memoryDav(files)
        val two = memoryDav(files)
        fun op(value: Timeline, rev: Int) = ItemEntity("local", "timeline-project28", Kind.Timeline.wire,
            rev = rev, payload = codec.encodeToString(value)).toSyncOp(null)
        suspend fun fresh(): Timeline {
            val device = memoryDav(files)
            val row = device.pull(0, 100).changes.single()
            device.confirmPull()
            return codec.decodeFromString<Timeline>(row.payload.toString())
        }
        val saved = DayOrderChange(base, day, groups).apply(base)!!
        assertEquals("ok", one.push("one", listOf(op(saved, 0))).results.single().status)
        val received = codec.decodeFromString<Timeline>(two.pull(0, 100).changes.single().payload.toString())
        two.confirmPull()
        assertEquals(setOf("meet"), DayIndex(fresh()).boundary(day, "letter", true)!!.included)
        val offline = DayOrderChange(received, day, groups.reversed()).apply(received)!!
        val removed = DayOrderChange(saved, day, null).apply(saved)!!
        assertEquals("ok", one.push("one", listOf(op(removed, 1))).results.single().status)
        assertEquals("conflict", two.push("two", listOf(op(offline, 1))).results.single().status)
        assertNull(DayIndex(fresh()).boundary(day, "letter", true))
        val latest = codec.decodeFromString<Timeline>(two.pull(1, 100).changes.single().payload.toString())
        two.confirmPull()
        val reviewed = DayOrderChange(latest, day, groups.reversed()).apply(latest)!!
        assertEquals("ok", two.push("two", listOf(op(reviewed, 2))).results.single().status)
        assertEquals(setOf("letter"), DayIndex(fresh()).boundary(day, "meet", true)!!.included)
    }
}
