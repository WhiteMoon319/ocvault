package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.theme.OcTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DateReviewDialogTest {
    @get:Rule val compose = createComposeRule()
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("meet", ten, "两国会盟")
    private val letter = TimelineEvent("letter", ten, "收到密信", note = "原来信件", causeIds = listOf(meet.id))
    private val axis = Timeline("p", events = listOf(meet, letter))
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun waitFor(matcher: SemanticsMatcher) = compose.waitUntil(timeoutMillis = 10000) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun incompleteAndUnchangedDatesCannotPreviewThenCancelLeavesTheOriginal() {
        val shown = mutableStateOf(true)
        val chapter = Article("chapter", "p", "旧稿", "原文", eventId = meet.id)
        val data = DateSources(axis, chapters = listOf(chapter))
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                if (shown.value) DateTrial(data, meet, emptyList(), emptyList()) { shown.value = false }
            } }
        }
        compose.onNodeWithTag("review-date").performClick()
        val preview = compose.onNodeWithTag("review-preview")
        preview.assertIsNotEnabled()
        val day = compose.onNodeWithTag("review-day")
        day.performTextClearance()
        preview.assertIsNotEnabled()
        day.performTextReplacement("12")
        preview.assertIsEnabled().performClick()
        waitFor(hasTestTag("review-ready"))
        compose.onNodeWithTag("review-list").performScrollToNode(hasTestTag("review-Blocked"))
        compose.onNodeWithTag("review-Blocked").assertIsDisplayed()
        val list = compose.onNodeWithTag("review-list")
        list.performScrollToNode(hasText("旧稿", substring = true))
        compose.onNodeWithText("旧稿", substring = true).assertIsDisplayed()
        list.performScrollToNode(hasTestTag("review-Blocked"))
        val cause = hasText(context.getString(R.string.rev_cause), substring = true) and hasText("#letter", substring = true)
        list.performScrollToNode(cause)
        compose.onNode(cause).performClick()
        compose.onNodeWithText("原来信件").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.reign_close)) and !hasTestTag("review-close")).performClick()
        compose.onNodeWithTag("review-close").performClick()
        compose.onNodeWithTag("review-list").assertDoesNotExist()
        assertEquals(ten, data.axis.events.first().stamp)
        assertEquals("原文", data.chapters.single().body)
    }

    @Test fun lostSourceEndsTheCheckAndClearsThePreviousReport() {
        val shown = mutableStateOf(true)
        val data = mutableStateOf(DateSources(axis))
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                if (shown.value) DateTrial(data.value, meet, emptyList(), emptyList()) { shown.value = false }
            } }
        }
        compose.onNodeWithTag("review-date").performClick()
        compose.onNodeWithTag("review-day").performTextReplacement("12")
        compose.onNodeWithTag("review-preview").performClick()
        waitFor(hasTestTag("review-ready"))
        compose.onNodeWithTag("review-list").performScrollToNode(hasTestTag("review-Blocked"))
        compose.onNodeWithTag("review-Blocked").assertIsDisplayed()
        compose.runOnIdle { data.value = DateSources(axis.copy(events = listOf(letter))) }
        waitFor(hasText(context.getString(R.string.rev_stale)))
        compose.onNodeWithTag("review-Blocked").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.rev_reading)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.rev_empty)).assertDoesNotExist()
        compose.onNodeWithTag("review-close").performClick()
        compose.onNodeWithTag("review-list").assertDoesNotExist()
    }

    @Test fun changedRoomSnapshotClosesAnOpenPickerAndRejectsTheOldPreview() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        val repo = VaultRepo(db, "preview")
        val shown = mutableStateOf(true)
        val source = DateReviewSource(db, "preview")
        try {
            runBlocking {
                repo.saveProject(Project(id = "p", name = "会盟"))
                repo.saveTimeline(axis)
            }
            compose.setContent {
                OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                    if (shown.value) DateReviewDialog(source, axis, meet.id, emptyList(), emptyList()) { shown.value = false }
                } }
            }
            waitFor(hasTestTag("review-date"))
            compose.onNodeWithTag("review-date").performClick()
            compose.onNodeWithTag("review-day").performTextReplacement("12")
            runBlocking { repo.saveTimeline(axis.copy(events = listOf(meet.copy(stamp = ten.copy(day = 14)), letter))) }
            waitFor(hasText(context.getString(R.string.rev_stale)))
            compose.onNodeWithTag("review-preview").assertDoesNotExist()
            compose.onNodeWithTag("review-date").assertDoesNotExist()
            assertEquals(14, runBlocking { repo.loadTimeline("p").events.first().stamp.day })
        } finally {
            compose.runOnIdle { shown.value = false }
            compose.waitForIdle()
            db.close()
        }
    }
}
