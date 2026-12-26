package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.SliceAnchor
import org.junit.Assert.*
import org.junit.Test

class MomentPresentationTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("meeting-001", day, action = "两国会盟")
    private val letter = TimelineEvent("letter", day, "收信")
    private val axis = Timeline("p", events = listOf(meet, letter))

    @Test fun searchUnderstandsDisplayedTitleAndNumber() {
        assertTrue(meet.matchesPoint("  会盟 "))
        assertTrue(meet.matchesPoint("#MEETING-"))
        assertTrue(letter.matchesPoint("#letter"))
        assertFalse(letter.matchesPoint("#"))
        assertFalse(letter.matchesPoint("会盟"))
    }

    @Test fun bothSidesListOnlyConfirmedMembers() {
        val at = SliceAnchor(day, eventId = meet.id)
        assertTrue(axis.membersAt(at).isEmpty())
        val ordered = DayIndex(axis).preview(day, listOf(listOf(meet.id), listOf(letter.id)))!!
        assertEquals(listOf(meet), ordered.membersAt(at))
        val together = DayIndex(axis).preview(day, listOf(listOf(meet.id, letter.id)))!!
        assertEquals(listOf(meet, letter), together.membersAt(at))
        assertEquals(together.membersAt(at), together.membersAt(at.copy(before = true)))
        assertTrue(together.membersAt(at.copy(eventId = null)).isEmpty())
    }

    @Test fun sharedPrefixesRemainDistinctAndStableAcrossReordering() {
        val ids = listOf("abcdefgh-7", "abcdefgh-8", "abcd")
        val tags = memberSuffixes(ids)
        assertEquals(3, tags.values.toSet().size)
        assertEquals(tags, memberSuffixes(ids.reversed()))
    }
}
