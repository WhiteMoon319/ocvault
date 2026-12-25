package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.KnowledgeNote
import com.whitemoon319.ocvault.data.roleplay.Perspective
import org.junit.Assert.*
import org.junit.Test

class EraMigrationTest {
    @Test fun migratesEveryDateAndKeepsSourceReviewRequired() {
        val old = Stamp("a", 3, 6, 1)
        val next = old.copy(eraId = "b")
        val tl = Timeline("p", listOf(Era("a"), Era("b")), listOf(TimelineEvent(stamp = old)))
        val m = EraMigration(tl, "a")
        assertEquals(next, m.timeline().events.single().stamp)
        assertEquals(next, m.migrate(Oc(birth = old.copy(eraId = ""))).birth)
        assertEquals(next, m.migrate(Oc(death = old)).death)
        val rule = PlayVisibility(from = old, until = old.copy(year = 5), partnerId = "b")
        assertEquals(rule.copy(from = next, until = next.copy(year = 5)),
            m.migrate(Oc(playVisibility = mapOf("role" to rule))).playVisibility["role"])
        assertEquals(next, m.migrate(Relation(since = old)).since)
        assertEquals(next, m.migrate(Relation(until = old)).until)
        assertEquals(next, m.migrate(WorldEntry(founded = old)).founded)
        assertEquals(next, m.migrate(WorldEntry(ended = old)).ended)
        assertEquals(next, m.migrate(Article(stamp = old)).stamp)
        val fact = Perspective("x", old, old.copy(year = 4), eventId = "source", eventDigest = "old")
        assertEquals(fact.copy(from = next, until = next.copy(year = 4)),
            m.migrate(KnowledgeNote("k", "p", "o", fact)).fact)
    }

    private val meet = TimelineEvent("meet", Stamp("", 630, 8, 10), duration = EventDuration(endEventId = "split"))
    private val split = TimelineEvent("split", Stamp("other", 6, 9, 1))
    private val axis = Timeline("p", listOf(Era("base"), Era("other", "旧历", 625)), listOf(meet, split))
    private val bond = Relation("bond", "p", "a", "b", startEventId = meet.id,
        phases = listOf(RelationPhase(name = "反目", eventId = split.id)))

    @Test fun movingAnEraCannotReverseACrossEraTreaty() {
        val moved = requireNotNull(EraChange.edit(axis, axis.eras.first().copy(startAbsolute = 2)))
        val closed = bond.copy(id = "ended", phases = emptyList(), endEventId = split.id)
        val broken = bond.copy(id = "old", startEventId = "missing")
        val problems = moved.problems(listOf(bond, closed, broken, bond.copy(projectId = "outside")))
        assertEquals(listOf(meet), problems.events)
        assertEquals(listOf(bond, closed), problems.relations)
        assertEquals(axis.events, moved.next.events)
        assertTrue(EraChange.edit(axis, axis.eras.last().copy(name = "新历"))!!.problems(listOf(bond)).empty)
        assertNull(EraChange.edit(axis, Era("base", startAbsolute = Long.MAX_VALUE)))
    }

    @Test fun removalChecksMigratedManualDatesAndEventBindingsTogether() {
        val manual = meet.copy(id = "manual", duration = EventDuration(until = split.stamp))
        val sameEra = TimelineEvent("local", split.stamp.copy(day = 2),
            duration = EventDuration(until = split.stamp.copy(day = 3)))
        val shown = axis.copy(events = axis.events + manual + sameEra)
        val change = requireNotNull(EraChange.remove(shown, "other"))
        val dated = bond.copy(phases = listOf(RelationPhase(name = "反目", since = split.stamp)))
        val safe = dated.copy(id = "safe", startEventId = null, since = split.stamp.copy(month = 8))
        val issues = change.problems(listOf(bond, dated, safe))
        assertEquals(listOf(meet, manual), issues.events)
        assertEquals(listOf(bond, dated), issues.relations)
        assertEquals("base", change.next.events.last().duration!!.until!!.eraId)
        assertNull(EraChange.remove(change.next, "base"))
        assertNull(EraChange.remove(shown, "gone"))
    }

    @Test fun changingAnEraCannotCollapseTwoStagesOntoTheSameDay() {
        val fixed = RelationPhase(name = "疏远", since = Stamp("base", 631, 9, 1))
        val two = bond.copy(phases = bond.phases + fixed)
        val issues = EraChange.edit(axis, axis.eras.last().copy(startAbsolute = 626))!!.problems(listOf(two))
        assertEquals(listOf(two), issues.relations)
        assertTrue(issues.events.isEmpty())
    }
}
