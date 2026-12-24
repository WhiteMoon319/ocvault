package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import java.io.StringWriter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CountryReignsRoomTest {
    @Test fun staleEditSnapshotOwnerDeletionAndRestore() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "test-a")
            val other = VaultRepo(db, "test-b")
            val project = Project(name = "会盟")
            val world = WorldEntry(projectId = project.id, title = "大昭", category = "王朝")
            val event = TimelineEvent(title = "会盟", stamp = Stamp("", 630, 8, 10))
            val axis = Timeline(project.id, events = listOf(event))
            repo.saveProject(project)
            repo.saveWorld(world)
            repo.saveTimeline(axis)
            val row = ReignPeriod("景和", Stamp(year = 618))
            val table = CountryReigns(project.id, world.id).replace(row)
            assertTrue(repo.saveReigns(null, table, axis))
            assertFalse(repo.saveReigns(null, table, axis))
            assertNull(other.rawItem(table.id))
            val saved = repo.observeReigns().first().single()
            val successor = ReignPeriod("承明", Stamp("", 630, 7, 1))
            assertFalse(repo.saveReigns(saved, saved.replace(successor), axis))
            assertTrue(repo.saveReigns(saved, saved.replace(successor, row.id), axis))
            assertFalse(repo.saveReigns(saved, saved.copy(periods = emptyList()), axis))
            repo.saveWorld(world.copy(title = "大昭新名"))
            val latest = repo.observeReigns().first().single()
            val export = StringWriter()
            repo.exportAll(export)
            val items = Json.parseToJsonElement(export.toString()).jsonObject.getValue("items").jsonArray
            val body = items.single { it.jsonObject["id"] == JsonPrimitive(table.id) }.jsonObject.getValue("payload")
            assertEquals(latest, Json.decodeFromJsonElement<CountryReigns>(body))
            assertEquals(setOf(world.id), repo.deleteWorldTree(world.id, setOf(world.id)))
            assertTrue(repo.observeReigns().first().isEmpty())
            val trash = repo.observeTrash().first().single()
            assertEquals(world.id, trash.id)
            assertNotNull(repo.restoreWorld(trash))
            assertEquals(latest, repo.observeReigns().first().single())
            assertEquals(listOf(event), repo.loadTimeline(project.id).events)
        } finally {
            db.close()
        }
    }
}
