package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.repo.readDateSources
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DateReviewTest {
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val twelve = ten.copy(day = 12)
    private val meet = TimelineEvent("meet", ten, "会盟", overrides = mapOf("a" to mapOf("role" to "盟使")))
    private val letter = TimelineEvent("letter", ten, "密信")
    private val axis = Timeline("p", events = listOf(meet, letter))
    private fun DateReview.has(type: LinkType, effect: DateEffect, id: String) =
        impacts.any { it.type == type && it.id == id && it.effect == effect }
    private fun trial(t: Timeline = axis) = DateSources(t).previewDate(meet.id, twelve)!!

    @Test fun confirmedOrderAndCausalityCannotBeReversedByMovingOnlyTheMeeting() {
        val declared = DayIndex(axis).preview(ten, listOf(listOf(meet.id), listOf(letter.id)))!!
        assertTrue(trial(declared).has(LinkType.Order, DateEffect.Blocked, letter.id))
        val caused = axis.copy(events = listOf(letter.copy(causeIds = listOf(meet.id)), meet))
        assertTrue(trial(caused).has(LinkType.Cause, DateEffect.Blocked, letter.id))
        assertTrue(trial().has(LinkType.SameDay, DateEffect.Fixed, letter.id))
        assertFalse(trial().impacts.any { it.effect == DateEffect.Blocked })
    }

    @Test fun explicitBoundsAndUndatedScenesAreCheckedFromBothSides() {
        val next = letter.copy(stamp = ten.copy(day = 11), orderBounds = EventOrder(afterId = meet.id))
        val t = axis.copy(events = listOf(next, meet), pendingEvents = listOf(PendingEvent("draft", "回忆", EventOrder(meet.id, next.id))))
        assertTrue(trial(t).has(LinkType.Order, DateEffect.Blocked, next.id))
        assertTrue(trial(t).has(LinkType.Order, DateEffect.Blocked, "draft"))
        val own = t.copy(events = listOf(meet.copy(orderBounds = EventOrder(beforeId = next.id)), next))
        assertTrue(trial(own).has(LinkType.Order, DateEffect.Blocked, meet.id))
    }

    @Test fun linkedChaptersFollowWhileManualDatesOldOpeningsAndOriginalStayIntact() {
        val a = Article("chapter", "p", "旧稿", "作者原稿", eventId = meet.id, stamp = ten,
            scenes = listOf(ChapterScene("s", "会谈", eventId = meet.id)))
        val input = DateSources(axis, chapters = listOf(a, a.copy(id = "foreign", projectId = "q"),
            Article("manual", "p", stamp = ten)), openings = listOf(OpeningLink("room", "p", SliceAnchor(ten, eventId = meet.id))))
        val original = Json.encodeToString(input.axis)
        val result = input.previewDate("meet", twelve)!!
        assertTrue(result.has(LinkType.Chapter, DateEffect.Follows, "chapter"))
        assertTrue(result.has(LinkType.Chapter, DateEffect.Fixed, "manual"))
        assertTrue(result.has(LinkType.Scene, DateEffect.Follows, "s"))
        assertTrue(result.has(LinkType.Opening, DateEffect.Fixed, "room"))
        assertTrue(result.has(LinkType.Override, DateEffect.Follows, "a"))
        assertFalse(result.impacts.any { it.id == "foreign" })
        assertEquals(original, Json.encodeToString(input.axis))
        assertEquals(ten, ChapterTimeline(input.axis).moment(a))
        assertEquals("作者原稿", a.body)
    }

    @Test fun catchesIntervalsAndKeepsOfficeDatesIndependentFromTheirSources() {
        val bond = Relation("bond", "p", "a", "b", startEventId = meet.id, until = ten.copy(day = 11))
        val office = ReignPeriod("使者", ten, "office", office = true, sourceId = meet.id)
        val t = axis.copy(events = listOf(meet.copy(duration = EventDuration(ten.copy(day = 11))), letter))
        val r = DateSources(t, relations = listOf(bond), reigns = listOf(CountryReigns("p", "c", periods = listOf(office))),
            knowledge = listOf(EvidenceLink("n", "a", "meet"))).previewDate("meet", twelve)!!
        assertTrue(r.has(LinkType.Start, DateEffect.Follows, "bond"))
        assertTrue(r.has(LinkType.Relation, DateEffect.Blocked, "bond"))
        assertTrue(r.has(LinkType.Duration, DateEffect.Blocked, "meet"))
        assertTrue(r.has(LinkType.Office, DateEffect.Review, "office"))
        assertTrue(r.has(LinkType.Knowledge, DateEffect.Review, "n"))
        assertEquals(ten, office.start)
    }

    @Test fun detectsLostOrderingOnDestinationForAnotherPair() {
        val end = TimelineEvent("end", twelve)
        val t = Timeline("p", events = listOf(meet, letter.copy(stamp = twelve), end),
            dayOrders = listOf(DayOrder(twelve, listOf(listOf("letter"), listOf("end")))))
        val bond = Relation("r", "p", "a", "b", startEventId = "letter", endEventId = "end")
        assertNull(BondIndex(t).history(bond).issue)
        val r = DateSources(t, relations = listOf(bond)).previewDate(meet.id, twelve)!!
        assertTrue(r.has(LinkType.Relation, DateEffect.Blocked, "r"))
    }

    @Test fun rejectsUnknownOrDuplicateSourcesAndSameAbsoluteDay() {
        val t = axis.copy(eras = axis.eras + Era("other", "承明", 630))
        assertNull(DateSources(t).previewDate("meet", Stamp("other", 1, 8, 10)))
        assertNull(DateSources(t).previewDate("meet", twelve.copy(eraId = "missing")))
        assertNull(DateSources(t).previewDate("meet", twelve.copy(day = 0)))
        assertNull(DateSources(t).previewDate("missing", twelve))
        assertNull(DateSources(t.copy(events = t.events + meet)).previewDate("meet", twelve))
        assertNull(DateSources(t.copy(pendingEvents = listOf(PendingEvent("meet")))).previewDate("meet", twelve))
    }

    @Test fun sourceRejectsStaleIdentityConflictAndCrossProjectDataWithoutCopyingPrivateText() {
        fun row(id: String, kind: Kind, text: String) = ItemEntity("author", id, kind.wire, payload = text)
        val project = row("p", Kind.Project, Json.encodeToString(Project(id = "p")))
        val t = row("timeline-p", Kind.Timeline, Json.encodeToString(axis))
        val a = row("a", Kind.Article, Json.encodeToString(Article("a", "p", body = "hidden", eventId = "meet")))
        val note = row("n", Kind.Knowledge, Json.encodeToString(KnowledgeNote("n", "p", "a", Perspective("private", ten, eventId = "meet"))))
        val wrong = row("b", Kind.Article, Json.encodeToString(Article("b", "q", eventId = "meet")))
        val rows = listOf(project, t, a, note, wrong)
        val input = readDateSources("p", rows, emptySet())!!
        assertFalse(input.incomplete)
        assertEquals("", input.chapters.single().body)
        assertEquals(listOf(EvidenceLink("n", "a", "meet")), input.knowledge)
        assertNull(readDateSources("p", rows, setOf(t.id)))
        assertTrue(readDateSources("p", rows, setOf(a.id))!!.incomplete)
        assertTrue(readDateSources("p", rows + a.copy(id = "wrong"), emptySet())!!.incomplete)
        assertTrue(readDateSources("p", rows + a.copy(payload = "bad"), emptySet())!!.incomplete)
    }
}
