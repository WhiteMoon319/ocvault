package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorldEntryActionsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val country = context.getString(R.string.reign_title)
    private val hub = context.getString(R.string.hub_open)

    @Test fun miuixButtonsKeepTheirGapWhenWrapped() = checkLayout(miuix = true)
    @Test fun materialButtonsKeepTheirGapWhenWrapped() = checkLayout(miuix = false)

    private fun checkLayout(miuix: Boolean) {
        var narrow by mutableStateOf(false)
        val tapped = mutableListOf<String>()
        compose.setContent {
            OcTheme(systemDark = true) {
                CompositionLocalProvider(
                    LocalMiuixUi provides miuix,
                    LocalLiterary provides false,
                    LocalDensity provides Density(LocalDensity.current.density, if (narrow) 1.3f else 1f),
                ) {
                    Box(Modifier.width(if (narrow) 140.dp else 328.dp)) {
                        WorldEntryActions(true, true, { tapped.add(country) }, { tapped.add(hub) })
                    }
                }
            }
        }
        val gap = with(compose.density) { Spacing.sm.roundToPx() }
        fun bounds(label: String) = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val first = bounds(country)
        val second = bounds(hub)
        assertTrue(second.top < first.bottom && second.left >= first.right + gap - 1f)
        compose.onNodeWithText(country).performClick()
        compose.runOnIdle { narrow = true }
        assertTrue(bounds(hub).top >= bounds(country).bottom + gap - 1f)
        compose.onNodeWithText(hub).performClick()
        compose.runOnIdle { assertEquals(listOf(country, hub), tapped) }
    }

    @Test fun historicalEntryOnlyShowsItsWorkspaceAndDisablesItDuringMove() {
        compose.setContent {
            OcTheme {
                CompositionLocalProvider(LocalLiterary provides false) {
                    WorldEntryActions(isRoot = false, hubEnabled = false, onReigns = null, onHub = {})
                }
            }
        }
        compose.onNodeWithText(country).assertDoesNotExist()
        compose.onNodeWithText("$hub · ${context.getString(R.string.hub_links)}").assertIsDisplayed().assertIsNotEnabled()
    }
}
