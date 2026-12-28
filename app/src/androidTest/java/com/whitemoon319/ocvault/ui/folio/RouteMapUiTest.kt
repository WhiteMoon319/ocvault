package com.whitemoon319.ocvault.ui.folio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RouteMapUiTest {
    @get:Rule val compose=createComposeRule()
    private val main=ProjectLines.initial("routes")
    private val axis=Timeline(main.projectId,events=listOf(TimelineEvent("e",Stamp(year=1),"Dock")))

    @Test fun anEmptyParallelLineCanBeSelectedAndTheGraphAndTabsAgree() {
        val book=main.parallel(axis,"test").parallel(axis,"1").at(main.selected)
        val selected=mutableStateOf(main.selected)
        val busy=mutableStateOf(false)
        val second=book.lines[1].id
        val taps=mutableListOf<String>()
        compose.setContent { OcTheme {
            CompositionLocalProvider(LocalReduceMotion provides true, LocalDensity provides Density(LocalDensity.current.density,1.5f)) {
                Box(Modifier.width(320.dp)) {
                    RouteOverview(book.at(selected.value),axis,busy.value,{ taps+=it; selected.value=it },{})
                }
            }
        } }
        compose.onNodeWithTag("branch-map").assertIsDisplayed()
        compose.onNodeWithTag("route-$second").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("route-$second").assertIsSelected()
        compose.onNodeWithText("test").assertIsSelected()
        compose.onNodeWithText("1").performClick()
        compose.onNodeWithTag("route-${book.lines.last().id}").assertIsSelected()
        compose.runOnIdle { assertEquals(listOf(second,book.lines.last().id),taps); busy.value=true }
        compose.onNodeWithTag("route-${main.selected}").assertIsNotEnabled()
    }

    @Test fun searchReachesAHiddenParallelLineAndReturnsToTheDiagram() {
        var all=main
        repeat(12) { i -> all=all.parallel(axis,"Island ${i+1}") }
        val selected=mutableStateOf(main.selected)
        val last=all.lines.last().id
        compose.setContent {
            OcTheme {
                CompositionLocalProvider(LocalReduceMotion provides true,
                    com.whitemoon319.ocvault.ui.design.LocalMiuixUi provides false) {
                    RouteOverview(all.at(selected.value),axis,false,{ selected.value=it },{})
                }
            }
        }
        compose.onNodeWithTag("route-$last").assertDoesNotExist()
        compose.onNodeWithTag("route-picker").assertIsDisplayed().performClick()
        compose.onNodeWithTag("route-search").performTextInput("Island 12")
        compose.onNodeWithTag("route-option-$last").assertIsDisplayed().performClick()
        compose.onNodeWithTag("route-search").assertDoesNotExist()
        compose.onNodeWithTag("route-$last").assertIsSelected()
        compose.runOnIdle { assertEquals(last,selected.value) }
    }
}
