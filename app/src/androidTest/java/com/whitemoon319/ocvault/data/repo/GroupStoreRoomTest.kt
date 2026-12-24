package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GroupStoreRoomTest {
    @Test fun createFinishConvertRestoreAndRevoke() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val store = repo.groups
            val work = StoryWork(title = "会盟记")
            val project = Project(name = "会盟", works = listOf(work))
            val pid = project.id
            repo.saveProject(project)
            val anchor = SliceAnchor(Stamp(year = 630, month = 8, day = 10))
            val people = listOf("甲", "乙", "丙").map { Oc(projectId = pid, name = it, role = "使者") }
            val source = CharacterSource(db, "author")
            val members = people.map { oc ->
                repo.saveOc(oc)
                val archive = (source.current(pid, oc.id) as ArchiveRead.Ready).archive
                val cast = requireNotNull(archive.casting(anchor))
                cast.groupMember(cast.defaults)
            }
            val room = GroupRoom(newId(), pid, "城外", anchor, Timeline.DEFAULT_ERA, members,
                members.map { it.ocId }.toSet(), "旁白", nowMs())
            suspend fun read() = requireNotNull(store.observe(pid, room.id).first())
            assertTrue(store.create(room))
            assertFalse(store.create(room))
            assertTrue(VaultRepo(db, "other").groups.rooms(pid).first().isEmpty())
            val opening = read()
            val line = requireNotNull(store.append(opening, GroupAction.Speech, people[0].id))
            assertNull(store.append(opening, GroupAction.Author, null, "过期"))
            assertFalse(store.remove(read()))
            assertTrue(store.finish(line, "请坐", TurnState.Complete))
            assertFalse(store.finish(line, "重复", TurnState.Complete))
            val full = read()
            assertTrue(store.convert(full, setOf(line.id), "第一章", work.id))
            assertEquals("甲：请坐", repo.observeArticles(pid).first().single().body)
            assertEquals(full, read())
            assertTrue(store.favorite(full, full.lines.single()))
            assertFalse(store.convert(full, setOf(line.id), "过期", work.id))
            val starred = read()
            assertTrue(store.remove(starred))
            val trash = repo.observeTrash().first().single()
            assertEquals(setOf(line.id), trash.turnIds)
            assertFalse(store.restore(trash.copy(turnIds = emptySet())))
            assertTrue(store.restore(trash))
            assertEquals(starred, read())
            val legacy = requireNotNull(store.append(read(), GroupAction.Speech, people[0].id))
            val remote = legacy.copy(state = TurnState.Stopped)
            val codec = Json { encodeDefaults = true }
            val stopped = SyncRecord(legacy.id, Kind.GroupLine.wire, 2, 2,
                payload = codec.encodeToJsonElement(remote).jsonObject)
            assertTrue(store.finish(legacy, "完整回复", TurnState.Complete))
            repo.syncStore.recordConflict(requireNotNull(repo.rawItem(legacy.id)), stopped)
            val conflict = requireNotNull(db.conflicts().openFor(legacy.id))
            repo.resolveConflict(conflict, keepLocal = true)
            val resolved = read()
            assertFalse(resolved.blocked)
            assertTrue(resolved.needsReview)
            assertEquals(remote, resolved.lines.single { it.id == legacy.id })
            val copy = resolved.lines.single { it.recoveredFrom == legacy.id }
            assertEquals("完整回复", copy.text)
            assertEquals(legacy.audience, copy.audience)
            repo.resolveConflict(conflict, keepLocal = true)
            assertEquals(resolved, read())
            assertTrue(store.update(resolved, room.copy(reviewed = resolved.disputed)))
            val original = read()
            repo.saveOc(people[0].copy(role = "新身份"))
            assertNull(store.append(read(), GroupAction.Speech, people[0].id))
            assertEquals(original, read())
            repo.deleteProject(pid)
            assertTrue(store.rooms(pid).first().isEmpty())
        } finally {
            db.close()
        }
    }
}
