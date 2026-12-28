package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.profile.OcMomentSelector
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
    // OcTextButtonEx places its modifier on a parent Row in the Miuix branch.
    private fun button(tag: String) = compose.onNode(hasClickAction() and
        (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))))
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
        button("moment-letter-true").performScrollTo().performClick()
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
        button("order-save").assertIsEnabled()
        button("order-cancel").performClick()
        compose.runOnIdle {
            assertEquals(1, cancels)
            assertEquals(0, writes)
            shown.value = ordered
        }
        button("order-save").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, writes) }
    }

    @Test fun removingAnOrderRequiresConfirmationAndPreventsDoubleSubmit() {
        val change = DayOrderChange(ordered, day, null)
        var pending: ((OrderResult) -> Unit)? = null
        var closed = false
        compose.setContent { OcTheme {
            com.whitemoon319.ocvault.ui.timeline.DayOrderConfirmation(ordered, change, {}, { closed = true }) {
                assertNull(pending)
                pending = it
            }
        } }
        val confirm = button("order-remove")
        confirm.performClick()
        confirm.assertIsNotEnabled()
        compose.runOnIdle {
            assertFalse(closed)
            requireNotNull(pending)(OrderResult.Saved)
            assertTrue(closed)
        }
    }

    @Test fun exactChoiceReturnsTheRequestedSide() {
        var result: SliceAnchor? = null
        compose.setContent { OcTheme { MomentPicker(ordered, null, {}) { result = it } } }
        button("moment-meet-false").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(SliceAnchor(day, false, meet.id), result) }
    }

    @Test fun encodedRoutesPreserveSideSourceAndScopeSeparately() {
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

    @Test fun bothDesignsAndStylesKeepTheSameSaveActionAndAllowRetry() {
        val design = mutableStateOf(true)
        val literary = mutableStateOf(true)
        var writes = 0
        val edit = DayOrderChange(axis, day, listOf(listOf(meet.id), listOf(letter.id)))
        compose.setContent {
            val activity = androidx.activity.compose.LocalActivity.current as androidx.activity.ComponentActivity
            CompositionLocalProvider(androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner provides activity) {
                OcTheme {
                    CompositionLocalProvider(LocalMiuixUi provides design.value, LocalLiterary provides literary.value) {
                        val confirm = @androidx.compose.runtime.Composable {
                            com.whitemoon319.ocvault.ui.timeline.DayOrderConfirmation(axis, edit, {}, {}) { done ->
                                writes++
                                done(OrderResult.Storage)
                            }
                        }
                        if (design.value) com.whitemoon319.ocvault.ui.design.Scaffold { _ -> confirm() } else confirm()
                    }
                }
            }
        }
        for (miuix in listOf(true, false)) for (style in listOf(true, false)) {
            compose.runOnIdle { design.value = miuix; literary.value = style }
            button("order-save").assertIsEnabled().performClick()
            button("order-save").assertIsEnabled()
        }
        compose.runOnIdle { assertEquals(4, writes) }
    }

    @Test fun closingEditedGroupsRequiresDiscardEvenIfTheSourceDisappears() {
        val current = mutableStateOf(axis)
        var exits = 0
        compose.setContent { OcTheme {
            com.whitemoon319.ocvault.ui.timeline.DayOrderEditor(current.value, meet.id, emptyList(), emptyList(),
                { exits++ }, null, null, { _, _ -> fail("no write on exit") }, { ArchiveRead.Loading })
        } }
        button("order-close").performClick()
        compose.runOnIdle { assertEquals(1, exits) }
        button("order-split-letter").performScrollTo().performClick()
        button("order-close").performClick()
        button("draft-continue").performClick()
        compose.runOnIdle {
            assertEquals(1, exits)
            current.value = axis.copy(events = listOf(letter))
        }
        button("order-close").performClick()
        button("draft-discard").performClick()
        compose.runOnIdle { assertEquals(2, exits) }
    }

    @Test fun sameDaySelectionAndClearUseOneEvent() {
        val rows = ordered.copy(events = ordered.events.map { it.copy(overrides = mapOf("a" to mapOf("role" to it.id))) })
        val active = mutableStateOf(EventEdit.open(rows, "a", day, meet.id))
        var result: Timeline? = null
        compose.setContent { OcTheme {
            OcMomentSelector(rows, "a", "甲", active.value, { stamp, id ->
                active.value = stamp?.let { EventEdit.open(rows, "a", it, id) }
            }, { true }, { result = it.clear() })
        } }
        compose.onNodeWithTag("edit-meet").assertIsSelected()
        compose.onNodeWithTag("edit-letter").assertIsNotSelected().performScrollTo().performClick()
        compose.onNodeWithTag("edit-meet").assertIsNotSelected()
        compose.onNodeWithTag("edit-letter").assertIsSelected()
        button("moment-clear-request").performClick()
        button("moment-clear-cancel").performClick()
        compose.runOnIdle { assertNull(result) }
        button("moment-clear-request").performClick()
        button("moment-clear").performClick()
        compose.runOnIdle {
            assertEquals(rows.events.first(), result!!.events.first())
            assertTrue(result!!.events.last().overrides.isEmpty())
            assertEquals(rows.dayOrders, result!!.dayOrders)
        }
    }
}
