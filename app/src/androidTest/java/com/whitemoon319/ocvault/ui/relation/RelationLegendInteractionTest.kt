package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationLegendInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mobileTapLegendTypeTogglesFilter() {
        var selected by mutableStateOf(emptySet<String>())
        val relation = Relation(type = "恋人")

        composeRule.setContent {
            OcTheme {
                RelationLegend(
                    relations = listOf(relation),
                    selectedTypes = selected,
                    onToggleType = { selected = toggleRelationTypeFilter(selected, it) },
                )
            }
        }

        composeRule.onNodeWithText("关系图例").performClick()
        composeRule.onNodeWithText("恋人").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(setOf("恋人"), selected) }

        composeRule.onNodeWithText("恋人").performClick()
        composeRule.runOnIdle { assertEquals(emptySet<String>(), selected) }
    }
}
