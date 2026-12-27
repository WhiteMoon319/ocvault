package com.whitemoon319.ocvault.data.repo

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DateRevisionRoomTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val twelve = ten.copy(day = 12)
    private val meet = TimelineEvent("meet", ten, "会盟")
    private val letter = TimelineEvent("letter", ten, "密信")
    private val axis = Timeline("p", events = listOf(meet, letter),
        dayOrders = listOf(DayOrder(ten, listOf(listOf("letter"), listOf("meet")))))
    private val book = Article("chapter", "p", "旧稿", "原文", eventId = "meet")
    private val pair = Relation("bond", "p", "a", "b", startEventId = "meet")
    private val uid = "review"
    private val tid = "timeline-p"
    private val codec = Json { encodeDefaults = true }

    private suspend fun seed(db: AppDb): VaultRepo = VaultRepo(db, uid).also {
        it.saveProject(Project(id = "p", name = "潮汐来信"))
        it.saveTimeline(axis)
        it.saveArticle(book, false)
        it.saveRelation(pair)
    }
    private suspend fun AppDb.change(): DateChange {
        val live = DateReviewSource(this, uid).current("p")!!
        return DateChange(live, live.previewDate(meet.id, twelve)!!)
    }

    @Test fun reopenAfterChangingTextAndUndoOnlyTheDateAndOrder() = runBlocking<Unit> {
        val file = "review-${newId()}.db"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        var db = open()
        try {
            val repo = seed(db)
            val oldBond = repo.rawItem(pair.id)
            val oldChapter = repo.rawItem(book.id)
            val shown = db.change()
            val (status, saved) = repo.saveDateChange(shown)
            assertEquals(DateResult.Saved, status)
            assertEquals(twelve, ChapterTimeline(saved!!).moment(book))
            assertEquals(twelve, BondIndex(saved).span(pair).since)
            assertEquals(letter, saved.events.last())
            assertTrue(saved.dayOrders.isEmpty())
            assertEquals(oldChapter, repo.rawItem(book.id))
            assertEquals(oldBond, repo.rawItem(pair.id))
            assertTrue(repo.rawItem(tid)!!.dirty)
            assertFalse(repo.rawItem(tid)!!.payload.contains("原文"))
            assertEquals(DateResult.Stale, repo.saveDateChange(shown).first)
            repo.saveArticle(book.copy(body = "后来写的正文"), false)
            val revised = repo.rawItem(book.id)
            val noted = saved.copy(events = listOf(saved.events.first().copy(note = "补记"), letter))
            repo.saveTimeline(noted)
            db.close()
            db = open()
            val restarted = VaultRepo(db, uid)
            assertEquals(noted, restarted.loadTimeline("p"))
            val live = DateReviewSource(db, uid).current("p")!!
            val undo = DateChange(live, live.previewUndo(saved.dateRevisions.single().id)!!)
            val (result, restored) = restarted.saveDateChange(undo)
            assertEquals(DateResult.Saved, result)
            assertEquals(ten, ChapterTimeline(restored!!).moment(book))
            assertEquals(ten, BondIndex(restored).span(pair).since)
            assertEquals(axis.dayOrders, restored.dayOrders)
            assertEquals("补记", restored.events.first().note)
            assertEquals(letter, restored.events.last())
            assertNotNull(restored.dateRevisions.single().undoneAt)
            assertEquals(revised, restarted.rawItem(book.id))
            assertEquals("后来写的正文", restarted.getArticle(book.id)!!.body)
            assertEquals(oldBond, restarted.rawItem(pair.id))
            assertEquals(DateResult.Stale, restarted.saveDateChange(undo).first)
            db.close()
            db = open()
            assertEquals(restored, VaultRepo(db, uid).loadTimeline("p"))
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
    }

    @Test fun changedReferenceSyncGenerationAndDeletedConflictRejectOldConfirmation() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = seed(db)
            val first = db.change()
            val before = repo.rawItem(tid)!!
            val version = repo.versionStore.versionHistory(tid)
            repo.saveArticle(book.copy(eventId = "letter"), false)
            assertEquals(DateResult.Stale, repo.saveDateChange(first).first)
            val second = db.change()
            val local = repo.rawItem(book.id)!!
            db.items().tombstone(uid, book.id, 100L)
            db.conflicts().insert(ConflictEntity("c", book.id, local.kind, local.payload, local.payload, 2, 3, 4, localDeleted = true))
            assertEquals(DateResult.Stale, repo.saveDateChange(second).first)
            assertEquals(DateResult.Stale, repo.saveDateChange(db.change()).first)
            assertEquals(before, repo.rawItem(tid))
            db.conflicts().markResolved("c")
            val third = db.change()
            val advanced = before.copy(rev = 12, serverSeq = 822L, dirty = false)
            db.items().upsert(advanced)
            assertEquals(DateResult.Stale, repo.saveDateChange(third).first)
            val fourth = db.change()
            db.conflicts().insert(ConflictEntity("t", tid, before.kind, before.payload, before.payload, 13, 823, 5))
            assertEquals(DateResult.Stale, repo.saveDateChange(fourth).first)
            assertEquals(advanced, repo.rawItem(tid))
            assertEquals(version, repo.versionStore.versionHistory(tid))
            db.conflicts().markResolved("t")
            val remote = axis.copy(events = listOf(meet.copy(stamp = ten.copy(day = 14)), letter), dayOrders = emptyList())
            repo.saveTimeline(remote)
            assertEquals(DateResult.Stale, repo.saveDateChange(fourth).first)
            assertEquals(remote, repo.loadTimeline("p"))
        } finally { db.close() }
    }

    @Test fun concurrentConfirmationsWriteOneRevisionAndOneHistoryEntry() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = seed(db)
            val a = db.change()
            val b = DateChange(a.shown, a.shown.previewDate(meet.id, ten.copy(day = 14))!!)
            val results = listOf(a, b).map { async(Dispatchers.IO) { repo.saveDateChange(it) } }.awaitAll()
            assertEquals(1, results.count { it.first == DateResult.Stale })
            val saved = results.single { it.first == DateResult.Saved }.second!!
            assertEquals(saved, repo.loadTimeline("p"))
            assertEquals(saved.events.first().stamp, saved.dateRevisions.single().after)
            assertEquals(2, repo.versionStore.versionHistory(tid).size)
            assertEquals(saved, Json.decodeFromString<Timeline>(repo.versionStore.payloadAt(tid, 2)!!))
        } finally { db.close() }
    }

    @Test fun failureDuringHistoryInsertRollsBackTheWholeChange() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = seed(db)
            val before = repo.rawItem(tid)!!.copy(dirty = false, rev = 3)
            db.items().upsert(before)
            val change = db.change()
            withContext(Dispatchers.IO) {
                db.openHelper.writableDatabase.execSQL("CREATE TRIGGER stop_version BEFORE INSERT ON oc_item_version " +
                    "BEGIN SELECT RAISE(ABORT, 'test full'); END")
            }
            try {
                repo.saveDateChange(change)
                fail("The write should have failed")
            } catch (_: SQLiteException) { }
            assertEquals(before, repo.rawItem(tid))
            assertEquals(1, repo.versionStore.versionHistory(tid).size)
            assertFalse(tid in repo.dirtyIds())
        } finally { db.close() }
    }

    @Test fun oversizedTimelineDoesNotLoseExistingRecords() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = seed(db)
            val large = axis.copy(events = listOf(meet.copy(note = "文".repeat(525000)), letter))
            val row = repo.rawItem(tid)!!.copy(payload = codec.encodeToString(large))
            db.items().upsert(row)
            assertEquals(DateResult.TooLarge, repo.saveDateChange(db.change()).first)
            assertEquals(row, repo.rawItem(tid))
            assertEquals(1, repo.versionStore.versionHistory(tid).size)
        } finally { db.close() }
    }
}
