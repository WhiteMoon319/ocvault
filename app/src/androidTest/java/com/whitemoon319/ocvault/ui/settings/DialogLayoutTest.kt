package com.whitemoon319.ocvault.ui.settings

import com.whitemoon319.ocvault.ui.text.LocalLiterary
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.auth.CredentialIssue
import com.whitemoon319.ocvault.data.auth.CredentialStep
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.data.update.*
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.timeline.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DialogLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val longName = "Winter tide and the two kingdoms · ".repeat(12) + "会盟之日"
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val release = Release(1, "stable", OFFICIAL_PACKAGE, "3.0.0", 900,
        "Long release notes. ".repeat(200), 10485760, "a".repeat(64), RELEASE_CERT)

    // A clipped Text still contains its entire string in the semantics tree.
    private fun SemanticsNodeInteraction.readable() {
        val lines = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(lines) }
        assertTrue(lines.isNotEmpty())
        for (text in lines) {
            // A wrap-content button may measure its paragraph at the full available width.
            // Check actual lines, not the paragraph width reported by didOverflowWidth.
            val hint = "Clipped ${text.layoutInput.text.text.take(32)} at ${text.size}"
            assertFalse(hint, text.didOverflowHeight)
            assertEquals(hint, text.layoutInput.text.length, text.getLineEnd(text.lineCount - 1))
            for (i in 0 until text.lineCount) {
                assertFalse(hint, text.isLineEllipsized(i))
                assertTrue(hint, text.getLineRight(i) - text.getLineLeft(i) <= text.size.width + 1f)
            }
        }
    }

    @Test fun rebuildWarningFitsOrScrollsBeforeConfirming() {
        val issue = CredentialIssue(CredentialStep.Read, true, true, "unknown")
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                CredentialRecovery(issue, false, null) { error("unexpected credential change") }
            } }
        }
        compose.onNodeWithTag("credential-reset").performClick()
        compose.onNodeWithText(context.getString(R.string.session_confirm)).assertIsDisplayed().readable()
        compose.onNodeWithTag("credential-confirm").assertIsDisplayed().readable()
        compose.onNodeWithTag("credential-cancel").assertIsDisplayed().performClick()
    }

    @Test fun longEventStillLetsAuthorsReadItsFullNameAndNote() {
        val event = TimelineEvent("event", ten, longName, note = "End of the letter")
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                EventDetails(Timeline("p", events = listOf(event)), emptyList(), event.id) {}
            } }
        }
        compose.onNodeWithText(event.note).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(longName).performScrollTo().assertIsDisplayed().readable()
    }

    @Test fun longEraLeavesSpaceToEditTheDayAndPreview() {
        val era = Timeline.DEFAULT_ERA.copy(name = longName)
        var selected: Stamp? = null
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                StampDialog(ten, listOf(era), {}, { selected = it }, trialFrom = ten)
            } }
        }
        val preview = compose.onNodeWithTag("review-preview")
        preview.assertIsNotEnabled()
        val day = compose.onNodeWithTag("review-day").performScrollTo().assertIsDisplayed()
        day.performTextReplacement("32")
        preview.assertIsNotEnabled()
        day.performTextReplacement("12")
        preview.assertIsEnabled().assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(ten.copy(day = 12), selected) }
    }

    @Test fun longNotesKeepDownloadAndDismissReachable() {
        var clicked = false
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                UpdateDialog(UpdateState(UpdateStep.Offer, release), true, {}, { clicked = true }, {}, {}, {})
            } }
        }
        compose.onNodeWithTag("update-notes").performScrollTo().assertIsDisplayed().readable()
        compose.onNodeWithTag("update-dismiss").assertIsDisplayed().readable()
        val download = compose.onNodeWithTag("update-download").assertIsDisplayed()
        download.readable()
        download.performClick()
        compose.runOnIdle { assertTrue(clicked) }
    }

    @Test fun changingFromLongCopyReportToBusyDisablesBothActions() {
        val report = CopyReport(1000, CopyBlock.entries.associateWith { 42 }, 1, 8, 10, 2, 3, 4, 5, 6, 100L,
            List(8) { CopySlice("Character #$it", "Event #$it", 2, 1, 0) }, List(60) { "#Row$it" }, 80)
        val busy = mutableStateOf(false)
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                UpgradeDialog(busy.value, if (busy.value) R.string.copy_working else null, emptyList(),
                    report.takeUnless { busy.value }, { error("duplicate export") }, { busy.value = true }, {})
            } }
        }
        compose.onNodeWithTag("copy-result").assertIsDisplayed()
        compose.onNodeWithText("Character #7", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("copy-save").performScrollTo().assertIsDisplayed().readable()
        compose.onNodeWithTag("copy-read").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("copy-message").assertIsDisplayed()
        compose.onNodeWithTag("copy-result").assertDoesNotExist()
        compose.onNodeWithTag("copy-read").assertIsNotEnabled()
        compose.onNodeWithTag("copy-save").assertIsNotEnabled()
    }

    @Test fun failedLoginKeepsInputAndMakesTheReasonReachable() {
        val error = mutableStateOf<String?>(null)
        val submitted = mutableListOf<String>()
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                LoginDialog(false, error.value, {}, { user, _ -> submitted += user })
            } }
        }
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextReplacement("sample")
        fields[1].performScrollTo().performTextReplacement("fictional")
        compose.runOnIdle { error.value = longName }
        compose.onNodeWithTag("login-error").assertIsDisplayed().readable()
        fields[1].performScrollTo().assertIsDisplayed()
        fields[0].performScrollTo().assertTextContains("sample")
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.set_sign_in))).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("sample"), submitted) }
    }

    @Test fun failedReleaseLinkShowsTheChosenAddressUntilRetry() {
        var available = false
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
                if (!available) throw IllegalArgumentException("Offline test")
            }
        }
        val log = "$HOME/releases"
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ReleaseLink("Log", log)
                        ReleaseLink("Home", HOME)
                    }
                }
            } }
        }
        compose.onNodeWithText("Log").performClick()
        compose.onNodeWithText(log).performScrollTo().assertIsDisplayed().readable()
        compose.onNodeWithText(HOME).assertDoesNotExist()
        compose.runOnIdle { available = true }
        compose.onNodeWithText("Log").performScrollTo().performClick()
        compose.onNodeWithText(log).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(log, log), opened) }
    }

    @Test fun shortReferenceHasAnAccessibleTouchArea() {
        var visited = false
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                ReignLink("#1") { visited = true }
            } }
        }
        compose.onNodeWithText("#1").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertTrue(visited) }
    }

    @Test fun designPickerExposesOneSelectedOptionAndDismissesWithoutSwitching() {
        var dismissed = false
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                DesignPicker(DesignLanguage.Material3, { error("unexpected selection") }) { dismissed = true }
            } }
        }
        compose.onAllNodes(isSelectable()).assertCountEquals(2)
        compose.onNode(isSelected()).assertHeightIsAtLeast(48.dp)
        compose.onNode(hasText(context.getString(R.string.label_close)) and hasClickAction()).performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }

    @Test fun tappingTheIndicatorSelectsTheWholeDesignRowOnce() {
        val choices = mutableListOf<DesignLanguage>()
        var dismissed = 0
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false, LocalLiterary provides false) {
                DesignPicker(DesignLanguage.Material3, { choices += it }) { dismissed++ }
            } }
        }
        compose.onNode(isNotSelected()).performScrollTo().assertIsDisplayed().performTouchInput {
            click(Offset(12.dp.toPx(), center.y))
        }
        compose.runOnIdle {
            assertEquals(listOf(DesignLanguage.Miuix), choices)
            assertEquals(1, dismissed)
        }
    }
}
