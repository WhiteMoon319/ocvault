package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReignDisplayTest {
    @get:Rule val compose = createComposeRule()

    @Test fun twoLabelsOpenTheirOwnCountriesAndCanBeHidden() {
        val worlds = listOf("大昭", "北朔").map { WorldEntry(projectId = "p", title = it) }
        val rows = listOf(ReignPeriod("承明", Stamp("", 630, 7, 1)), ReignPeriod("永安", Stamp(year = 625)))
        val countries = worlds.mapIndexed { i, w ->
            w to ReignIndex(CountryReigns("p", w.id).replace(rows[i]), listOf(Timeline.DEFAULT_ERA))
        }
        var shown by mutableStateOf(true)
        var opened: String? = null
        compose.setContent {
            OcTheme {
                Column {
                    EventReigns(ReignDisplay(if (shown) countries else emptyList()) { opened = it }, Stamp("", 630, 8, 10))
                }
            }
        }
        compose.onNodeWithText("承明", substring = true).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(worlds.first().id, opened) }
        compose.onNodeWithText("永安", substring = true).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(worlds.last().id, opened); shown = false }
        compose.onNodeWithText("承明", substring = true).assertDoesNotExist()
        compose.onNodeWithText("永安", substring = true).assertDoesNotExist()
    }
}
