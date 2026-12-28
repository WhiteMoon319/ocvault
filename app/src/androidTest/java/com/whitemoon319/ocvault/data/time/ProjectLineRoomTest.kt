package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectLineRoomTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val end = Outcome("海上升起了月亮", false, false, false)
    private val event = TimelineEvent(title = "出海", stamp = Stamp(year = 18))
    private val axis = Timeline("harbor", events = listOf(event))
    private fun vault(block: suspend (ProjectLineStore, VaultRepo, AppDb) -> Unit) = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db)
            repo.saveProject(Project(id = axis.projectId, name = "港口"))
            repo.saveTimeline(axis)
            block(ProjectLineStore(db, repo.uid), repo, db)
        } finally { db.close() }
    }

    @Test fun openAndEditDoNotEnterOriginalDataOrDirtyQueue() = vault { store, repo, db ->
        val originals = db.items().exportIds(repo.uid).associateWith { repo.rawItem(it) }
        val before = repo.dirtyIds()
        val book = store.load(axis.projectId)
        val fork = store.fork(book, axis, event, false, "航线")
        val next = store.event(fork, null, TimelineEvent(stamp = fork.active.nextStamp(), title = "靠岸"))
        val saved = store.write(next, end)
        assertEquals(2, saved.active.axis(axis).events.size)
        assertEquals(originals, db.items().exportIds(repo.uid).associateWith { repo.rawItem(it) })
        assertEquals(before, repo.dirtyIds())
        assertEquals(saved, ProjectLineStore(db, repo.uid).load(axis.projectId))
        val other = VaultRepo(db, "other")
        other.saveProject(Project(id = axis.projectId, name = "另一企划"))
        assertEquals(book, ProjectLineStore(db, other.uid).load(axis.projectId))
        repo.saveProject(Project(id = "second", name = "另一企划"))
        assertEquals(1, store.load("second").lines.size)
    }

    @Test fun staleDialogAndLateSelectionNeverOverwriteDrafts() = vault { store, repo, _ ->
        val book = store.load(axis.projectId)
        val branch = store.fork(book, axis, event, true, "未出海")
        val selected = store.select(branch, book.selected)
        assertTrue(runCatching { store.write(branch, end) }.exceptionOrNull() is TrialConflict)
        val written = store.write(selected, end)
        assertTrue(runCatching { store.select(selected, branch.selected) }.exceptionOrNull() is TrialConflict)
        assertEquals(written, store.load(axis.projectId))
        repo.saveTimeline(axis.copy(events = listOf(event.copy(title = "新标题"))))
        assertTrue(runCatching { store.fork(written, axis, event, true, "旧标题") }.exceptionOrNull() is TrialConflict)
        assertEquals(written, store.load(axis.projectId))
        repo.deleteProject(axis.projectId)
        assertTrue(runCatching { store.write(written, end) }.exceptionOrNull() is TrialConflict)
    }

    @Test fun existingProjectCollisionCannotPartiallyCopyTheSample() = vault { store, repo, _ ->
        repo.saveOc(Oc(id = "a", projectId = axis.projectId, name = "不能覆盖"))
        val before = repo.rawItem("a")
        assertTrue(runCatching { store.addSample(Treaty.initial(), null) }.isFailure)
        assertEquals(before, repo.rawItem("a"))
        assertNull(repo.rawItem(Treaty.project))
        assertNull(repo.rawItem("timeline-${Treaty.project}"))
    }

    @Test fun oldTrialStaysReadableAfterNewBranchChangesAndDatabaseReopen() = runBlocking<Unit> {
        val file = "project-lines-${newId()}.db"
        fun open() = Room.databaseBuilder(context, AppDb::class.java, file).build()
        val book = Treaty.initial().fork("未寄", Treaty.defaultCut)
        val edited = book.write(book.tracks.last(), end)
        try {
            val first = open()
            val expected = try {
                val store = ProjectLineStore(first, "preview")
                val saved = store.addSample(edited, edited.tracks.last().id)
                assertEquals(edited.tracks.last().versions, saved.active.versions)
                val next = store.write(saved, end.copy(text = "明灯未灭"))
                assertTrue(runCatching { store.addSample(edited, null) }.isFailure)
                next
            } finally { first.close() }
            val second = open()
            try { assertEquals(expected, ProjectLineStore(second, "preview").load(Treaty.project)) }
            finally { second.close() }
            assertEquals(1, edited.tracks.last().versions.size)
        } finally { context.deleteDatabase(file) }
    }
}
