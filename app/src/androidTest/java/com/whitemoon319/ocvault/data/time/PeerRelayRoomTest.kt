package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.repo.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The CI runner relays only synthetic timeTrack bytes across two AVDs. No accounts or network. */
@RunWith(AndroidJUnit4::class)
class PeerRelayRoomTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "relay_test"
    private val id = TimeTrack.key(pid)
    private val axis = Timeline(pid, events = listOf(TimelineEvent("dock", Stamp(year = 1), "靠岸", updatedAt = 1)), updatedAt = 1)

    @Test fun rivalSwapsSurviveReopenAndIncompleteDelivery() = runBlocking<Unit> {
        val phase = InstrumentationRegistry.getArguments().getString("relay")
        val folder = File(ctx.filesDir, "relay").apply { mkdirs() }
        val seed = File(folder, "seed")
        val east = File(folder, "east")
        val west = File(folder, "west")
        fun wire(data: String, rev: Int) = SyncRecord(id, Kind.TimeTrack.wire, rev, rev.toLong(),
            payload = Json.parseToJsonElement(data).jsonObject)
        suspend fun play(side: String, prepare: Boolean) {
            val name = "test-only-relay-$side.db"
            if (prepare) ctx.deleteDatabase(name)
            val db = Room.databaseBuilder(ctx, AppDb::class.java, name).build()
            try {
                val store = ProjectLineStore(db, VaultRepo.LOCAL_UID)
                val repo = VaultRepo(db)
                if (prepare) {
                    repo.saveProject(Project(id = pid, name = "两岸"))
                    for (id in listOf("host", "west", "east")) repo.saveOc(Oc(id, pid, id))
                    repo.saveTimeline(axis)
                    if (side == "west") {
                        val start = store.load(pid)
                        store.enroll(store.applyChange(start, axis, start.advance(mapOf(start.selected to 1L))))
                        val row = requireNotNull(repo.rawItem(id))
                        seed.writeText(row.payload)
                        assertTrue(repo.syncStore.adoptIfSameContent(row, wire(row.payload, 1)))
                    } else assertTrue(repo.syncStore.applyRemote(wire(seed.readText(), 1)))
                }
                val book = store.load(pid)
                val host = BodyRef(book.main.history, "host")
                val visitor = BodyRef(book.main.history, side)
                if (prepare) {
                    store.applyChange(book, axis, book.perform(Move.Swap, visitor, host))
                    File(folder, side).writeText(requireNotNull(repo.rawItem(id)).payload)
                    return
                }
                val other = if (side == "west") east else west
                assertEquals(visitor.nativeMind, book.studio.replay(book)[host].controller)
                assertEquals(host.nativeMind, book.studio.replay(book)[visitor].controller)
                val remote = wire(other.readText(), 2)
                val short = remote.copy(payload = JsonObject(remote.payload + ("data" to JsonPrimitive("broken"))))
                assertTrue(runCatching { repo.syncStore.applyRemote(short) }.isFailure)
                assertEquals(book, store.load(pid))
                val zip = File(folder, "$side.zip")
                db.writeUpgradeCopy(zip)
                assertEquals(0, zip.inputStream().use { rehearseUpgrade(ctx, it) }.problemCount)
                val local = requireNotNull(repo.rawItem(id))
                assertFalse(repo.syncStore.reconcileTracks(local, remote))
                repo.syncStore.recordConflict(local, remote)
                val conflict = requireNotNull(db.conflicts().openFor(id))
                assertEquals(book, TimeTrack.read(id, conflict.localPayload))
                assertEquals(TimeTrack.read(id, other.readText()), TimeTrack.read(id, conflict.serverPayload))
                // Both peers choose the east revision, once as remote and once as local.
                assertTrue(repo.resolveConflict(conflict, side == "east"))
                assertEquals(TimeTrack.read(id, east.readText()), store.load(pid))
                assertFalse(repo.resolveConflict(conflict, false))
            } finally {
                db.close()
                if (!prepare) ctx.deleteDatabase(name)
            }
        }
        when (phase) {
            "west", "east" -> play(phase, true)
            "accept-west", "accept-east" -> play(phase.substringAfter('-'), false)
            null -> {
                for (prepare in listOf(true, false)) for (side in listOf("west", "east")) play(side, prepare)
                folder.deleteRecursively()
            }
            else -> error("Unknown test phase")
        }
    }
}
