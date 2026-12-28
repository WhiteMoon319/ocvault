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
        // updatedAt defaults to the wall clock. Always include it on both sides of the comparison.
        val snapshot = Json { encodeDefaults = true }
        val original = snapshot.encodeToString(input.axis)
        val result = input.previewDate("meet", twelve)!!
        assertTrue(result.has(LinkType.Chapter, DateEffect.Follows, "chapter"))
        assertTrue(result.has(LinkType.Chapter, DateEffect.Fixed, "manual"))
        assertTrue(result.has(LinkType.Scene, DateEffect.Follows, "s"))
        assertTrue(result.has(LinkType.Opening, DateEffect.Fixed, "room"))
        assertTrue(result.has(LinkType.Override, DateEffect.Follows, "a"))
        assertFalse(result.impacts.any { it.id == "foreign" })
        assertEquals(original, snapshot.encodeToString(input.axis))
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
        val removed = rows - a + a.copy(deleted = true)
        val partial = readDateSources("p", removed, setOf(a.id))!!
        assertTrue(partial.incomplete)
        assertTrue(partial.chapters.isEmpty())
        assertFalse(readDateSources("p", removed, setOf(wrong.id))!!.incomplete)
        assertTrue(readDateSources("p", rows + a.copy(id = "wrong"), emptySet())!!.incomplete)
        assertTrue(readDateSources("p", rows + a.copy(payload = "bad"), emptySet())!!.incomplete)
    }

    @Test fun targetMustBeARealDistinctDayInOneUnambiguousEra() {
        val eras = axis.eras + Era("local", "承明", 630)
        assertEquals(twelve, twelve.copy(eraId = "").trialTarget(eras, ten))
        assertNull(Stamp("local", 1, 8, 10).trialTarget(eras, ten))
        assertNull(twelve.trialTarget(eras + eras.first(), ten))
        assertNull(twelve.trialTarget(eras, ten.copy(eraId = "missing")))
        for (date in listOf(twelve.copy(month = 0), twelve.copy(month = 13), twelve.copy(day = 32),
            twelve.copy(day = 0), twelve.copy(year = 0), twelve.copy(year = Long.MAX_VALUE))) {
            assertNull(date.trialTarget(eras, ten))
        }
    }

    @Test fun flagsNewAmbiguityOnBothDaysWithoutFlaggingIdenticalWrites() {
        val one = TimelineEvent("a", ten, overrides = mapOf("person" to mapOf("role" to "A")))
        val two = one.copy(id = "b", overrides = mapOf("person" to mapOf("role" to "B")))
        val old = axis.copy(events = listOf(meet, one, two),
            dayOrders = listOf(DayOrder(ten, listOf(listOf("a"), listOf("b"), listOf("meet")))))
        assertTrue(trial(old).has(LinkType.Disputed, DateEffect.Review, "person"))
        val next = old.copy(events = listOf(meet, one.copy(stamp = twelve), two.copy(stamp = twelve)),
            dayOrders = listOf(DayOrder(twelve, listOf(listOf("a"), listOf("b")))))
        assertTrue(trial(next).has(LinkType.Disputed, DateEffect.Review, "person"))
        val same = axis.copy(events = listOf(meet, meet.copy(id = "second", stamp = twelve)))
        assertFalse(trial(same).impacts.any { it.type == LinkType.Disputed })
        assertFalse(trial(next.copy(dayOrders = emptyList())).impacts.any { it.type == LinkType.Disputed })
    }

    @Test fun groupMatesAreNotRankedAgainstEachOtherAndOpeningKeepsItsAnchor() {
        val day = DayIndex(axis).preview(ten, listOf(listOf("meet", "letter")))!!
        val anchor = SliceAnchor(ten, before = true, eventId = "letter")
        val rooms = listOf(OpeningLink("room", "p", anchor), OpeningLink("all", "p", SliceAnchor(ten), eventId = "meet"),
            OpeningLink("unrelated", "p", SliceAnchor(ten)), OpeningLink("other", "q", anchor))
        val preview = DateSources(day, openings = rooms).previewDate(meet.id, twelve)!!
        assertFalse(preview.impacts.any { it.effect == DateEffect.Blocked })
        assertTrue(preview.has(LinkType.DayGroups, DateEffect.Review, "meet"))
        assertTrue(preview.has(LinkType.SameDay, DateEffect.Fixed, "letter"))
        assertEquals(setOf("room", "all"), preview.impacts.filter { it.type == LinkType.Opening }.map { it.id }.toSet())
        assertEquals(ten, rooms.first().anchor.stamp)
    }

    @Test fun followsPlanAndPhaseButPreservesHistoricalEvidenceAndChecksWorldIntervals() {
        val rule = WorldNote("rule", "p", "root", "root", NoteKind.Rule, "盟约", text = "旧条款",
            eventId = meet.id, until = twelve)
        val link = WorldNote("link", "p", "root", "root", NoteKind.Link, "记事", target = TargetKind.Event, targetId = meet.id)
        val work = StoryWork("work", "会盟记", eventIds = listOf(meet.id), plans = listOf(WorkPlan("plan", "使团", eventId = meet.id)))
        val phase = RelationPhase("stage", "结盟", eventId = meet.id)
        val bond = Relation("bond", "p", "a", "b", phases = listOf(phase))
        val change = BondIndex(axis).history(bond).target(ChangeSlot(ChangeKind.Phase, phase.id), BondIndex(axis))!!
        val related = bond.addLink(change, "b", DialogueSource(true, "room", "line", "digest"))!!
        val reign = ReignPeriod("承明", ten, "reign", sourceId = meet.id)
        val result = DateSources(axis, works = listOf(work), worldNotes = listOf(rule, link), relations = listOf(related),
            reigns = listOf(CountryReigns("p", "root", periods = listOf(reign)))).previewDate(meet.id, twelve)!!
        assertTrue(result.has(LinkType.WorldRule, DateEffect.Blocked, "rule"))
        assertTrue(result.has(LinkType.WorldRule, DateEffect.Review, "link"))
        assertTrue(result.has(LinkType.Reign, DateEffect.Review, "reign"))
        assertTrue(result.has(LinkType.Work, DateEffect.Follows, "work"))
        assertTrue(result.has(LinkType.Plan, DateEffect.Follows, "plan"))
        assertTrue(result.has(LinkType.Phase, DateEffect.Follows, "stage"))
        assertTrue(result.has(LinkType.Dialogue, DateEffect.Review, "bond"))
        assertEquals(ten, related.dialogueLinks.single().date)
        assertEquals(ten, reign.start)
    }

    @Test fun detectsAnEndMovedBeforeAnotherStartAndADanglingCause() {
        val start = letter.copy(stamp = ten.copy(day = 9), duration = EventDuration(endEventId = meet.id))
        val trial = DateSources(axis.copy(events = listOf(meet.copy(causeIds = listOf("absent")), start)))
            .previewDate(meet.id, ten.copy(day = 8))!!
        assertTrue(trial.has(LinkType.Duration, DateEffect.Blocked, "letter"))
        assertTrue(trial.has(LinkType.Cause, DateEffect.Blocked, "absent"))
    }

    @Test fun movingOneMemberOnlyReversesStrictlyEarlierOrLaterGroups() {
        var partitions = 0
        var moves = 0
        for (n in 1..5) {
            val events = List(n) { TimelineEvent("item${n - it}", ten) }
            val ranks = IntArray(n)
            fun checkPartition(index: Int) {
                if (index < n) {
                    for (rank in 0 until n) {
                        ranks[index] = rank
                        checkPartition(index + 1)
                    }
                    return
                }
                val groups = (0..ranks.max()).map { r -> events.indices.filter { ranks[it] == r }.map { events[it].id } }
                if (groups.any { it.isEmpty() }) return
                partitions++
                for (rows in listOf(events, events.reversed())) {
                    val input = DateSources(Timeline("p", events = rows, dayOrders = listOf(DayOrder(ten, groups))))
                    for (i in events.indices) for (later in listOf(false, true)) {
                        val next = if (later) twelve else ten.copy(day = 8)
                        val result = input.previewDate(events[i].id, next)!!
                        val blocked = events.indices.filter { if (later) ranks[it] > ranks[i] else ranks[it] < ranks[i] }
                        val remaining = events.indices.filter { it != i && it !in blocked }
                        assertEquals(blocked.map { events[it].id }.toSet(),
                            result.impacts.filter { it.effect == DateEffect.Blocked }.map { it.id }.toSet())
                        assertEquals(remaining.map { events[it].id }.toSet(),
                            result.impacts.filter { it.effect == DateEffect.Fixed }.map { it.id }.toSet())
                        assertEquals(ten, input.axis.events.single { it.id == events[i].id }.stamp)
                        val saved = DateChange(input, result).apply(input, 101)
                        if (blocked.isNotEmpty()) assertNull(saved) else {
                            val live = DateSources(requireNotNull(saved))
                            val entry = saved.dateRevisions.single()
                            assertEquals(input.axis.dayOrders, entry.removedOrders)
                            assertTrue(saved.dayOrders.isEmpty())
                            val restored = DateChange(live, live.previewUndo(entry.id)!!).apply(live, 102)!!
                            assertEquals(input.axis.dayOrders, restored.dayOrders)
                            assertEquals(rows.map { if (it.id == events[i].id) it.copy(updatedAt = 102) else it }, restored.events)
                        }
                        moves++
                    }
                }
            }
            checkPartition(0)
        }
        assertEquals(633, partitions)
        assertEquals(12204, moves)
    }
}
