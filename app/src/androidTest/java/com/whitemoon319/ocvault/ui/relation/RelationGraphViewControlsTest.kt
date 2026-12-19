package com.whitemoon319.ocvault.ui.relation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.DEFAULT_RELATION_GRAPH_VIEW_ID
import com.whitemoon319.ocvault.data.model.RelationGraphNamedView
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationGraphViewControlsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mobileCreateAndSwitchNamedView() {
        var views by mutableStateOf(listOf(RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID)))
        var active by mutableStateOf(DEFAULT_RELATION_GRAPH_VIEW_ID)

        composeRule.setContent {
            OcTheme {
                RelationGraphViewControls(
                    views = views,
                    activeViewId = active,
                    onSelect = { active = it },
                    onCreate = { name ->
                        views = views + RelationGraphNamedView("named", name.trim())
                        active = "named"
                        true
                    },
                    onRename = { _, _ -> true },
                    onDelete = { true },
                )
            }
        }

        composeRule.onNodeWithContentDescription("新建关系图").performClick()
        composeRule.onNodeWithText("视图名称").performTextInput("战局")
        composeRule.onNodeWithText("保存").performClick()
        composeRule.onNodeWithText("战局").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals("named", active) }

        composeRule.onNodeWithText("战局").performClick()
        composeRule.onNodeWithText("默认关系图").performClick()
        composeRule.runOnIdle { assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, active) }
    }

    @Test
    fun mobileRenameAndDeleteNamedView() {
        var views by mutableStateOf(
            listOf(
                RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID),
                RelationGraphNamedView("named", "战局"),
            ),
        )
        var active by mutableStateOf("named")

        composeRule.setContent {
            OcTheme {
                RelationGraphViewControls(
                    views = views,
                    activeViewId = active,
                    onSelect = { active = it },
                    onCreate = { false },
                    onRename = { id, name ->
                        views = views.map { if (it.id == id) it.copy(name = name.trim()) else it }
                        true
                    },
                    onDelete = { id ->
                        views = views.filterNot { it.id == id }
                        active = DEFAULT_RELATION_GRAPH_VIEW_ID
                        true
                    },
                )
            }
        }

        composeRule.onNodeWithContentDescription("重命名关系图").performClick()
        composeRule.onNodeWithText("视图名称").performTextClearance()
        composeRule.onNodeWithText("视图名称").performTextInput("终局")
        composeRule.onNodeWithText("保存").performClick()
        composeRule.onNodeWithText("终局").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("删除关系图").performClick()
        composeRule.onNodeWithText("删除这张关系图？").assertIsDisplayed()
        composeRule.onNodeWithText("删除").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(DEFAULT_RELATION_GRAPH_VIEW_ID), views.map { it.id })
            assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, active)
        }
    }
}
