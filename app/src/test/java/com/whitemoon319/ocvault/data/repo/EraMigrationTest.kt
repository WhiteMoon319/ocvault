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
}
