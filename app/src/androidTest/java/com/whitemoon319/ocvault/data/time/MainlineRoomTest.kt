package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.roleplay.SliceResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainlineRoomTest {
    private fun withVault(test: suspend (AppDb, VaultRepo) -> Unit) = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "reader")
            repo.saveProject(Project(id = "p", name = "雾港"))
            test(db, repo)
        } finally { db.close() }
    }

    @Test fun emptyProjectGetsNoTimelineRowOrSyncWork() = withVault { db, repo ->
        val before = repo.dirtyIds()
        val main = db.readMainline(repo.uid, "p") as MainlineRead.Ready
        assertNull(main.version)
        assertEquals(HistoryRef.main("p"), main.history)
        assertNull(repo.rawItem("timeline-p"))
        assertTrue(db.readMainline("other", "p") is MainlineRead.Blocked)
        assertEquals(before, repo.dirtyIds())
    }

    @Test fun timeSelectionCannotWriteOrMixTwoReads() = withVault { db, repo ->
        val stamp = Stamp(year = 630, month = 8, day = 10)
        val person = Oc(id = "a", projectId = "p", name = "甲", role = "书记")
        repo.saveOc(person)
        val event = TimelineEvent(id = "meet", stamp = stamp, overrides = mapOf("a" to mapOf("role" to "盟使")))
        repo.saveTimeline(Timeline("p", events = listOf(event)))
        val before = repo.rawItem("timeline-p")!!
        val pending = repo.dirtyIds()
        val source = db.readMainline(repo.uid, "p") as MainlineRead.Ready
        val point = TimeAnchor(source.history, stamp, occurrenceId = "meet")
        fun role(at: TimeAnchor) = (source.resolve("a", at) as SliceResult.Ready).value.role
        assertEquals("盟使", role(point))
        assertEquals("书记", role(point.copy(before = true)))
        assertEquals(before, repo.rawItem("timeline-p"))
        assertEquals(pending, repo.dirtyIds())
        db.items().upsert(before.copy(deleted = true))
        assertEquals(MainlineRead.Fault.Deleted,
            (db.readMainline(repo.uid, "p") as MainlineRead.Blocked).issues.single().fault)
        assertEquals("盟使", role(point))
        db.items().upsert(before.copy(payload = "{"))
        assertEquals(MainlineRead.Fault.Corrupt,
            (db.readMainline(repo.uid, "p") as MainlineRead.Blocked).issues.single().fault)
        assertEquals("{", repo.rawItem("timeline-p")!!.payload)
    }
}
