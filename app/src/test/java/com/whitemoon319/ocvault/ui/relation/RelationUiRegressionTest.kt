package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.relationTrashLabel
import com.whitemoon319.ocvault.ui.clearDefaultPositions
import com.whitemoon319.ocvault.ui.editPositions
import com.whitemoon319.ocvault.ui.saveDefaultPositions
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.eventReferences
import org.junit.Assert.*
import org.junit.Test

class RelationUiRegressionTest {
    private val a = listOf(.1f, .2f)
    private val b = listOf(.7f, .8f)
    private val moved = listOf(.3f, .4f)
    private val members = setOf("a", "b")
    private val legacy = Settings(graphPos = mapOf("a" to a, "b" to b, "other" to b))
    private val bond = Relation("12345678-abcdef", "p", "a", "b", type = "盟友")

    @Test fun firstFilteredDragCarriesOnlyThisProjectsLegacyPositions() {
        val saved = legacy.saveDefaultPositions("p", members, mapOf("a" to moved))
        val expected = mapOf("a" to moved, "b" to b)
        assertEquals(expected, saved.defaultRelationGraphView("p").graphPos)
        assertEquals(expected, saved.relationGraphViews.getValue("p").graphPos)
        assertEquals(legacy.graphPos, saved.graphPos)
        assertSame(saved, saved.saveDefaultPositions("p", members, mapOf("a" to moved)))
    }

    @Test fun relayoutThenDragDoesNotResurrectClearedMirrorsOrTouchOtherProjects() {
        val other = legacy.saveDefaultPositions("q", setOf("other"), mapOf("other" to moved))
        val saved = other.saveDefaultPositions("p", members, mapOf("a" to a))
        val cleared = saved.clearDefaultPositions("p", members)
        assertTrue(cleared.defaultRelationGraphView("p").graphPos.isEmpty())
        assertTrue(cleared.relationGraphViews.getValue("p").graphPos.isEmpty())
        assertEquals(mapOf("other" to b), cleared.graphPos)
        assertSame(cleared, cleared.clearDefaultPositions("p", members))
        val dragged = cleared.saveDefaultPositions("p", members, mapOf("b" to moved))
        assertEquals(mapOf("b" to moved), dragged.defaultRelationGraphView("p").graphPos)
        assertEquals(other.defaultRelationGraphView("q"), dragged.defaultRelationGraphView("q"))
        assertEquals(other.relationGraphViews["q"], dragged.relationGraphViews["q"])
    }

    @Test fun resetOfUnmigratedDefaultOnlyClearsItsFallback() {
        val cleared = legacy.clearDefaultPositions("p", members)
        assertEquals(mapOf("other" to b), cleared.graphPos)
        assertTrue(cleared.defaultRelationGraphView("p").graphPos.isEmpty())
    }

    @Test fun namedViewWritesStayBoundToTheirOriginalRecordAndKeepItsFilters() {
        val view = RelationView("v", "p", "会盟", listOf("盟友"), graphPos = mapOf("a" to a, "b" to b))
        assertSame(view, view.editPositions("q", "v") { emptyMap() })
        assertSame(view, view.editPositions("p", "v2") { emptyMap() })
        val cleared = view.editPositions("p", "v") { it - members }
        assertEquals(view.copy(graphPos = emptyMap()), cleared)
        val saved = cleared.editPositions("p", "v") { it + ("a" to moved) }
        assertEquals(view.copy(graphPos = mapOf("a" to moved)), saved)
        val settings = legacy.copy(relationGraphViewSets = mapOf("p" to RelationGraphViewSet(activeViewId = "v")))
        assertEquals("v", settings.activeRelationGraphViewId("p", setOf("v")))
        assertEquals(DEFAULT_RELATION_GRAPH_VIEW_ID, settings.activeRelationGraphViewId("p", setOf("v2")))
    }

    @Test fun listTailIncludesTheMeasuredFabAndBothGaps() {
        assertEquals(56.dp + 112.dp + 16.dp + Spacing.snug, relationListTail(56.dp, 112.dp))
        assertEquals(48.dp, relationListTail(0.dp, 104.dp) - relationListTail(0.dp, 56.dp))
    }

    private fun state(ready: Boolean = true, current: String = "p", project: String? = "p",
        axis: String = "p", loaded: Boolean = true, found: Boolean = false, date: Boolean = true) =
        pairState("p", "a", "b", current, ready, project, axis, loaded, found, date)

    @Test fun missingRequiresAllLoadsForTheRequestedProject() {
        assertEquals(PairState.Loading, state(ready = false, current = ""))
        assertEquals(PairState.Loading, state(project = null))
        assertEquals(PairState.Loading, state(axis = "q"))
        assertEquals(PairState.Loading, state(loaded = false))
        assertEquals(PairState.Missing, state())
        assertEquals(PairState.Ready, state(found = true))
    }

    @Test fun invalidRoutesAndSwitchedProjectsAreNotMissingPeople() {
        assertEquals(PairState.Invalid, state(date = false))
        assertEquals(PairState.Invalid, pairState("p", "a", "a", "p", true, "p", "p", true, true, true))
        assertEquals(PairState.Switched, state(current = "q", loaded = false))
    }

    @Test fun deleteImpactCountsEachRelationshipOnceIncludingStageOnlyReferences() {
        val day = Stamp("base", 630, 9, 1)
        val treaty = TimelineEvent("t", day, "会盟", duration = EventDuration(endEventId = "end"))
        val reign = ReignPeriod("承明", day, sourceId = "end")
        val table = CountryReigns("p", "country", periods = listOf(reign, reign.copy(sourceId = "other")))
        val phase = RelationPhase("turn", "反目", eventId = "end")
        val stageOnly = bond.copy(phases = listOf(phase))
        val twice = stageOnly.copy(id = "two", startEventId = "end")
        val refs = eventReferences("end", listOf(treaty, treaty.copy(id = "x", duration = null)),
            listOf(table), listOf(bond, stageOnly, twice))
        assertEquals(listOf(treaty), refs.endings)
        assertEquals(listOf(reign), refs.reigns)
        assertEquals(listOf(stageOnly, twice), refs.bonds)
        assertEquals(4, refs.total)
        assertEquals(0, eventReferences("unused", listOf(treaty), listOf(table), listOf(bond)).total)
    }

    @Test fun trashLabelDisambiguatesSameNamesWithoutBorrowingAnotherProjectsName() {
        val people = listOf(Oc("a", "p", "甲"), Oc("b", "p", "乙"), Oc("c", "q", "丙")).associateBy { it.id }
        val label = relationTrashLabel(bond, people)
        assertEquals("甲 · 乙 · #12345678", label)
        assertNotEquals(label, relationTrashLabel(bond.copy(id = "87654321"), people))
        assertEquals("甲 · #c · #12345678", relationTrashLabel(bond.copy(toId = "c"), people))
        assertEquals("#a · #b · #12345678", relationTrashLabel(bond, emptyMap()))
    }
}
