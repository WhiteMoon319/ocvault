package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemEntity
import java.time.ZoneId
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManuscriptRoomTest {
    private fun withVault(block: suspend (VaultRepo, AppDb) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db, "author")
            repo.saveProject(Project("p", "会盟"))
            block(repo, db)
        } finally { db.close() }
    }

    private val article = Article("letter", "p", "密信", "昨稿")
    private val draft = PendingEvent("draft", "收到密信")
    private val card = ChapterScene("scene", "灯下", eventId = draft.id)
    private val axis = Timeline("p", pendingEvents = listOf(draft))
    private val date = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 15)

    @Test fun onePromotionResolvesBothScenesWithoutResavingChapters() = withVault { repo, _ ->
        repo.saveTimeline(axis)
        val a = article.copy(scenes = listOf(card))
        assertTrue(repo.appendChapter(a)); assertTrue(repo.appendChapter(a.copy(id = "other")))
        val articles = listOf("letter", "other").map { repo.getArticle(it)!! }
        val change = PendingEdit(repo.loadTimeline("p"), draft, draft, date)
        assertNotNull(repo.editPending(change)); assertNull(repo.editPending(change))
        val live = repo.loadTimeline("p")
        assertTrue(live.pendingEvents.isEmpty()); assertEquals(date, live.events.single().stamp)
        assertEquals(articles, articles.map { repo.getArticle(it.id) })
        assertEquals(articles, ChapterTimeline(live).byEvent(articles)[draft.id])
    }

    @Test fun staleTimelinePreviewAndMissingOrDeletedSourcesCannotBeWritten() = withVault { repo, db ->
        repo.saveTimeline(axis)
        val before = repo.loadTimeline("p")
        val rename = draft.copy(title = "新标题")
        assertNotNull(repo.editPending(PendingEdit(before, draft, rename)))
        assertNull(repo.editPending(PendingEdit(before, draft, draft, date)))
        assertEquals(rename, repo.loadTimeline("p").pendingEvents.single())
        repo.saveOc(Oc("oc", "p", "甲"))
        db.items().tombstone(repo.uid, "oc", 10)
        for (invalid in listOf(card.copy(viewpointId = "oc"), card.copy(eventId = "unknown"),
            card.copy(quote = DialogueSource(true, "room", "line", "missing")))) {
            assertFalse(repo.appendChapter(article.copy(scenes = listOf(invalid))))
        }
        assertNull(repo.getArticle(article.id))
    }

    @Test fun milestonesAndCopiesRespectBothLiveArticleAndSelectedVersion() = withVault { repo, db ->
        val history = repo.bodyArchive
        assertTrue(repo.appendChapter(article))
        val old = repo.getArticle(article.id)!!
        assertTrue(history.mark(old, "第一稿"))
        val slots = history.list(old)!!
        assertEquals(2, slots.size)
        val mark = history.read(old, slots.single { it.label == "第一稿" }.slot)!!
        val current = repo.updateChapter(old, old.copy(body = "今稿"))!!
        assertNull(history.restore(old, mark, null))
        assertNull(history.restore(current, mark.copy(body = "改过的预览"), null))
        assertNull(history.restore(current, mark.copy(ownerUid = "other"), "副本"))
        assertTrue(db.bodyVersions().list("other", old.id, old.projectId).isEmpty())
        val copy = history.restore(current, mark, "（副本）")!!
        assertNotEquals(old.id, copy.id); assertNull(copy.workId); assertEquals(old.body, copy.body)
        assertEquals(current, repo.getArticle(article.id))
        val restored = history.restore(current, mark, null)!!
        assertEquals(current.copy(body = old.body, updatedAt = restored.updatedAt), restored)
        val safety = history.list(restored)!!.single { it.slot.startsWith("before:") }
        assertEquals("今稿", history.read(restored, safety.slot)?.body)
        assertTrue(history.remove(restored, mark)); assertNull(history.restore(restored, mark, "副本"))
    }

    @Test fun renamingALegacyChapterBeforeWritingKeepsYesterdaysBodyForAnIndependentCopy() = withVault { repo, db ->
        val then = nowMs() - 2L * 86_400_000L
        val legacy = """{"id":"letter","projectId":"p","title":"密信","body":"昨稿"}"""
        db.items().upsert(ItemEntity(repo.uid, article.id, Kind.Article.wire, payload = legacy, clientUpdatedAt = then))
        val original = repo.getArticle(article.id)!!
        val old = original.daily(repo.uid, ZoneId.systemDefault())
        val history = repo.bodyArchive
        assertTrue(history.list(original)!!.isEmpty())
        val renamed = repo.updateChapter(original, original.copy(title = "新题"))!!
        assertEquals(listOf(old.slot), history.list(renamed)!!.map { it.slot })
        val current = repo.updateChapter(renamed, renamed.copy(body = "今稿"))!!
        assertEquals(2, history.list(current)!!.size)
        assertEquals(old, history.read(current, old.slot))
        val copy = history.restore(current, old, "（副本）")!!
        assertEquals("昨稿", copy.body)
        assertEquals(current, repo.getArticle(current.id))
    }

    @Test fun deletingTheOnlyDayPreventsBackfillAfterRestartButAllowsNewWriting() = withVault { repo, db ->
        assertTrue(repo.appendChapter(article))
        val first = repo.getArticle(article.id)!!
        val history = repo.bodyArchive
        val day = history.read(first, history.list(first)!!.single().slot)!!
        assertTrue(history.remove(first, day))
        assertFalse(history.remove(first, day))
        val row = db.items().get(repo.uid, article.id)!!
        db.items().upsert(row.copy(clientUpdatedAt = nowMs() - 2L * 86_400_000L))
        val reopened = VaultRepo(db, repo.uid)
        val old = reopened.getArticle(article.id)!!
        assertNotEquals(day.slot, old.daily(repo.uid, ZoneId.systemDefault()).slot)
        val renamed = reopened.updateChapter(old, old.copy(title = "另题"))!!
        val archive = reopened.bodyArchive
        assertTrue(archive.list(renamed)!!.isEmpty())
        assertNull(archive.read(renamed, day.slot))
        for (heading in db.bodyVersions().list(repo.uid, article.id, article.projectId)) {
            assertNull(archive.read(renamed, heading.slot))
            assertEquals("", db.bodyVersions().read(repo.uid, article.id, article.projectId, heading.slot)?.body)
        }
        val next = reopened.updateChapter(renamed, renamed.copy(body = "新稿"))!!
        assertEquals("新稿", archive.read(next, archive.list(next)!!.single().slot)?.body)
    }

    @Test fun deletedLegacyDayStaysGoneThroughReorderWithOnlyMilestonesLeft() = withVault { repo, db ->
        val time = nowMs() - 3L * 86_400_000L
        val json = """{"id":"letter","projectId":"p","title":"密信","body":"昨稿"}"""
        db.items().upsert(ItemEntity(repo.uid, article.id, Kind.Article.wire, payload = json, clientUpdatedAt = time))
        val old = repo.getArticle(article.id)!!
        val history = repo.bodyArchive
        history.record(null, old)
        val day = old.daily(repo.uid, ZoneId.systemDefault())
        assertTrue(history.mark(old, "第一稿")); assertTrue(history.mark(old, "第一稿"))
        assertTrue(history.remove(old, day))
        val moved = repo.updateChapter(old, old.copy(order = 3))!!
        val marks = history.list(moved)!!
        assertEquals(2, marks.size)
        assertTrue(marks.all { it.label == "第一稿" })
        assertNotEquals(marks[0].slot, marks[1].slot)
        val one = history.read(moved, marks[0].slot)!!
        assertTrue(history.remove(moved, one))
        assertEquals(marks[1], history.list(moved)!!.single())
        val current = repo.updateChapter(moved, moved.copy(body = "新稿"))!!
        assertNull(history.read(current, day.slot))
        assertEquals(2, history.list(current)!!.size)
        assertEquals("昨稿", history.read(current, marks[1].slot)?.body)
    }

    @Test fun metadataChangesAndTrashNeverReplaceTheLastBodyOrResurrectTheArticle() = withVault { repo, db ->
        assertTrue(repo.appendChapter(article))
        val current = repo.getArticle(article.id)!!
        val history = repo.bodyArchive
        val slot = history.list(current)!!.single().slot
        val entry = history.read(current, slot)!!
        val renamed = repo.updateChapter(current, current.copy(title = "改题"))!!
        assertEquals(entry, history.read(renamed, slot))
        db.items().tombstone(repo.uid, renamed.id, nowMs())
        assertNull(history.read(renamed, slot)); assertFalse(history.mark(renamed, "草稿"))
        assertNull(history.restore(renamed, entry, null)); assertNull(repo.getArticle(article.id))
        assertEquals(entry, db.bodyVersions().read(repo.uid, article.id, "p", slot))
    }
}
