package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.DateReviewSource
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.ui.TimelineEditor
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.theme.OcTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DateRevisionDialogTest {
    @get:Rule val compose = createComposeRule()
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("meet", ten, "两国会盟")
    private val letter = TimelineEvent("letter", ten, "收到密信")
    private val axis = Timeline("p", events = listOf(meet, letter))
    private val chapter = Article("chapter", "p", "旧稿", "原文", eventId = meet.id)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val current = MutableStateFlow(axis)
    private var page by mutableStateOf("trial")
    private fun waitFor(matcher: SemanticsMatcher) = compose.waitUntil(timeoutMillis = 15000) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
    private fun waitForClose() = compose.waitUntil(timeoutMillis = 15000) {
        compose.onAllNodes(hasTestTag("review-confirm")).fetchSemanticsNodes().isEmpty() && page == "closed"
    }
    private fun click(tag: String) {
        val target = hasClickAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))
        waitFor(target)
        compose.onNode(target).assertIsEnabled().performClick()
    }
    private fun withArchive(test: (VaultRepo) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        val repo = VaultRepo(db, "author")
        val source = DateReviewSource(db, repo.uid)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val editor = TimelineEditor(repo, scope, current)
        try {
            runBlocking {
                repo.saveProject(Project(id = "p", name = "潮汐来信"))
                repo.saveTimeline(axis)
                repo.saveArticle(chapter, false)
            }
            compose.setContent {
                OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                    val live by current.collectAsState()
                    when (page) {
                        "trial" -> DateReviewDialog(source, live, meet.id, emptyList(), emptyList(), editor) { page = "closed" }
                        "history" -> DateHistoryDialog(live, { page = "closed" }) { page = it.id }
                        "closed" -> Unit
                        else -> DateReviewDialog(source, live, meet.id, emptyList(), emptyList(), editor, page) { page = "closed" }
                    }
                } }
            }
            click("review-date")
            compose.onNodeWithTag("review-day").performTextReplacement("12")
            click("review-preview")
            click("review-next")
            waitFor(hasTestTag("review-confirm"))
            assertEquals(axis, runBlocking { repo.loadTimeline("p") })
            test(repo)
        } finally {
            compose.runOnIdle { page = "closed" }
            compose.waitForIdle()
            scope.cancel()
            db.close()
        }
    }

    @Test fun explicitSaveAndHistoryUndoKeepEditedChapter() = withArchive { repo ->
        click("review-back")
        click("review-next")
        click("review-confirm")
        waitForClose()
        assertEquals(12, current.value.events.first().stamp.day)
        assertEquals(letter, current.value.events.last())
        assertEquals(current.value, runBlocking { repo.loadTimeline("p") })
        runBlocking { repo.saveArticle(chapter.copy(body = "后写正文"), false) }
        compose.runOnIdle { page = "history" }
        click("revision-undo")
        click("review-next")
        assertEquals(12, runBlocking { repo.loadTimeline("p").events.first().stamp.day })
        click("review-confirm")
        waitForClose()
        assertEquals(ten, current.value.events.first().stamp)
        assertEquals(letter, current.value.events.last())
        assertEquals("后写正文", runBlocking { repo.getArticle(chapter.id)!!.body })
        assertNotNull(current.value.dateRevisions.single().undoneAt)
        compose.runOnIdle { page = "history" }
        waitFor(hasTestTag("revision-list"))
        compose.onNodeWithTag("revision-undo").assertDoesNotExist()
    }

    @Test fun newRelationWhileConfirmingInvalidatesApprovalAndKeepsChosenDay() = withArchive { repo ->
        runBlocking { repo.saveRelation(Relation("r", "p", "a", "b", startEventId = meet.id, until = ten.copy(day = 11))) }
        waitFor(hasText(context.getString(R.string.rev_check_changed)))
        compose.onNodeWithTag("review-confirm").assertDoesNotExist()
        click("review-back")
        waitFor(hasTestTag("review-ready"))
        compose.onNodeWithTag("review-list").performScrollToNode(hasTestTag("review-Blocked"))
        compose.onNodeWithTag("review-Blocked").assertIsDisplayed()
        compose.onNodeWithTag("review-next").assertDoesNotExist()
        click("review-close")
        assertEquals(axis, runBlocking { repo.loadTimeline("p") })
    }

    @Test fun remoteMoveStopsConfirmationUntilRecheckedAgainstNewDate() = withArchive { repo ->
        val remote = axis.copy(events = listOf(meet.copy(stamp = ten.copy(day = 14)), letter))
        runBlocking { repo.saveTimeline(remote) }
        waitFor(hasText(context.getString(R.string.rev_stale)))
        compose.onNodeWithTag("review-confirm").assertDoesNotExist()
        click("review-recheck")
        click("review-next")
        assertEquals(remote, current.value)
        assertEquals(remote, runBlocking { repo.loadTimeline("p") })
        click("review-confirm")
        waitForClose()
        val saved = runBlocking { repo.loadTimeline("p") }
        assertEquals(14, saved.dateRevisions.single().before.day)
        assertEquals(12, saved.events.first().stamp.day)
    }
}
