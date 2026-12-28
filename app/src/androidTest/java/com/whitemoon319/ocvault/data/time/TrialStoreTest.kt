package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.newId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrialStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val peace = Outcome("甲藏起空信封。", false, false, false)
    private val war = Outcome("城破。", true, true, true)
    private fun fresh() = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()

    @Test fun closeReopenRestoreAndReverseRestorePreserveEverySourceRow() = runBlocking<Unit> {
        val file = "trial-${newId()}.db"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        try {
            val db = open()
            val result = TrialStore(db).use { store ->
                val start = store.load()
                val old = Treaty.source.map { db.items().get(Treaty.owner, it.id) }
                val fork = store.fork(start, "留白", Treaty.defaultCut)
                store.saveBackup(fork)
                val a = store.write(fork.main, war)
                val b = store.write(fork.tracks.last(), peace)
                assertEquals(a.main, b.main)
                assertEquals(old, Treaty.source.map { db.items().get(Treaty.owner, it.id) })
                assertTrue(db.items().exportIds(Treaty.owner).all { db.items().get(Treaty.owner, it)?.dirty == false })
                b
            }
            TrialStore(open()).use { store ->
                assertEquals(result, store.load())
                val copy = TrialStore.stage(context, store.readBackup()!!)
                assertEquals(result, store.load())
                assertEquals(copy, store.replace(result, copy))
                assertTrue(copy.tracks.all { it.ending == null })
                assertEquals(result, store.readBackup())
                store.replace(copy, store.readBackup()!!)
            }
            TrialStore(open()).use { assertEquals(result, it.load()) }
        } finally { context.deleteDatabase(file) }
    }

    @Test fun competingEditorsAndOutdatedPreviewsCannotOverwrite() = runBlocking<Unit> {
        TrialStore(fresh()).use { store ->
            val old = store.load()
            val results = listOf(peace, war).map { value -> async { runCatching { store.write(old.main, value) } } }.awaitAll()
            assertEquals(1, results.count { it.isSuccess })
            assertEquals(1, results.count { it.exceptionOrNull() is TrialConflict })
            val current = store.load()
            assertTrue(runCatching { store.fork(old, "落后", Treaty.defaultCut) }.exceptionOrNull() is TrialConflict)
            assertTrue(runCatching { store.replace(old, old) }.exceptionOrNull() is TrialConflict)
            assertTrue(runCatching { store.replace(current, old, sync = true) }.isFailure)
            assertEquals(current, store.load())
            assertNull(store.readBackup())
        }
    }

    @Test fun twoDatabasesReadOneCompletePackageAndRemainIndependent() = runBlocking<Unit> {
        TrialStore(fresh()).use { first -> TrialStore(fresh()).use { second ->
            val fork = first.fork(first.load(), "北行", Treaty.defaultCut)
            val pulled = TrialArchive.decode(TrialArchive.encode(fork))
            second.replace(second.load(), pulled, sync = true)
            val a = first.write(fork.main, war)
            val b = second.write(pulled.tracks.last(), peace)
            assertNull(a.tracks.last().ending)
            assertNull(b.main.ending)
            first.replace(a, a.merge(b), sync = true)
            second.replace(b, b.merge(a), sync = true)
            assertEquals(first.load(), second.load())
            assertArrayEquals(TrialArchive.encode(first.load()), TrialArchive.encode(second.load()))
        } }
    }

    @Test fun damagedBaseOrManifestCannotBecomeANewEmptyProject() = runBlocking<Unit> {
        for (id in listOf("timeline-${Treaty.project}", "treaty_index", "track_mainline")) {
            val db = fresh()
            TrialStore(db).use { store ->
                val original = store.load()
                val row = db.items().get(Treaty.owner, id)!!
                db.items().upsert(row.copy(payload = "{"))
                assertTrue(runCatching { store.load() }.isFailure)
                assertTrue(runCatching { store.write(original.main, war) }.isFailure)
                assertEquals("{", db.items().get(Treaty.owner, id)!!.payload)
            }
        }
    }
}
