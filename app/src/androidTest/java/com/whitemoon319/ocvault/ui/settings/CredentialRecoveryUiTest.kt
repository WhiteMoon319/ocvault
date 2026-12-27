package com.whitemoon319.ocvault.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.auth.CredentialIssue
import com.whitemoon319.ocvault.data.auth.CredentialStep
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CredentialRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rebuildingRequiresAnExplicitFreshConfirmationAndShowsNoDiagnosticDetails() {
        fun failure(repeated: Boolean) = CredentialIssue(CredentialStep.Read, true, repeated, "AEADBadTagException")
        val issue = mutableStateOf(failure(false))
        val busy = mutableStateOf(false)
        val calls = mutableListOf<Boolean>()
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalMiuixUi provides false) {
                CredentialRecovery(issue.value, busy.value, null) { calls += it }
            } }
        }
        val reset = compose.onNodeWithTag("credential-reset")
        val confirm = compose.onNodeWithTag("credential-confirm")
        compose.onNodeWithText("AEADBadTagException", substring = true).assertDoesNotExist()
        reset.assertDoesNotExist()
        compose.onNodeWithTag("credential-retry").performClick()
        compose.runOnIdle { assertEquals(listOf(false), calls); issue.value = failure(true) }
        reset.performClick()
        compose.onNodeWithTag("credential-cancel").performClick()
        confirm.assertDoesNotExist()
        reset.performClick()
        compose.runOnIdle { issue.value = failure(true) }
        confirm.assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(false), calls); busy.value = true }
        reset.assertIsNotEnabled()
        compose.onNodeWithTag("credential-retry").assertIsNotEnabled()
        compose.runOnIdle { busy.value = false }
        reset.performClick()
        confirm.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(false, true), calls) }
    }
}
