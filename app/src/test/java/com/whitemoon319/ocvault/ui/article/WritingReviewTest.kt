package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test

class WritingReviewTest {
    @Test fun sceneReviewUsesLatestChapterWithoutOverwritingCompetingProse() {
        val scene = ChapterScene("card", "会盟", place = "亭中")
        val base = Article("a", "p", "上", "原文", scenes = listOf(scene))
        val live = base.copy(body = "他处已改", updatedAt = 50, scenes = listOf(scene.copy(place = "江边")))
        assertEquals(live, live.reviewChapter(base, base))
        val reviewed = live.reviewChapter(base, base.copy(title = "新题"))!!
        assertEquals(live.copy(title = "新题"), reviewed)
        val next = reviewed.scenes.single().review(scene, scene.copy(title = "决裂"))
        assertEquals(scene.copy(title = "决裂", place = "江边"), next)
        assertNull(live.reviewChapter(base, base.copy(body = "本地已改")))
        assertNull(live.copy(projectId = "q").reviewChapter(base, base))
        assertNull(live.copy(id = "b").reviewChapter(base, base))
    }

    @Test fun conflictingFieldsRequireSeparateCardsAndACopyPreservesLocalInput() {
        val scene = ChapterScene("card", "灯下", place = "亭中")
        val a = Article("a", "p", "上", "我的正文", scenes = listOf(scene))
        val mine = scene.copy(title = "展信", note = "给乙")
        assertFalse(mine.conflictsWith(scene, mine))
        assertFalse(scene.copy(place = "江边").conflictsWith(scene, mine))
        assertTrue(scene.copy(title = "焚信").conflictsWith(scene, mine))
        val backup = a.withSceneDraft(scene to mine, "无题")
        assertEquals(a.copy(scenes = listOf(mine)), backup)
        val adding = a.withSceneDraft(null to mine.copy(title = ""), "无题")
        assertEquals("无题", adding.scenes.last().title)
        assertEquals(2, adding.scenes.distinctBy { it.id }.size)
        assertEquals(listOf(scene), a.scenes)
    }

    @Test fun pendingReviewRetainsLocalEditsAndRequiresAFreshPreview() {
        val draft = PendingEvent("letter", "密信", EventOrder("oath"))
        val date = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 12)
        val shown = Timeline("p", pendingEvents = listOf(draft), events = listOf(TimelineEvent("oath", date.copy(day = 9))))
        val newer = draft.copy(order = EventOrder("oath", "split"))
        val live = shown.copy(pendingEvents = listOf(newer), events = shown.events + TimelineEvent("split", date.copy(day = 14)))
        val reviewed = newer.review(draft, draft.copy(title = "灯下展信"))
        assertEquals(newer.copy(title = "灯下展信"), reviewed)
        assertNull(PendingEdit(shown, draft, draft, date).apply(live))
        assertNull(PendingEdit(live, newer, reviewed, date).apply(live))
        val saved = PendingEdit(live, newer, reviewed).apply(live)!!
        val dated = PendingEdit(saved, reviewed, reviewed, date).apply(saved)!!
        assertEquals(reviewed.title, dated.events.single { it.id == draft.id }.title)
        assertNull(PendingEdit(live, newer, null).apply(dated))
    }

    @Test fun localTextEditRetainsLatestReverseFlagAndEndpointChangeClearsIt() {
        val clue = WorkClue("secret", "密信", "藏匣", setupId = "C", payoffId = "A")
        val latest = clue.copy(intentionalReverse = true)
        val mine = clue.copy(text = "藏匣，交乙")
        val book = StoryWork("book", "书", clues = listOf(clue))
        val fresh = book.copy(clues = listOf(latest))
        assertNull(fresh.applyDraft(book, book.copy(clues = listOf(mine))))
        val reviewed = latest.reviewLinks(clue, mine).copy(text = mine.text)
        val result = fresh.applyDraft(fresh, fresh.copy(clues = listOf(reviewed)))!!
        assertEquals(mine.copy(intentionalReverse = true), result.clues.single())
        assertFalse(latest.reviewLinks(clue, mine.copy(payoffId = "B")).intentionalReverse)
        assertFalse(clue.reviewLinks(latest, latest).intentionalReverse)
        assertTrue(clue.reviewLinks(clue, latest).intentionalReverse)
    }

    @Test fun busyPickerAndWriterRejectASecondFileAndIgnoreLateResults() {
        val session = ExportSession()
        fun file(name: String) = ExportFile(name, "text/plain", { name.toByteArray() }, "ok", "fail")
        val first = file("one.txt")
        val second = file("two.txt")
        assertTrue(session.tryStart(first))
        assertFalse(session.tryStart(second))
        assertNull(session.cancel(second.id))
        assertSame(first, session.claim(first.id))
        assertNull(session.claim(first.id))
        assertNull(session.cancel(first.id))
        session.finish(second)
        assertTrue(session.busy)
        assertFalse(session.tryStart(second))
        session.finish(first)
        assertTrue(session.tryStart(second))
        assertNull(session.claim(first.id))
        assertNull(session.cancel(first.id))
        assertSame(second, session.cancel(second.id))
        assertFalse(session.busy)
    }
}
