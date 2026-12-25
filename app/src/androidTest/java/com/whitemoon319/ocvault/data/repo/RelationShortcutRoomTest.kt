package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationShortcutRoomTest {
    @Test fun shortcutIsOncePerLivePairButGraphCanCreateParallelEdges() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            val project = Project(name = "会盟")
            repo.saveProject(project)
            repo.saveTimeline(Timeline(project.id))
            repo.saveOc(Oc("a", project.id, "甲"))
            repo.saveOc(Oc("b", project.id, "乙"))
            val bond = Relation("first", project.id, "a", "b", type = "盟友")
            val reverse = bond.copy(id = "reverse", fromId = "b", toId = "a")
            assertTrue(repo.createRelation(bond, firstForPair = true))
            assertFalse(repo.createRelation(reverse, firstForPair = true))
            assertTrue(repo.deleteRelation(requireNotNull(repo.getRelation(bond.id))))
            val item = repo.observeTrash().first().single { it.id == bond.id }
            assertEquals("盟友", item.title)
            assertEquals("甲 · 乙 · #first", item.subtitle)
            assertTrue(repo.createRelation(reverse, firstForPair = true))
            assertTrue(repo.createRelation(bond.copy(id = "parallel")))
            assertTrue(repo.restoreItem(bond.id))
            assertNotNull(repo.getRelation(bond.id))
        } finally { db.close() }
    }
}
