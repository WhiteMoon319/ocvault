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
class VaultReaderRoomTest {
    private fun exercise(run: suspend VaultRepo.(AppDb) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "test-author")
            repo.saveProject(Project(id = "p", name = "潮汐来信"))
            repo.run(db)
        } finally {
            db.close()
        }
    }

    @Test fun searchKeepsKindOrderQuotasAndProjectLabelsAndSkipsTrash() = exercise {
        saveOc(Oc("a", "p", "甲", subtitle = "会盟使者"))
        saveOc(Oc("b", "p", "乙", subtitle = "会盟见证人"))
        saveRelation(Relation("r", "p", "a", "b", note = "同赴会盟"))
        saveWorld(WorldEntry("w", "p", title = "会盟地点"))
        saveArticle(Article("c", "p", "旧稿", "起".repeat(60) + "会盟\n正文"), false)
        assertTrue(searchAll("   ").isEmpty())
        val hits = searchAll(" 会盟 ", limitPerKind = 1)
        assertEquals(listOf(Kind.Oc, Kind.World, Kind.Relation, Kind.Article).map { it.wire }, hits.map { it.kind })
        assertTrue(hits.all { it.project == "潮汐来信" && it.projectId == "p" })
        assertTrue(hits[2].title.contains("甲") && hits[2].title.contains("乙"))
        assertTrue(hits.last().snippet.startsWith("…") && hits.last().snippet.endsWith("会盟 正文"))
        delete("w")
        assertEquals(setOf("a", "b", "r", "c"), searchAll("会盟").map { it.id }.toSet())
        assertEquals("会盟地点", observeTrash().first().single().title)
    }

    @Test fun malformedRowReportsOnlyItsIdentityAndOtherRowsRemainReadable() = exercise { db ->
        saveOc(Oc("good", "p", "甲"))
        val row = requireNotNull(rawItem("good"))
        db.items().upsert(row.copy(id = "broken", payload = "{incomplete"))
        assertNull(unreadable.value)
        assertEquals(listOf("good"), searchAll("甲").map { it.id })
        assertEquals("${Kind.Oc.wire} / broken", unreadable.value)
        assertEquals(listOf("good"), observeOcs("p").first().map { it.id })
        assertNull(VaultRepo(db, "other-author").unreadable.value)
    }
}
