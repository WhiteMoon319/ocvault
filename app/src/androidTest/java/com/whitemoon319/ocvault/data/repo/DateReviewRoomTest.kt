package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DateReviewRoomTest {
    @Test fun trialNeverWritesOrReusesOldApprovalAfterAChange() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "review")
            val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
            val meet = TimelineEvent("meet", day, "会盟")
            val axis = Timeline("p", events = listOf(meet, TimelineEvent("letter", day, "收信")))
            repo.saveProject(Project(id = "p", name = "大昭"))
            repo.saveTimeline(axis)
            val source = DateReviewSource(db, "review")
            val before = repo.rawItem("timeline-p")
            val waiting = repo.dirtyIds()
            val shown = source.current("p")!!
            assertNotNull(shown.previewDate("meet", day.copy(day = 12)))
            assertEquals(before, repo.rawItem("timeline-p"))
            assertEquals(waiting, repo.dirtyIds())
            repo.saveTimeline(axis.copy(events = listOf(meet.copy(stamp = day.copy(day = 14)))))
            assertNotEquals(shown.axis, source.current("p")!!.axis)
            assertNull(DateReviewSource(db, "other").current("p"))
        } finally { db.close() }
    }
}
