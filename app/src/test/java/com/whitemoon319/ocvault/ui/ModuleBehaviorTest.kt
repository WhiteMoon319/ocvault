package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.net.ApiException
import com.whitemoon319.ocvault.data.net.QuizQuestion
import com.whitemoon319.ocvault.data.repo.reorderedArticles
import com.whitemoon319.ocvault.ui.article.docxOfAll
import com.whitemoon319.ocvault.ui.article.markdownOfAll
import com.whitemoon319.ocvault.ui.article.textOfAll
import com.whitemoon319.ocvault.ui.quiz.AnswerDraftKey
import com.whitemoon319.ocvault.ui.timeline.validStampInput
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ModuleBehaviorTest {
    @Test fun dragKeepsHiddenSlotsAndOtherVolumes() {
        val all = (0..4).map { Article(id = "$it", order = it, book = "Z") } +
            Article(id = "other", book = "A")
        val changes = reorderedArticles(all, listOf("3", "1", "other"))
        assertEquals(mapOf("3" to 1, "1" to 3), changes.associate { it.id to it.order })
        assertTrue(reorderedArticles(all, listOf("1", "3")).isEmpty())
    }

    @Test fun sortResolvesPreviouslyTiedRanks() {
        val all = (1..3).map { Article(id = "$it", updatedAt = it.toLong()) }
        val updates = reorderedArticles(all, listOf("1", "3")).associateBy { it.id }
        assertEquals(listOf("1", "2", "3"), all.map { updates[it.id] ?: it }.sortedBy { it.order }.map { it.id })
    }

    @Test fun allFormatsKeepDisplayedVolumeOrder() {
        val articles = listOf(Article(book = "Z", title = "first-entry"), Article(book = "A", title = "last-entry"))
        val document = ZipInputStream(docxOfAll(articles).inputStream()).use { zip ->
            while (checkNotNull(zip.nextEntry).name != "word/document.xml") zip.closeEntry()
            zip.readBytes().decodeToString()
        }
        for (text in listOf(textOfAll(articles), markdownOfAll(articles), document)) {
            assertTrue(text.indexOf("first-entry") >= 0)
            assertTrue(text.indexOf("last-entry") > text.indexOf("first-entry"))
        }
    }

    @Test fun quizDraftBelongsToQuestionCharacterProjectAndDay() {
        val key = AnswerDraftKey("p", "today", "q", null, "oc")
        val keys = setOf(key, key.copy(projectId = "b"), key.copy(date = "tomorrow"),
            key.copy(questionId = "q2"), key.copy(ocId = null),
            key.copy(questionId = null, generated = QuizQuestion(text = "q")))
        assertEquals(6, keys.size)
    }

    @Test fun apiKeyErrorDoesNotExpireCloudLogin() {
        assertFalse(ApiException(401, "invalid_api_key", "").isUnauthorized)
        assertFalse(ApiException(401, "no_key", "").isUnauthorized)
        assertTrue(ApiException(401, "unauthorized", "").isUnauthorized)
    }

    @Test fun partialDatesDoNotSilentlyChangeInvalidInput() {
        assertTrue(validStampInput("618", "", ""))
        assertTrue(validStampInput("618", "10", "0"))
        assertFalse(validStampInput("", "1", "1"))
        assertFalse(validStampInput("618", "13", "1"))
        assertFalse(validStampInput("618", "", "4"))
        assertFalse(validStampInput("618", "1", "32"))
    }

    @Test fun rejectOverflowInBothYearAndEraOffset() {
        assertFalse(validStampInput(Long.MAX_VALUE.toString(), "", ""))
        val era = com.whitemoon319.ocvault.data.model.Era("e", "late", Long.MAX_VALUE)
        assertFalse(validStampInput("2", "1", "1", listOf(era), "e"))
        assertFalse(validStampInput("2", "1", "1", listOf(era), "missing"))
    }

    @Test fun generatedDraftRequiresItsOriginalProjectAndDay() {
        val drafts = com.whitemoon319.ocvault.ui.quiz.AnswerDrafts()
        val selected = AnswerDraftKey("p", "today", null, QuizQuestion(text = "AI"), "oc")
        drafts.select(selected)
        drafts.edit(selected, "kept")
        assertEquals(selected, drafts.current("p", "today", "local"))
        assertNull(drafts.current("p", "tomorrow", "local").generated)
        assertNull(drafts.current("other", "today", "local").ocId)
        assertEquals(listOf(selected), drafts.unfinished("p", "today"))
        assertTrue(drafts.unfinished("other", "today").isEmpty())
    }

    @Test fun quizDraftClearsOnlyAfterSuccessfulWriteAndNeverTwice() = kotlinx.coroutines.runBlocking {
        val drafts = com.whitemoon319.ocvault.ui.quiz.AnswerDrafts()
        val key = AnswerDraftKey("p", "today", "q", null, "oc")
        drafts.select(key)
        drafts.edit(key, "first")
        drafts.submit(key, "first") { error("disk") }
        assertEquals(key, drafts.failed)
        assertEquals("first", drafts[key])
        drafts.submit(key, "first") { false }
        assertEquals("first", drafts[key])
        var writes = 0
        drafts.submit(key, "first") {
            drafts.submit(key, "first") { writes++; true }
            drafts.edit(key, "new draft")
            writes++
            true
        }
        assertEquals(1, writes)
        assertEquals("new draft", drafts[key])
        drafts.submit(key, "new draft") { true }
        assertNull(drafts.pending)
        assertNull(drafts.failed)
        assertEquals("", drafts[key])
        assertNull(drafts.current("p", "today", "q").ocId)
    }
}
