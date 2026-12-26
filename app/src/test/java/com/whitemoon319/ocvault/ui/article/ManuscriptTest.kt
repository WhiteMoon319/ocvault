package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.daily
import com.whitemoon319.ocvault.data.repo.restoredCopy
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ManuscriptTest {
    private val hidden = "author-private"
    private val quote = DialogueSource(true, "chat", "line", hidden)
    private val scene = ChapterScene(title = hidden, place = hidden, viewpointId = "a", eventId = "later", note = hidden, quote = quote)
    private val article = Article("A", "p", title = "序章", body = "信在何处", workId = "book", book = "上卷", order = 1,
        chapterOutline = hidden, scenes = listOf(scene), linkedOcIds = listOf("a"), linkedWorldIds = listOf("city"))
    private val middle = article.copy(id = "B", title = "略过", order = 2, body = "不要输出")
    private val end = article.copy(id = "C", title = "结局", book = "下卷", order = 0, body = "终有回音")
    private val work = StoryWork(id = "book", title = "书", volumes = listOf(Volume("上卷"), Volume("下卷")))
    private val manuscript = listOf(end, middle, article).inManuscriptOrder(work.volumes)
    private val axis = Timeline("p", pendingEvents = listOf(PendingEvent("later", "未定")))

    @Test fun allFormatsUseCheckedDirectoryOrderAndExcludePrivateMaterial() {
        val preview = ExportSelection(null, manuscript, excluded = setOf("B"))
        val selected = preview.selected
        assertEquals(listOf(article, end), selected)
        val doc = ZipInputStream(docxOfAll(selected).inputStream()).use { zip ->
            while (requireNotNull(zip.nextEntry).name != "word/document.xml") zip.closeEntry()
            zip.readBytes().decodeToString()
        }
        for (result in listOf(textOfAll(selected), markdownOfAll(selected), doc)) {
            assertFalse(hidden in result); assertFalse(middle.body in result); assertFalse(middle.title in result)
            assertTrue(article.body in result); assertTrue(end.body in result)
            assertTrue(result.indexOf(article.body) < result.indexOf(end.body))
            assertTrue(result.indexOf(article.book) < result.indexOf(end.book))
        }
    }

    @Test fun staleSelectionCannotSilentlyExportNewWordsOrNewDirectory() {
        val preview = ExportSelection("a", listOf(article), manuscript)
        assertTrue(preview.matches("a", listOf(article), manuscript))
        assertFalse(preview.matches(null, listOf(article), manuscript))
        assertFalse(preview.matches("a", listOf(article), manuscript.reversed()))
        assertFalse(preview.matches("a", listOf(article.copy(body = "修订")), manuscript))
        assertTrue(preview.copy(excluded = setOf(article.id)).selected.isEmpty())
    }

    @Test fun checksUseFullBookAndDistinguishIntentionalFlashbacksFromBrokenReferences() {
        val clue = WorkClue(title = "信", setupId = "C", payoffId = "A")
        fun inspect(c: WorkClue) = manuscriptCheck(work.copy(clues = listOf(c)), manuscript, axis, setOf("a"), setOf("city"),
            emptyList(), setOf(quote)).map { it.issue }
        assertTrue(ManuscriptIssue.Early in inspect(clue))
        assertTrue(inspect(clue.copy(intentionalReverse = true)).all { it == ManuscriptIssue.Pending })
        assertTrue(ManuscriptIssue.MissingChapter in inspect(clue.copy(setupId = "gone", intentionalReverse = true)))
        assertTrue(ManuscriptIssue.Unresolved in inspect(clue.copy(payoffId = null)))
        assertEquals(3, inspect(clue).count { it == ManuscriptIssue.Pending })
    }

    @Test fun checksIncludeManualWorkSourcesAndAmbiguousCalendarReferences() {
        val book = work.copy(ocIds = listOf("a"), eventIds = listOf("meet"))
        val date = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
        val timeline = axis.copy(events = listOf(TimelineEvent("meet", date, "会盟")))
        fun inspect(t: Timeline, people: Set<String>, chapters: List<Article> = emptyList()) =
            manuscriptCheck(book, chapters, t, people, emptySet(), emptyList(), emptySet()).map { it.issue }.toSet()
        assertEquals(setOf(ManuscriptIssue.MissingEvent, ManuscriptIssue.MissingPerson), inspect(axis, emptySet()))
        val chapter = Article(projectId = "p", workId = book.id, title = "回忆", body = "盟书", eventId = "meet")
        assertTrue(inspect(timeline, setOf("a"), listOf(chapter)).isEmpty())
        val ambiguous = timeline.copy(eras = timeline.eras + timeline.eras.first())
        assertEquals(setOf(ManuscriptIssue.InvalidOrder), inspect(ambiguous, setOf("a"), listOf(chapter)))
        val legacy = chapter.copy(eventId = null, stamp = date)
        assertEquals(setOf(ManuscriptIssue.InvalidOrder), inspect(ambiguous, setOf("a")))
        assertEquals(setOf(ManuscriptIssue.InvalidOrder, ManuscriptIssue.MissingEvent), inspect(ambiguous, setOf("a"), listOf(legacy)))
        assertEquals(listOf(ManuscriptIssue.MissingEvent), manuscriptCheck(book.copy(eventIds = emptyList()), listOf(legacy),
            ambiguous, setOf("a"), emptySet(), emptyList(), emptySet()).map { it.issue })
    }

    @Test fun reportsBrokenSourcesWithoutTreatingAnUnloadedQuoteAsRevoked() {
        val a = article.copy(body = " ", title = "", eventId = "missing")
        fun inspect(quotes: Set<DialogueSource>?) = manuscriptCheck(work, listOf(a, a.copy(projectId = "other")), axis,
            emptySet(), emptySet(), emptyList(), quotes).map { it.issue }.toSet()
        assertFalse(ManuscriptIssue.MissingQuote in inspect(null))
        assertEquals(setOf(ManuscriptIssue.Empty, ManuscriptIssue.Untitled, ManuscriptIssue.MissingEvent,
            ManuscriptIssue.MissingWorld, ManuscriptIssue.MissingPerson, ManuscriptIssue.Pending, ManuscriptIssue.MissingQuote), inspect(emptySet()))
    }

    @Test fun dailyDraftUsesLocalCalendarAndRecoveredCopyNeverEntersTheOriginalDirectory() {
        val zone = ZoneId.of("Asia/Shanghai")
        val time = Instant.parse("2026-12-25T15:59:59Z").toEpochMilli()
        val first = article.copy(updatedAt = time).daily("owner", zone)
        val second = article.copy(updatedAt = time + 999, body = "改稿").daily("owner", zone)
        val last = article.copy(updatedAt = time + 1000).daily("owner", zone)
        assertEquals(first.slot, second.slot); assertNotEquals(first.body, second.body); assertNotEquals(first.slot, last.slot)
        assertEquals("day:2026-12-26", last.slot)
        val copy = article.restoredCopy(second.body, "（副本）")
        assertNotEquals(article.id, copy.id); assertNull(copy.workId); assertEquals("", copy.book)
        assertTrue(copy.scenes.isEmpty()); assertEquals(second.body, copy.body); assertEquals("信在何处", article.body)
    }

    @Test fun compareHandlesInsertionDeletionAndEmojiWithACommonSurrogate() {
        assertEquals("" to "密", changedText("来信", "来密信"))
        assertEquals("密" to "", changedText("来密信", "来信"))
        assertEquals("" to "", changedText("信", "信"))
        assertEquals("😀" to "😃", changedText("甲😀乙", "甲😃乙"))
        assertEquals("a" to "", changedText("a".repeat(75000), "a".repeat(74999)))
    }
}
