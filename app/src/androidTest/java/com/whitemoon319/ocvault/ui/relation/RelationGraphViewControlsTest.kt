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
            PlainGraphTheme {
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
                    onDuplicate = { true },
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
            PlainGraphTheme {
                RelationGraphViewControls(
                    views = views,
                    activeViewId = active,
                    onSelect = { active = it },
                    onCreate = { false },
                    onRename = { id, name ->
                        views = views.map { if (it.id == id) it.copy(name = name.trim()) else it }
                        true
                    },
                    onDuplicate = { true },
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

    @Test
    fun mobileDuplicateCurrentViewInheritsConfigAndActivatesCopy() {
        val source = RelationGraphNamedView(
            id = "named",
            name = "战局",
            typeFilter = listOf("宿敌"),
            worldId = "world-a",
            graphPos = mapOf("oc-a" to listOf(0.2f, 0.8f)),
        )
        var views by mutableStateOf(listOf(RelationGraphNamedView(DEFAULT_RELATION_GRAPH_VIEW_ID), source))
        var active by mutableStateOf("named")
        var copied: RelationGraphNamedView? = null

        composeRule.setContent {
            PlainGraphTheme {
                RelationGraphViewControls(
                    views = views,
                    activeViewId = active,
                    onSelect = { active = it },
                    onCreate = { false },
                    onRename = { _, _ -> true },
                    onDuplicate = { name ->
                        val origin = views.firstOrNull { it.id == active }
                        if (origin == null) {
                            false
                        } else {
                            val created = origin.copy(id = "copy", name = name.trim())
                            copied = created
                            views = views + created
                            active = "copy"
                            true
                        }
                    },
                    onDelete = { true },
                )
            }
        }

        composeRule.onNodeWithText("战局").performClick()
        composeRule.onNodeWithText("复制当前视图").performClick()
        composeRule.onNodeWithText("复制关系图").assertIsDisplayed()
        composeRule.onNodeWithText("保存").performClick()
        composeRule.runOnIdle {
            assertEquals("copy", active)
            assertEquals("战局（副本）", copied?.name)
            assertEquals(listOf("宿敌"), copied?.typeFilter)
            assertEquals("world-a", copied?.worldId)
            assertEquals(mapOf("oc-a" to listOf(0.2f, 0.8f)), copied?.graphPos)
            assertEquals(3, views.size)
        }
    }
}

// These tests select the labels of the plain Chinese UI explicitly.
@androidx.compose.runtime.Composable
internal fun PlainGraphTheme(content: @androidx.compose.runtime.Composable () -> Unit) {
    OcTheme { androidx.compose.runtime.CompositionLocalProvider(com.whitemoon319.ocvault.ui.text.LocalLiterary provides false, content = content) }
}
