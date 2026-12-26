package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.Article
import org.junit.Assert.*
import org.junit.Test

class ArticleSavesTest {
    private val original = Article("one", "p", "信", "密信未焚", updatedAt = 1)
    private val cut = original.copy(body = "密信")
    private val third = original.copy(body = "密信已焚")

    private inner class Editor {
        val saves = ArticleSaves().apply { reset(original) }
        var draft = cut
        var recovered: Article? = null
        var opened = false
        var opening = false
        val requests = mutableListOf<Pair<Article, (Article?) -> Unit>>()
        fun send(preview: Boolean = false) {
            if (preview) opening = true
            saves.submit(draft, preview, { a, done -> requests.add(a to done) }, { draft },
                { opening = false }, { draft = it; opened = preview }, { recovered = it })
        }
        fun finish(ok: Boolean = true) {
            val (a, done) = requests.removeAt(0)
            done(if (ok) a.copy(updatedAt = 2) else null)
        }
    }

    @Test fun undoOrTypingWinsBeforeOrAfterPreviewReturns() {
        for (exitFirst in listOf(true, false)) for (next in listOf(original, third)) with(Editor()) {
            send(preview = true)
            draft = next
            assertNotEquals(saves.target, draft)
            if (exitFirst) send()
            finish()
            assertFalse(opened || opening)
            assertEquals(next, draft)
            assertEquals(cut.body, saves.committed?.body)
            send(); send()
            assertEquals(next, requests.single().first)
            finish()
            assertEquals(next.body, saves.committed?.body)
            assertEquals(draft, saves.target)
            assertNull(recovered)
        }
    }

    @Test fun onlyMatchingSuccessOpensAndStaleCallbacksCannotRollBackInput() = with(Editor()) {
        send(); send(preview = true)
        finish()
        assertTrue(opening); assertFalse(opened)
        finish()
        assertTrue(opened); assertFalse(opening)
        assertEquals(saves.committed, draft)
        send()
        assertTrue(requests.isEmpty())
    }

    @Test fun previousRequestFailureDoesNotReplaceTheQueuedUndoOrItsResult() = with(Editor()) {
        send(preview = true)
        draft = original
        send()
        finish(false)
        assertNull(recovered)
        assertEquals(original, saves.target)
        finish()
        assertEquals(original.body, saves.committed?.body)
        assertNull(recovered)
        assertFalse(opening || opened)
    }

    @Test fun failureRecoversLatestInputEvenWhenExitRunsBeforeTheCallback() {
        for (exitFirst in listOf(true, false)) with(Editor()) {
            send(preview = true)
            draft = third
            if (exitFirst) send()
            finish(false)
            if (exitFirst) finish(false)
            assertFalse(opening || opened)
            assertEquals(third, recovered)
            assertEquals(original, saves.target)
        }
    }
}
