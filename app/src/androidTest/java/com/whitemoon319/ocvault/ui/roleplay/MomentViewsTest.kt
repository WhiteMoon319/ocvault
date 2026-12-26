package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.timeline.EventDetails
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MomentViewsTest {
    @get:Rule val compose = createComposeRule()
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("meet", day, "两国会盟", note = "议定条款")
    private val letter = TimelineEvent("letter", day, "收到密信", note = "来信原文", causeIds = listOf("meet"))
    private val axis = Timeline("p", events = listOf(meet, letter))
    private val ordered = DayIndex(axis).preview(day, listOf(listOf("meet"), listOf("letter")))!!

    @Test fun causeAndEffectLinksFollowTheSourceAndReturn() {
        compose.setContent { OcTheme { EventDetails(ordered, emptyList(), "meet") {} } }
        compose.onNodeWithText("议定条款").assertIsDisplayed()
        compose.onNodeWithText("收到密信 · #letter").performScrollTo().performClick()
        compose.onNodeWithText("来信原文").assertIsDisplayed()
        compose.onNodeWithText("两国会盟 · #meet").performScrollTo().performClick()
        compose.onNodeWithText("议定条款").assertIsDisplayed()
    }

    @Test fun selectingTheFirstButtonOfAnUnorderedDayNeverReturnsAnEventId() {
        var result: SliceAnchor? = null
        compose.setContent { OcTheme { MomentPicker(axis, null, {}) { result = it } } }
        compose.onNodeWithText("收到密信 · #letter").assertExists()
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasScrollToIndexAction()))[0].performClick()
        compose.runOnIdle { assertEquals(SliceAnchor(day, true), result) }
    }
}
