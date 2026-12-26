package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EventMomentRoomTest {
    @Test fun queriesLeaveTheTimelineAndExistingChatUntouched() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val project = Project(name = "会盟")
            val pid = project.id
            val oc = Oc(projectId = pid, name = "甲", role = "书记")
            val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
            val meet = TimelineEvent("meet", day, overrides = mapOf(oc.id to mapOf("role" to "盟使")))
            val letter = TimelineEvent("letter", day, title = "收信", actorIds = listOf(oc.id))
            val axis = Timeline(pid, events = listOf(meet, letter))
            val note = KnowledgeNote(newId(), pid, oc.id, Perspective("密约", day, eventId = letter.id, eventDigest = letter.digest()))
            repo.saveProject(project)
            repo.saveOc(oc)
            repo.saveTimeline(axis)
            assertTrue(repo.changeKnowledge(null, note))
            suspend fun read() = (CharacterSource(db, "author").current(pid, oc.id) as ArchiveRead.Ready).archive
            val old = read().casting(SliceAnchor(day))!!
            val frozen = old.freeze(old.defaults, "")
            assertTrue(repo.roleplay.create(frozen, old))
            val record = repo.rawItem("timeline-$pid")
            val chat = repo.rawItem(frozen.id)
            val preview = DayIndex(read().timeline).preview(day, listOf(listOf(meet.id), listOf(letter.id)))!!
            val point = SliceAnchor(day, eventId = meet.id)
            val trial = read().copy(timeline = preview)
            val changes = trial.compareMoments(point.copy(before = true), point, emptyList())!!
            assertEquals("盟使", changes.right.role)
            assertTrue(changes.right.known.isEmpty())
            assertNull(read().casting(point))
            val previewCast = trial.casting(point)!!
            assertFalse(repo.roleplay.create(previewCast.freeze(previewCast.defaults, ""), previewCast))
            assertEquals(record, repo.rawItem("timeline-$pid"))
            assertEquals(chat, repo.rawItem(frozen.id))
            // Model a partition received from sync. Reopen from Room without the preview in memory.
            repo.saveTimeline(preview)
            assertEquals(previewCast, read().casting(point))
            assertEquals(frozen, repo.roleplay.read(frozen.id)?.session)
            repo.saveTimeline(axis)
            assertNull(read().casting(point))
            assertEquals(chat, repo.rawItem(frozen.id))
        } finally {
            db.close()
        }
    }
}
