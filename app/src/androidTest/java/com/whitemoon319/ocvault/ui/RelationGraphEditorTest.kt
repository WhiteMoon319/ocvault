package com.whitemoon319.ocvault.ui

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationGraphEditorTest {
    private val default = DEFAULT_RELATION_GRAPH_VIEW_ID
    private val active = MutableStateFlow("p")
    private val people = MutableStateFlow(listOf(Oc("a", "p"), Oc("b", "other")))
    private val views = MutableStateFlow(emptyList<RelationView>())
    private val settings = MutableStateFlow(Settings())
    private val writes = mutableListOf<Settings>()

    private fun exercise(test: suspend RelationGraphEditor.(VaultRepo) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db)
            val editor = RelationGraphEditor(repo, this, settings, active, people, views) {
                settings.value = it
                writes += it
            }
            editor.test(repo)
        } finally {
            db.close()
        }
    }

    @Test fun coordinatesRespectTheCurrentProjectAndSelectedView() = exercise {
        val moved = mapOf("a" to listOf(1.2f, -.1f), "b" to listOf(.5f, .5f))
        saveRelationGraphPositions("p", default, moved)
        assertEquals(mapOf("a" to listOf(1f, 0f)), settings.value.defaultRelationGraphView("p").graphPos)
        saveRelationGraphPositions("p", "missing", moved)
        clearRelationGraphPositions("other", default, setOf("a"))
        active.value = "other"
        clearRelationGraphPositions("p", default, setOf("a"))
        assertEquals(1, writes.size)
        active.value = "p"
        clearRelationGraphPositions("p", default, setOf("a"))
        assertTrue(settings.value.defaultRelationGraphView("p").graphPos.isEmpty())
        assertEquals(2, writes.size)
    }

    @Test fun migratingANamedViewAgainDoesNotReviveItsTombstone() = exercise { repo ->
        val named = RelationGraphNamedView("v", "会盟")
        val old = Settings(relationGraphViewSets = mapOf("p" to RelationGraphViewSet("v", listOf(named))))
        val next = migrateRelationGraphViews(old)
        assertEquals("会盟", repo.getRelationView("v")?.name)
        assertEquals("v", next.relationGraphViewSets.getValue("p").activeViewId)
        repo.delete("v")
        migrateRelationGraphViews(old)
        assertTrue(requireNotNull(repo.rawItem("v")).deleted)
        assertNull(repo.getRelationView("v"))
    }
}
