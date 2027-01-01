package com.whitemoon319.ocvault.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.data.update.*
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpgradeUiTest {
    @get:Rule val compose = createComposeRule()
    private val release = Release(1, "stable", OFFICIAL_PACKAGE, "3.0.0", 900, "Release A", 10485760, "a".repeat(64), RELEASE_CERT)

    @Test fun missingBlocksAndPrivateCopyActions() {
        var reads = 0
        var saves = 0
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false) {
                UpgradeDialog(false, R.string.copy_damaged, listOf(CopyBlock.Bodies, CopyBlock.Progress), null,
                    { saves++ }, { reads++ }, {})
            } }
        }
        compose.onNodeWithTag("copy-message").assertIsDisplayed()
        compose.onNodeWithTag("copy-read").performScrollTo().performClick()
        compose.onNodeWithTag("copy-save").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, reads); assertEquals(1, saves) }
    }

    @Test fun projectRecoveryRequiresSelectionAndASecondConfirmation() {
        val pid = Treaty.project
        val packet = TimePacket(Treaty.source.sortedBy { it.id }, ProjectLines.initial(pid)).validate()
        val report = CopyReport(1, emptyMap(), 1, 2, 0, 0, 0, 0, 0, 0, null, emptyList(), emptyList(), 0,
            listOf(CopyProject(pid, packet.title)))
        val chosen = mutableStateOf<TimePacket?>(null)
        var saved: TimePacket? = null
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false) {
                UpgradeDialog(false, null, emptyList(), report, {}, {}, {}) {
                    RecoveryPanel(report, chosen.value, { chosen.value = if (it == pid) packet else null }) { saved = it }
                }
            } }
        }
        compose.onNodeWithTag("copy-confirm").assertDoesNotExist()
        compose.onNodeWithTag("copy-inspect-$pid").performScrollTo().performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("copy-confirm").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(packet, saved) }
    }

    @Test fun markdownNotesShowReadableTextInBothThemes() {
        val miui = mutableStateOf(false)
        val offer = release.copy(notes = "## Release A\n\n**New** [Guide](https://github.com/WhiteMoon319/ocvault)")
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides miui.value) {
                UpdateDialog(UpdateState(UpdateStep.Offer, offer), true, {}, {}, {}, {}, {})
            } }
        }
        for (theme in listOf(false, true)) {
            compose.runOnIdle { miui.value = theme }
            compose.onNodeWithTag("update-notes").assertTextEquals("Release A\n\nNew Guide")
        }
    }

    @Test fun retryAndDownloadCanBeCancelledAndSkipped() {
        val state = mutableStateOf(UpdateState(UpdateStep.Failed, error = UpdateError.Network))
        var skipped = false
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false) {
                UpdateDialog(state.value, true, { state.value = UpdateState(UpdateStep.Offer, release) },
                    { state.value = UpdateState(UpdateStep.Download, release, bytes = release.size / 2, fallback = true) },
                    { error("unexpected install") }, { state.value = UpdateState(UpdateStep.Offer, release) }, { skipped = true })
            } }
        }
        compose.onNodeWithTag("update-error").assertIsDisplayed()
        compose.onNodeWithTag("update-retry").performClick()
        compose.onNodeWithTag("update-notes").assertTextContains(release.notes)
        compose.onNodeWithTag("update-download").performClick()
        compose.onNodeWithTag("update-progress").assertTextContains("GitHub Releases · 50%")
        compose.onNodeWithTag("update-install").assertDoesNotExist()
        compose.onNodeWithTag("update-dismiss").performClick()
        compose.onNodeWithTag("update-skip").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(skipped) }
    }

    @Test fun onlyVerifiedOffersShowInstallAndPermissionRequiresANewTap() {
        val state = mutableStateOf(UpdateState(UpdateStep.Offer, release, UpdateError.Signature))
        var installed = 0
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false) {
                UpdateDialog(state.value, true, {}, {}, { installed++ }, {}, {})
            } }
        }
        compose.onNodeWithTag("update-error").assertIsDisplayed()
        compose.onNodeWithTag("update-install").assertDoesNotExist()
        compose.runOnIdle { state.value = UpdateState(UpdateStep.Ready, release, UpdateError.Permission) }
        compose.onNodeWithTag("update-error").assertIsDisplayed()
        compose.runOnIdle { state.value = UpdateState(UpdateStep.Ready, release) }
        compose.runOnIdle { assertEquals(0, installed) }
        compose.onNodeWithTag("update-install").performClick()
        compose.runOnIdle { assertEquals(1, installed) }
    }
}
