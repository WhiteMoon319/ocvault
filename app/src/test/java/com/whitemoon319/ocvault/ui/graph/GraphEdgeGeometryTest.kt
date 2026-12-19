package com.whitemoon319.ocvault.ui.graph

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphEdgeGeometryTest {
    private val start = Offset(0f, 0f)
    private val end = Offset(100f, 0f)

    @Test
    fun forwardHasOneArrowAtTheTargetSide() {
        val arrows = graphArrowheads(start, end, GraphEdgeDirection.Forward)

        assertEquals(1, arrows.size)
        assertTrue(arrows.single().tip.x > 50f)
    }

    @Test
    fun reverseHasOneArrowAtTheSourceSide() {
        val arrows = graphArrowheads(start, end, GraphEdgeDirection.Reverse)

        assertEquals(1, arrows.size)
        assertTrue(arrows.single().tip.x < 50f)
    }

    @Test
    fun mutualHasTwoArrows() {
        val arrows = graphArrowheads(start, end, GraphEdgeDirection.Mutual)

        assertEquals(2, arrows.size)
        assertTrue(arrows[0].tip.x > 50f)
        assertTrue(arrows[1].tip.x < 50f)
    }

    @Test
    fun noneAndDegenerateEdgesHaveNoArrow() {
        assertTrue(graphArrowheads(start, end, GraphEdgeDirection.None).isEmpty())
        assertTrue(graphArrowheads(start, start, GraphEdgeDirection.Forward).isEmpty())
    }
}
