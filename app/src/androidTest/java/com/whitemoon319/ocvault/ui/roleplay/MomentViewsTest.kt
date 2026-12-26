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

    @Test fun confirmationCancelAndStalePreviewNeverWrite() {
        val shown = androidx.compose.runtime.mutableStateOf(axis)
        val edit = DayOrderChange(axis, day, listOf(listOf(meet.id), listOf(letter.id)))
        var writes = 0
        var cancels = 0
        compose.setContent { OcTheme {
            com.whitemoon319.ocvault.ui.timeline.DayOrderConfirmation(shown.value, edit, { cancels++ }, {}) { writes++ }
        } }
        compose.onNodeWithText("确认保存顺序").assertIsEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle {
            assertEquals(1, cancels)
            assertEquals(0, writes)
            shown.value = ordered
        }
        compose.onNodeWithText("确认保存顺序").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, writes) }
    }

    @Test fun removingAnOrderRequiresConfirmationAndPreventsDoubleSubmit() {
        val change = DayOrderChange(ordered, day, null)
        var pending: ((Boolean) -> Unit)? = null
        var closed = false
        compose.setContent { OcTheme {
            com.whitemoon319.ocvault.ui.timeline.DayOrderConfirmation(ordered, change, {}, { closed = true }) {
                assertNull(pending)
                pending = it
            }
        } }
        val confirm = compose.onNodeWithText("确认移除顺序")
        confirm.performClick()
        confirm.assertIsNotEnabled()
        compose.runOnIdle {
            assertFalse(closed)
            requireNotNull(pending)(true)
            assertTrue(closed)
        }
    }

    @Test fun exactChoiceAndEncodedRoutesPreserveSideSourceAndScopeSeparately() {
        var result: SliceAnchor? = null
        compose.setContent { OcTheme { MomentPicker(ordered, null, {}) { result = it } } }
        compose.onAllNodesWithText("这件事之后")[0].performClick()
        compose.runOnIdle { assertEquals(SliceAnchor(day, false, meet.id), result) }
        val point = SliceAnchor(day, false, "meet/a&b?#")
        val cast = android.net.Uri.parse("oc://local/" + setupRoute("pid", "oc", point, "w /&"))
        assertEquals("w /&", cast.getQueryParameter("world"))
        assertEquals(point.eventId, cast.getQueryParameter("event"))
        assertEquals("false", cast.lastPathSegment)
        assertEquals(day, decodeStamp(cast.pathSegments[3]))
        val group = android.net.Uri.parse("oc://local/" + groupRoute("pid", "story", date = day,
            before = false, point = point.eventId))
        assertEquals("story", group.getQueryParameter("event"))
        assertEquals(point.eventId, group.getQueryParameter("point"))
        assertEquals("false", group.getQueryParameter("before"))
        assertEquals(day, decodeStamp(group.getQueryParameter("date")!!))
        assertFalse("?" in setupRoute("pid", "oc", SliceAnchor(day)))
        assertFalse("&point=" in groupRoute("pid", "story"))
    }
}
