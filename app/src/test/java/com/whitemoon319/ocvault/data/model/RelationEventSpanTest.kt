package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationEventSpanTest {
    private val era = Era(id = "era-1", name = "公元", startAbsolute = 1)
    private val eras = listOf(era)
    private fun stamp(year: Long) = Stamp(eraId = era.id, year = year)
    private val eventA = TimelineEvent(id = "e-a", stamp = stamp(600), title = "相识")
    private val eventB = TimelineEvent(id = "e-b", stamp = stamp(620), title = "决裂")
    private val events = listOf(eventA, eventB)

    @Test
    fun eventBoundSpanFollowsEventStamp() {
        val rel = Relation(fromId = "oc1", toId = "oc2", startEventId = "e-a", endEventId = "e-b")
        val span = TimelineMath.relationSpan(eras, events, rel)

        assertEquals(stamp(600), span.since)
        assertEquals(stamp(620), span.until)
        assertEquals("相识", span.startEventTitle)
        assertEquals("决裂", span.endEventTitle)
        assertFalse(span.staleStart)
        assertFalse(span.staleEnd)
    }

    @Test
    fun movedEventMovesRelation() {
        val rel = Relation(fromId = "oc1", toId = "oc2", startEventId = "e-a")
        val moved = listOf(eventA.copy(stamp = stamp(590)))

        assertEquals(stamp(590), TimelineMath.relationSpan(eras, moved, rel).since)
        assertFalse(TimelineMath.relationActiveAt(eras, moved, rel, stamp(585)))
        assertTrue(TimelineMath.relationActiveAt(eras, moved, rel, stamp(595)))
    }

    @Test
    fun deletedEventMarksStaleInsteadOfForever() {
        val rel = Relation(fromId = "oc1", toId = "oc2", startEventId = "gone")
        val span = TimelineMath.relationSpan(eras, events, rel)

        assertNull(span.since)
        assertTrue(span.staleStart)
    }

    @Test
    fun manualStampStillAppliesWhenNoEventBound() {
        val rel = Relation(fromId = "oc1", toId = "oc2", since = stamp(610))
        assertTrue(TimelineMath.relationActiveAt(eras, events, rel, stamp(615)))
        assertFalse(TimelineMath.relationActiveAt(eras, events, rel, stamp(605)))
    }
}
