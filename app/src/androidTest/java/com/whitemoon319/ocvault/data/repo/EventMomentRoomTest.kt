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

    @Test fun sourceEditsSurviveReopenAndRejectStaleBaselines() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "event-edits-${newId()}.db"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        var db = open()
        var repo = VaultRepo(db, "author")
        fun reopen() {
            db.close()
            db = open()
            repo = VaultRepo(db, "author")
        }
        try {
            val project = Project(name = "海州")
            val pid = project.id
            val oc = Oc(projectId = pid, name = "甲", role = "配角")
            val world = WorldEntry(projectId = pid, title = "海州", content = "闭港")
            val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
            fun row(id: String, role: String, body: String) = TimelineEvent(id, day, overrides = mapOf(
                oc.id to mapOf("role" to role), world.id to mapOf("content" to body)))
            val meet = row("z", "主角", "开港")
            val letter = row("a", "配角", "闭港")
            val axis = Timeline(pid, events = listOf(letter, meet),
                dayOrders = listOf(DayOrder(day, listOf(listOf(meet.id), listOf(letter.id)))))
            repo.saveProject(project)
            repo.saveOc(oc)
            repo.saveWorld(world)
            repo.saveTimeline(axis)
            val form = EventEdit.open(axis, oc.id, day, letter.id)!!
            val next = form.edit(oc, form.project(oc).copy(subtitle = "在任"))!!
            assertTrue(repo.saveOcMoment(oc, axis, next))
            assertFalse(repo.saveOcMoment(oc, axis, form.clear()!!))
            reopen()
            assertEquals(next, repo.loadTimeline(pid))
            val place = EventEdit.open(next, world.id, day, letter.id)!!
            val edited = place.edit(world, place.project(world).copy(category = "港城"))!!
            assertTrue(repo.saveWorldMoment(world, next, edited))
            reopen()
            val saved = repo.loadTimeline(pid)
            assertEquals(edited, saved)
            assertEquals(meet, saved.events.last())
            assertEquals(mapOf("role" to "配角", "subtitle" to "在任"), saved.events.first().overrides[oc.id])
            assertEquals(mapOf("content" to "闭港", "category" to "港城"), saved.events.first().overrides[world.id])
            val clear = EventEdit.open(saved, world.id, day, meet.id)!!.clear()!!
            assertTrue(repo.saveWorldMoment(world, saved, clear))
            reopen()
            assertEquals(clear, repo.loadTimeline(pid))
            assertEquals(saved.events.first(), clear.events.first())
            assertEquals(meet.overrides - world.id, clear.events.last().overrides)
            assertEquals(axis.dayOrders, clear.dayOrders)
            repo.saveOc(oc.copy(role = "反派"))
            repo.saveWorld(world.copy(content = "限航"))
            assertFalse(repo.saveOcMoment(oc, clear, EventEdit.open(clear, oc.id, day, meet.id)!!.clear()!!))
            assertFalse(repo.saveWorldMoment(world, clear, EventEdit.open(clear, world.id, day, letter.id)!!.clear()!!))
            assertEquals(clear, repo.loadTimeline(pid))
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
    }

    @Test fun reopenAfterSavingReorderingAndRemovingProtectsBothKindsOfChat() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "day-order-${newId()}.db"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        var db = open()
        var repo = VaultRepo(db, "author")
        fun reopen() {
            db.close()
            db = open()
            repo = VaultRepo(db, "author")
        }
        try {
            val project = Project(name = "会盟")
            val pid = project.id
            val a = Oc(projectId = pid, name = "甲", role = "书记")
            val b = Oc(projectId = pid, name = "乙")
            val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
            val meet = TimelineEvent("meet", day, overrides = mapOf(a.id to mapOf("role" to "盟使")))
            val letter = TimelineEvent("letter", day, title = "收信", actorIds = listOf(a.id))
            val groups = listOf(listOf(meet.id), listOf(letter.id))
            val axis = Timeline(pid, events = listOf(letter, meet))
            val point = SliceAnchor(day, eventId = meet.id)
            val tid = "timeline-$pid"
            suspend fun archive(id: String) = (CharacterSource(db, "author").current(pid, id) as ArchiveRead.Ready).archive
            repo.saveProject(project)
            repo.saveOc(a)
            repo.saveOc(b)
            repo.saveTimeline(axis)
            repo.saveRelation(Relation(newId(), pid, a.id, b.id, startEventId = meet.id))
            assertTrue(repo.changeKnowledge(null, KnowledgeNote(newId(), pid, a.id,
                Perspective("密约", day, eventId = letter.id, eventDigest = letter.digest()))))
            val edit = DayOrderChange(repo.loadTimeline(pid), day, groups)
            val saved = requireNotNull(repo.saveDayOrder(edit))
            val stored = repo.rawItem(tid)
            assertNull(repo.saveDayOrder(edit))
            assertEquals(stored, repo.rawItem(tid))
            reopen()
            assertEquals(saved, repo.loadTimeline(pid))
            val cast = archive(a.id).casting(point)!!
            val other = archive(b.id).casting(point)!!
            assertTrue(cast.options.any { it.label == "盟使" })
            assertTrue(cast.options.any { it.kind == TraitKind.Relation })
            assertTrue(cast.options.none { it.label == "密约" })
            val after = point.copy(eventId = letter.id)
            assertTrue(archive(a.id).casting(after)!!.options.any { it.label == "密约" })
            assertTrue(archive(b.id).casting(after)!!.options.none { it.label == "密约" })
            val session = cast.freeze(cast.defaults, "")
            val room = GroupRoom(newId(), pid, "会盟", point, cast.era,
                listOf(cast.groupMember(cast.defaults), other.groupMember(other.defaults)),
                setOf(a.id, b.id), "旁白", 1L, eventId = meet.id, orderDigest = cast.orderDigest)
            assertTrue(repo.roleplay.create(session, cast))
            assertTrue(repo.groups.create(room))
            val soloRow = repo.rawItem(session.id)
            val roomRow = repo.rawItem(room.id)
            val flip = DayOrderChange(saved, day, groups.reversed())
            db.conflicts().insert(com.whitemoon319.ocvault.data.db.ConflictEntity(
                "conflict-axis", tid, Kind.Timeline.wire, "{}", "{}", 1, 2L, 3L))
            var conflict = false
            assertNull(repo.saveDayOrder(flip) { conflict = true })
            assertTrue(conflict)
            db.conflicts().markResolved("conflict-axis")
            val reversed = requireNotNull(repo.saveDayOrder(flip))
            assertNull(repo.saveDayOrder(DayOrderChange(saved, day, null)))
            reopen()
            assertTrue(archive(a.id).casting(point)!!.options.any { it.label == "密约" })
            suspend fun verifyFrozen() {
                assertEquals(soloRow, repo.rawItem(session.id))
                assertEquals(roomRow, repo.rawItem(room.id))
                val solo = requireNotNull(repo.roleplay.read(session.id))
                val group = requireNotNull(repo.groups.read(pid, room.id))
                assertEquals(session, solo.session)
                assertEquals(room, group.room)
                assertNull(repo.groups.append(group, GroupAction.Author, room.authorOc, "不可写入旧群聊"))
                assertNull(repo.groups.append(group, GroupAction.Speech, a.id))
                assertEquals(group, repo.groups.read(pid, room.id))
                assertNull(repo.roleplay.begin(solo, "重试"))
                assertEquals(setOf(a.id, b.id), repo.groups.checkSpeakers(group, listOf(a.id, b.id)))
                assertFalse(repo.roleplay.create(session.copy(id = newId()), cast))
                assertFalse(repo.groups.create(room.copy(id = newId())))
            }
            verifyFrozen()
            assertNotNull(repo.saveDayOrder(DayOrderChange(reversed, day, null)))
            reopen()
            assertEquals(axis.events, repo.loadTimeline(pid).events)
            assertNull(archive(a.id).casting(point))
            assertNotNull(archive(a.id).casting(SliceAnchor(day)))
            verifyFrozen()
        } finally {
            db.close()
            context.deleteDatabase(file)
        }
    }
}
