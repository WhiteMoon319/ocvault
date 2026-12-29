package com.whitemoon319.ocvault.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.components.*
import com.whitemoon319.ocvault.ui.folio.*
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.theme.LocalReduceMotion
import com.whitemoon319.ocvault.ui.theme.OcTheme
import com.whitemoon319.ocvault.ui.time.CurrentLineActions
import com.whitemoon319.ocvault.ui.time.LaneFilter
import com.whitemoon319.ocvault.ui.time.LineState
import com.whitemoon319.ocvault.ui.timeline.EventCard
import com.whitemoon319.ocvault.ui.timeline.ReignDisplay
import com.whitemoon319.ocvault.ui.world.WorldBacklinkIndex
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineConsistencyTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "harbor"

    @Test fun laneDoesNotRemovePriorIdentityOrCauseAndCutsDoNotImplyInheritance() {
        val oc = Oc("a", pid, "陆言")
        val a = TimelineEvent("arrival", Stamp(year = 2), "改名受命",
            overrides = mapOf("a" to mapOf("name" to "沈渡", "role" to "舵手")))
        val b = TimelineEvent("departure", Stamp(year = 3), "启航", actorIds = listOf("a"),
            action = "出海", causeIds = listOf(a.id), overrides = mapOf("a" to mapOf("role" to "船长")))
        val end = TimelineEvent("end", Stamp(year = 5), "抵港")
        val axis = Timeline(pid, events = listOf(a, b, end))
        val root = ProjectLines.initial(pid).addLane("航海")
        val lane = root.lanesHere().single()
        val book = root.linkLane(axis, lane, b.id, true)
        val filter = mutableStateOf(emptySet<String>())
        val cut = mutableStateOf(false)
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalLiterary provides false) {
                Column {
                    val now = if (cut.value) book.clip(axis, setOf(end.id), emptyList()) else book
                    val visible = now.laneEvents(axis, filter.value)
                    LaneFilter(now.lanesHere(), filter.value) { filter.value = it }
                    EventCard(display = ReignDisplay(emptyList()) {}, period = null, event = b,
                        prev = visible.getOrNull(visible.indexOf(b) - 1), index = DayIndex(now.active.axis(axis)),
                        eras = axis.eras, articles = emptyList(), project = null, onWrite = {}, onOpenArticle = {},
                        hubIndex = WorldBacklinkIndex(emptyList(), emptyList()), onHub = {}, ocById = mapOf("a" to oc),
                        worldById = emptyMap(), onPoint = {}, onTrial = {}, onEdit = null, active = now.active)
                }
            } }
        }
        compose.onNodeWithTag("lane-${lane.id}").performClick()
        compose.runOnIdle { assertEquals(setOf(lane.id), filter.value) }
        compose.onNodeWithText("沈渡 · 出海", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("改名受命", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("舵手", substring = true, useUnmergedTree = true).assertExists()
        compose.runOnIdle { cut.value = true }
        compose.onNodeWithText(ctx.getString(R.string.mt_cut_original)).assertExists()
        compose.onNodeWithText(ctx.getString(R.string.folio_inherited)).assertDoesNotExist()
    }

    @Test fun lineAndSpeakerStayVisibleAndPausedLineKeepsStudioAccess() {
        val book = ProjectLines.initial(pid).parallel(Timeline(pid), "Coastline")
        val paused = LineState(pid, book, editingPaused = true)
        var opened = false
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                Column(Modifier.width(280.dp)) {
                    CurrentLineActions(book.active, paused.canWrite, { fail("paused edit") }, { opened = true })
                    Section("Dialogue") { Link("Wendell the Lighthouse Keeper", Glyph.Down) {} }
                }
            } }
        }
        compose.onNodeWithTag("current-line").assertIsDisplayed().assertWidthIsAtLeast(60.dp)
        compose.onNodeWithTag("lines-edit").assertIsNotEnabled()
        compose.onNodeWithText("Dialogue").assertWidthIsAtLeast(48.dp)
        compose.onNodeWithTag("desk-entry-Home").assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun floatingBarDeliversRepeatTapsAndSemanticClicksOnce() {
        val activations = mutableListOf<String>()
        val route = mutableStateOf("profile")
        compose.setContent {
            OcTheme { Surface(Modifier.width(320.dp).testTag("navbar")) {
                MiuixFloatingBar(TABS.map { NavBarItem(it.route, it.icon, it.labelRes) }, route.value,
                    { route.value = it.route; activations += it.route }, null, supported = false)
            } }
        }
        val tabs = compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("navbar")))
        tabs[0].performTouchInput { click() }
        tabs[1].performTouchInput { click() }
        tabs[1].performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf("profile", "world", "world"), activations) }
        assertEquals(36.dp, floatingBarGap(0.dp))
        assertEquals(32.dp, floatingBarGap(24.dp))
    }

    @Test fun diagramLabelsAvoidAllFourPeopleAtLargeScale() {
        val cast = listOf("林照夜", "沈渡", "苏远", "陆言").mapIndexed { i, name -> Oc("oc$i", pid, name) }
        val links = buildList {
            for (i in 0..2) for (j in i+1..3) add(Relation("r$i$j", pid, cast[i].id, cast[j].id, type = "故交"))
        }
        compose.setContent {
            OcTheme { CompositionLocalProvider(LocalReduceMotion provides true,
                LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                Box(Modifier.width(280.dp)) { Diagram(cast, links, cast.first().id) {} }
            } }
        }
        val nodes = (cast.map { "person-${it.id}" } + links.map { "edge-${it.id}" }).mapNotNull {
            compose.onAllNodesWithTag(it).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        }
        assertTrue(nodes.size > 4)
        for (i in nodes.indices) for (j in 0 until i) assertFalse(nodes[i].overlaps(nodes[j]))
    }
}
