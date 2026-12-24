package com.whitemoon319.ocvault.ui.relation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.ui.graph.GraphEdgeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationExportTest {
    @Test fun oneCaptionOpensAllEdgesBetweenBothEndpoints() {
        val ab = Relation(id = "1", fromId = "b", toId = "a", type = "友")
        assertNull(relationStrokes(listOf(ab)).single().groupKey)
        val rows = listOf(ab, ab.copy(id = "2", fromId = "a", toId = "b"), ab.copy(id = "3"), ab.copy(id = "4"))
        val strokes = relationStrokes(rows)
        assertEquals(3, strokes.size)
        assertEquals("友 +3", strokes.first().label)
        assertEquals(listOf("a" to "b"), strokes.mapNotNull { it.groupKey })
    }

    @Test fun screenAndExportShareTheAvatarCenter() {
        val a = avatarCenter(Offset(150f, 648f), 288f, 3f)
        val b = avatarCenter(Offset(1050f, 648f), 288f, 3f)
        assertEquals(Offset(150f, 576f), a)
        val edge = requireNotNull(relationSegment(a, b, 0f, 72f, 84f, 12f, 60f, 60f, 192f))
        assertEquals(Offset(234f, 576f), edge.start)
        assertEquals(Offset(954f, 576f), edge.end)
    }

    @Test fun verticalEdgeClearsCaptionAndReversesWithDirection() {
        val a = Offset.Zero
        val b = Offset(0f, 150f)
        fun segment(from: Offset, to: Offset) = relationSegment(from, to, 0f, 24f, 24f, 5f, 25f, 25f, 62f)
        val edge = requireNotNull(segment(a, b))
        assertEquals(Offset(0f, 62f), edge.start)
        assertEquals(Offset(0f, 121f), edge.end)
        assertEquals(RelationSegment(edge.end, edge.start), segment(b, a))
        assertNull(segment(a, a))
        assertNull(segment(a, Offset(10f, 5f)))
    }

    @Test fun oppositeRelationsStayOnDifferentParallelLanes() {
        val ab = Relation(id = "1", fromId = "a", toId = "b", type = "友")
        val ba = ab.copy(id = "2", fromId = "b", toId = "a", direction = RelationDirection.Mutual)
        val strokes = relationStrokes(listOf(ba, ab))
        assertEquals(listOf("友 +1", ""), strokes.map { it.label })
        assertEquals(GraphEdgeDirection.Mutual, strokes.last().direction)
        val a = Offset.Zero
        val b = Offset(150f, 0f)
        val forward = requireNotNull(relationSegment(a, b, strokes.first().shift, 24f, 24f, 5f, 0f, 0f, 62f))
        val reverse = requireNotNull(relationSegment(b, a, strokes.last().shift, 24f, 24f, 5f, 0f, 0f, 62f))
        assertEquals(8f, reverse.middle.y - forward.middle.y, .001f)
        assertEquals(29f, forward.start.getDistance(), .001f)
    }

    @Test fun offscreenAvatarAndOutlyingLabelAreInsideThePage() {
        val boxes = listOf(Rect(160f, -18f, 210f, 68f), Rect(145f, 227f, 195f, 313f), Rect(-90f, 130f, 15f, 150f))
        val page = relationPage(boxes, false, emptyList())
        boxes.forEach { box ->
            val moved = box.translate(page.translation)
            assertTrue(moved.left >= EXPORT_MARGIN && moved.right <= page.width - EXPORT_MARGIN)
            assertTrue(moved.top >= page.header + EXPORT_MARGIN && moved.bottom <= page.footerTop - EXPORT_MARGIN)
        }
        assertEquals(page.footerTop, page.height, 0f)
        assertTrue(page.legend.isEmpty())
        assertTrue(relationPage(boxes, true, emptyList()).header > page.header)
    }

    @Test fun legendsWrapByWidthAndEachRowIsCentered() {
        val widths = listOf(100f, 120f, 160f)
        val page = relationPage(listOf(Rect(0f, 0f, 50f, 86f)), true, widths)
        val (a, b, c) = page.legend
        assertEquals(a.y, b.y, 0f)
        assertEquals(a.y + LEGEND_ROW, c.y, 0f)
        assertEquals(page.width, a.x + b.x + widths[1], .01f)
        assertEquals(page.width, c.x * 2 + widths[2], .01f)
        assertTrue(c.y < page.height)
    }

    @Test fun largePagesHaveBoundedAllocationAndKeepAspectRatio() {
        val page = relationPage(listOf(Rect(-1000f, 0f, 1600f, 800f)), false, List(90) { 82f })
        assertEquals(3072, page.pixelWidth)
        assertTrue(page.pixelHeight in 1..3072)
        assertEquals(page.width / page.height, page.pixelWidth.toFloat() / page.pixelHeight, .005f)
    }

    @Test fun shortEdgesKeepArrowsVisibleWithoutRearrangingTheGraph() {
        val edge = RelationSegment(Offset.Zero, Offset(0f, 12f))
        assertTrue(!edge.labelFits(38f, 20f, 1f))
        assertTrue(edge.labelSide(38f, 20f, 1f).x > 19f)
        val links = listOf(Relation(id = "ab", fromId = "a", toId = "b"))
        val positions = mapOf("a" to Offset(10f, 15f), "b" to Offset(10f, 83f))
        assertEquals(2f, exportSpacing(positions, links), 0f)
        assertEquals(1f, exportSpacing(positions.mapValues { it.value * 3f }, links), 0f)
        assertEquals(1f, exportSpacing(positions, emptyList()), 0f)
        assertEquals(3f, exportSpacing(positions.mapValues { it.value / 10f }, links), 0f)
    }
}
