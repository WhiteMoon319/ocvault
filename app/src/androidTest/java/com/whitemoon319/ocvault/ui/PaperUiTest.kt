package com.whitemoon319.ocvault.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.ui.project.Binding
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.project.Library
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaperUiTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun sample(projects: List<Project>, recent: Article? = null, action: (String) -> Unit) {
        OcTheme(systemDark = recent != null) {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.width(320.dp)) {
                        Library(projects, projects.firstOrNull(), recent, { Triple(0, 0, 0) }, null, {},
                            { action(it.name) }, { action(it.id) }, { action(it.id) }, { action(it.id) },
                            {}, {}, {}, {}, {})
                    }
                }
            }
        }
    }

    @Test fun emptyShelfCreatesWithChosenCover() {
        var result = ""
        compose.setContent { sample(emptyList()) { result = it } }
        compose.onAllNodes(isSelectable()).assertCountEquals(3)
        compose.onAllNodes(isSelectable())[2].performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Binding.Bird.name, result) }
    }

    @Test fun opensTheRightBookAndManuscript() {
        val result = mutableListOf<String>()
        val books = listOf(Project(id = "a", name = "北窗"), Project(id = "b", name = "山川有信与一封未寄出的信"))
        compose.setContent { sample(books, Article(id = "chapter", projectId = "a", title = "春分")) { result += it } }
        compose.onNodeWithTag("resume-book").performClick()
        compose.onNodeWithTag("open-b").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("chapter", "b"), result) }
    }

    @Test fun shortLandscapeRailScrollsToLastEntry() {
        val route = mutableStateOf("profile")
        compose.setContent {
            OcTheme { Box(Modifier.height(240.dp)) { PaperNavigation(route.value, true) { route.value = it } } }
        }
        compose.onNodeWithTag("section-quiz").performScrollTo().performClick().assertIsSelected()
    }

    @Test fun sixDestinationsAreSelectable() {
        val route = mutableStateOf("profile")
        compose.setContent { OcTheme { PaperNavigation(route.value, false) { route.value = it } } }
        compose.onAllNodes(isSelectable()).assertCountEquals(6)
        TABS.forEach { tab ->
            compose.onNodeWithTag("section-${tab.route}").performClick().assertIsSelected()
        }
    }

    @Test fun paperNavigationFollowsLiteraryStyle() {
        val route = mutableStateOf("profile")
        val literary = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalLiterary provides literary.value) {
                OcTheme { PaperNavigation(route.value, false) { route.value = it } }
            }
        }
        compose.onNodeWithText("翰墨寄身").assertExists()
        compose.onNodeWithText("朝华夕秀").assertExists()
        compose.runOnIdle { literary.value = false }
        compose.waitForIdle()
        compose.onNodeWithText("档案").assertExists()
        compose.onNodeWithText("时间轴").assertExists()
    }
}
