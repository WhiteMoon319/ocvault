package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.clearDefaultPositions
import com.whitemoon319.ocvault.ui.design.Checkbox
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.editPositions
import com.whitemoon319.ocvault.ui.roleplay.FavoriteFilter
import com.whitemoon319.ocvault.ui.saveDefaultPositions
import com.whitemoon319.ocvault.ui.timeline.TimelineEditDialog
import com.whitemoon319.ocvault.ui.text.LocalLiterary
import com.whitemoon319.ocvault.ui.theme.OcTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelationUiInteractionTest {
    @get:Rule val rule = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun defaultGraphDoesNotReplayRelayout() = verifyGraph(DEFAULT_RELATION_GRAPH_VIEW_ID)
    @Test fun namedGraphDoesNotReplayRelayout() = verifyGraph("v")

    private fun verifyGraph(view: String) {
        val cast = listOf(Oc("a", "p", "甲方"))
        val export = RelationExportState()
        var list by mutableStateOf(false)
        var filtered by mutableStateOf(false)
        var clears = 0
        var saves = 0
        val initial = mapOf("a" to listOf(.25f, .4f))
        val members = setOf("a")
        val default = Settings().saveDefaultPositions("p", members, initial)
        val named = RelationView("v", "p", graphPos = initial)
        var settings by mutableStateOf(default)
        var record by mutableStateOf(named)
        fun positions() = if (view == DEFAULT_RELATION_GRAPH_VIEW_ID)
            settings.defaultRelationGraphView("p").graphPos else record.graphPos
        rule.setContent {
            OcTheme {
                CompositionLocalProvider(LocalLiterary provides false) {
                    var layout by remember(view) { mutableStateOf(Any()) }
                    Column {
                        RelayoutButton(!list && !filtered) {
                            clears++
                            if (view == DEFAULT_RELATION_GRAPH_VIEW_ID) settings = settings.clearDefaultPositions("p", members)
                            else record = record.editPositions("p", view) { it - members }
                            layout = Any()
                        }
                        if (!list && !filtered) GraphArea(
                            ocs = cast, relations = emptyList(), selectedId = null, onSelect = {}, onGroup = {},
                            savedPositions = positions(), onPositions = { moved ->
                                saves++
                                if (view == DEFAULT_RELATION_GRAPH_VIEW_ID)
                                    settings = settings.saveDefaultPositions("p", members, moved)
                                else record = record.editPositions("p", view) { it + moved }
                            },
                            layoutKey = layout, exportState = export, modifier = Modifier.size(280.dp),
                        )
                    }
                }
            }
        }
        val reset = rule.onNodeWithContentDescription(context.getString(R.string.rel_relayout))
        rule.runOnIdle { assertEquals(0, clears); assertEquals(0, saves) }
        reset.assertIsEnabled().performClick()
        // The old export lambda can outlive the reset click until the next composition.
        rule.waitUntil(5_000) {
            positions().isEmpty() &&
                rule.onAllNodesWithText("甲方").fetchSemanticsNodes().size == 1 && export.snapshot != null
        }
        rule.onNodeWithText("甲方").performTouchInput {
            swipe(center, center + Offset(-width * .55f, height * .15f), durationMillis = 360)
        }
        val saved = rule.runOnIdle {
            assertEquals(1, saves)
            assertTrue(positions().getValue("a").all { it in 0f..1f })
            positions() to requireNotNull(export.snapshot).invoke()
        }
        repeat(3) { pass ->
            rule.runOnIdle { if (pass == 2) filtered = true else list = true }
            reset.assertIsNotEnabled()
            rule.runOnIdle { assertNull(export.snapshot); filtered = false; list = false }
            rule.waitUntil(5_000) { rule.onAllNodesWithText("甲方").fetchSemanticsNodes().size == 1 && export.snapshot != null }
            rule.onNodeWithText("甲方").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(1, clears)
                assertEquals(1, saves)
                assertEquals(saved.first, positions())
                if (view == DEFAULT_RELATION_GRAPH_VIEW_ID) assertEquals(named, record)
                else assertEquals(default, settings)
                val point = requireNotNull(export.snapshot).invoke().getValue("a")
                assertTrue((point - saved.second.getValue("a")).getDistance() < .1f)
            }
        }
    }

    @Test fun favoriteFilterCanBeClearedButNotToggledWhileBusy() {
        var selected by mutableStateOf(false)
        var busy by mutableStateOf(false)
        rule.setContent {
            OcTheme {
                CompositionLocalProvider(LocalLiterary provides false) {
                    FavoriteFilter(selected, !busy) { selected = !selected }
                }
            }
        }
        val chip = rule.onNodeWithText(context.getString(R.string.gp_favorites))
        chip.assertIsNotSelected().performClick().assertIsSelected()
        rule.runOnIdle { busy = true }
        chip.assertIsNotEnabled().assertIsSelected()
        rule.runOnIdle { busy = false }
        chip.assertIsEnabled().performClick().assertIsNotSelected()
    }

    @Test fun materialCheckboxHasOneToggleOwner() = verifyToggle(false)
    @Test fun miuixCheckboxHasOneToggleOwner() = verifyToggle(true)

    // Same ownership as the date row: hit the actual box, label, blank space and semantic action.
    private fun verifyToggle(miuix: Boolean) {
        var checked by mutableStateOf(false)
        var changes = 0
        rule.setContent {
            OcTheme {
                CompositionLocalProvider(LocalMiuixUi provides miuix) {
                    Row(Modifier.width(240.dp).heightIn(min = 48.dp).testTag("date-row")
                        .toggleable(checked, role = Role.Checkbox, onValueChange = { changes++; checked = it }),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null, Modifier.testTag("date-box"))
                        Text("核对日期", Modifier.testTag("date-label"))
                    }
                }
            }
        }
        val row = rule.onNodeWithTag("date-row")
        rule.onAllNodes(isToggleable()).assertCountEquals(1)
        rule.onNodeWithTag("date-box", useUnmergedTree = true).performTouchInput { click() }
        row.assertIsOn()
        rule.onNodeWithTag("date-label", useUnmergedTree = true).performTouchInput { click() }
        row.assertIsOff()
        row.performTouchInput { click(Offset(width * .93f, center.y)) }
        row.assertIsOn().performClick().assertIsOff()
        rule.runOnIdle { assertEquals(4, changes) }
    }

    @Test fun eventDeletionNamesTheStoredEventAndCountsThreeKindsOfLinks() {
        val date = Stamp(Timeline.DEFAULT_ERA_ID, 630, 9, 1)
        val end = TimelineEvent("end-1234", date, "决裂")
        val treaty = TimelineEvent("meet", date.copy(month = 8), "会盟", duration = EventDuration(endEventId = end.id))
        val table = CountryReigns("p", "country", periods = listOf(ReignPeriod("承明", date, sourceId = end.id)))
        val bond = Relation("bond", "p", "a", "b", phases = listOf(RelationPhase("turn", "反目", eventId = end.id)))
        val day = context.getString(R.string.tl_d_ymd, Timeline.DEFAULT_ERA.name, date.year, date.month, date.day)
        val message = context.getString(R.string.period_delete, "决裂 · $day · #end-1234", 3, 1, 1, 1)
        var deletes = 0
        rule.setContent {
            OcTheme {
                CompositionLocalProvider(LocalLiterary provides false, LocalMiuixUi provides false) {
                    TimelineEditDialog(end, listOf(Timeline.DEFAULT_ERA), emptyList(), listOf(treaty, end), emptyList(),
                        onDismiss = {}, onSave = {}, onDelete = { deletes++ }, tables = listOf(table), relations = listOf(bond))
                }
            }
        }
        val delete = context.getString(R.string.tl_delete)
        rule.onNodeWithText(delete).performClick()
        rule.onNodeWithText(message).assertIsDisplayed()
        val confirmation = hasAnyAncestor(isDialog() and hasAnyDescendant(hasText(message)))
        rule.onNode(hasText(context.getString(R.string.tl_cancel)) and confirmation).performClick()
        rule.onNodeWithText(message).assertDoesNotExist()
        rule.onNodeWithText(delete).assertIsEnabled()
        rule.runOnIdle { assertEquals(0, deletes) }
    }

    @Test fun typeDraftSurvivesSwitchCancellationAndPreviewRecreation() {
        val restore = StateRestorationTester(rule)
        val catalog = TypeCatalog("p", Settings(), emptyList(), emptyList())
        val name = catalog.active.first()
        val link = context.getString(R.string.rt_used, name, 0)
        fun text(id: Int) = rule.onNodeWithText(context.getString(id))
        var writes = 0
        var closes = 0
        restore.setContent {
            OcTheme {
                CompositionLocalProvider(LocalLiterary provides false) {
                    RelationTypeManager(catalog, emptyList(), Timeline("p"), { _, _ -> writes++ }) { closes++ }
                }
            }
        }
        val field = rule.onNode(hasSetTextAction())
        field.performTextInput("临时称谓")
        rule.onNodeWithText(link).performScrollTo().performClick()
        text(R.string.rp_review_exit).performClick()
        field.assertTextContains("临时称谓")
        rule.onNodeWithText(link).performScrollTo().performClick()
        text(R.string.slice_discard).performClick()
        field.performScrollTo().performTextInput("新盟约")
        text(R.string.rt_preview).performClick()
        text(R.string.rt_previous).performClick()
        field.assertTextContains("新盟约")
        text(R.string.rt_preview).performClick()
        restore.emulateSavedInstanceStateRestore()
        field.assertTextContains("新盟约")
        text(R.string.rt_confirm).assertDoesNotExist()
        text(R.string.tl_cancel).performClick()
        text(R.string.slice_discard).performClick()
        text(R.string.label_close).performClick()
        rule.runOnIdle { assertEquals(1, closes); assertEquals(0, writes) }
    }
}
