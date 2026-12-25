package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.repo.EraMigration
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class EncounterTest {
    private val day = Stamp("base", 630, 8, 10)
    private val end = Stamp("base", 630, 9, 1)
    private val meet = TimelineEvent("meet", day, "会盟", listOf("a", "b"))
    private val letter = TimelineEvent("letter", day, "密信", listOf("a"))
    private val part = TimelineEvent("break", end, "决裂")
    private val axis = Timeline("p", listOf(Era("base"), Era("other", "旧历", 625)), listOf(meet, letter, part))
    private val phase = RelationPhase("turn", "反目", eventId = part.id, fromAddress = "阁下")
    private val bond = Relation("r", "p", "a", "b", type = "结盟", startEventId = meet.id,
        fromAddress = "殿下", toView = "起疑", phases = listOf(phase))
    private val treaty = meet.copy(duration = EventDuration(endEventId = part.id))
    private val codec = Json { encodeDefaults = true }

    @Test fun pairSeparatesSharedActionsChangesAndChapters() {
        val chapter = Article("chapter", "p", eventId = meet.id)
        val linked = Article("linked", "p", linkedOcIds = listOf("a", "b"))
        val log = PairChronicle(axis, "b", "a", listOf(bond, bond.copy(id = "r2", projectId = "x")),
            listOf(chapter, chapter.copy(id = "letter", eventId = letter.id), chapter.copy(id = "other", projectId = "x"),
                chapter.copy(id = "same", eventId = null, stamp = day), linked))
        assertEquals(1, log.bonds.size)
        assertEquals(listOf("meet", "break", null), log.entries.map { it.event?.id })
        assertTrue(log.entries[0].together)
        assertEquals(ChangeKind.Start, log.entries[0].changes.single().kind)
        assertFalse(log.entries[1].together)
        assertEquals(ChangeKind.Phase, log.entries[1].changes.single().kind)
        assertEquals(listOf(chapter, linked), log.entries.flatMap { it.chapters })
        assertTrue(PairChronicle(axis, "a", "b", emptyList(), emptyList()).entries.single().changes.isEmpty())
    }

    @Test fun missingEventNeverBindsALetterOnTheSameDate() {
        val log = PairChronicle(axis.copy(events = listOf(letter, part)), "a", "b", listOf(bond),
            listOf(Article("c", "p", eventId = meet.id, stamp = day)))
        val lost = log.entries.single { it.missing }
        assertNull(lost.date)
        assertEquals("c", lost.chapters.single().id)
        assertFalse(lost.together)
        assertEquals(BondIssue.Missing, log.bonds.single().issue)
        assertFalse(TimelineMath.relationActiveAt(axis.eras, listOf(letter, part), bond, end))
    }

    @Test fun halfOpenAndBeforeUseSameCrossEraKeys() {
        val index = BondIndex(axis)
        val h = index.history(bond)
        val start = index.key(Stamp("other", 6, 8, 10))!!
        val stop = index.key(end)!!
        assertNull(h.at(start, before = true))
        assertEquals("殿下", h.at(start)!!.fromAddress)
        assertEquals("起疑", h.at(stop, before = true)!!.toView)
        assertEquals("阁下", h.at(stop)!!.fromAddress)
        assertEquals("", h.at(stop)!!.toView)
        assertEquals(listOf("反目"), h.at(stop)!!.typeList)
        assertEquals("结盟", bond.type)
        val closed = index.history(bond.copy(phases = emptyList(), endEventId = part.id))
        assertNotNull(closed.at(stop, true)); assertNull(closed.at(stop))
    }

    @Test fun ambiguousOrInvalidPhasesFailClosed() {
        val index = BondIndex(axis)
        assertEquals(BondIssue.Collision, index.history(bond.copy(phases = listOf(phase,
            phase.copy(id = "duplicate", eventId = null, since = Stamp("other", 6, 9, 1))))).issue)
        assertEquals(BondIssue.Outside, index.history(bond.copy(until = end)).issue)
        assertEquals(BondIssue.Reversed, index.history(bond.copy(until = day)).issue)
        assertEquals(BondIssue.Missing, index.history(bond.copy(endEventId = "gone")).issue)
        val moved = axis.copy(events = listOf(meet, part.copy(stamp = day.copy(day = 1))))
        assertEquals(BondIssue.Outside, BondIndex(moved).history(bond).issue)
        val deleted = BondIndex(axis.copy(events = listOf(meet))).history(bond)
        assertNull(deleted.at(index.key(end)!!)); assertEquals(BondIssue.Missing, deleted.issue)
    }

    @Test fun singleEventTracksEndAndDoesNotGenerateDays() {
        val saved = axis.replaceWorkEvent(meet, treaty)!!
        assertEquals(axis.events.map { it.id }, saved.events.map { it.id })
        val p = DurationIndex(saved).period(treaty)!!
        assertEquals(Progress.Outside, p.progress(day.copy(day = 9)))
        assertEquals(Progress.Active, p.progress(day))
        assertEquals(Progress.Active, p.progress(Stamp("other", 6, 8, 31)))
        assertEquals(Progress.Outside, p.progress(end))
        val moved = saved.replaceWorkEvent(part, part.copy(stamp = end.copy(day = 8)))!!
        assertEquals(Progress.Active, DurationIndex(moved).period(treaty)!!.progress(end))
        val removed = saved.replaceWorkEvent(part, null)!!
        assertEquals(Progress.Review, DurationIndex(removed).period(treaty)!!.progress(end))
        assertNull(saved.replaceWorkEvent(part, part.copy(stamp = day)))
        assertNull(saved.replaceWorkEvent(part, part.copy(stamp = day.copy(day = 1))))
        assertEquals(Progress.Active, DurationIndex(removed).period(treaty.copy(duration = EventDuration()))!!.progress(end))
    }

    @Test fun rejectsInvalidIntervalsAtWriteTime() {
        for (invalid in listOf(EventDuration(day), EventDuration(day.copy(day = 9)), EventDuration(end, part.id),
            EventDuration(endEventId = meet.id), EventDuration(endEventId = "gone"), EventDuration(end.copy(eraId = "gone")))) {
            assertNull(axis.replaceWorkEvent(meet, meet.copy(duration = invalid)))
        }
        assertNull(DurationIndex(axis).period(meet))
        assertNotNull(axis.replaceWorkEvent(meet, meet.copy(duration = EventDuration(end))))
    }

    @Test fun partialDatesAreNotFabricated() {
        val p = DurationIndex(axis).period(meet.copy(duration = EventDuration(Stamp(year = 631))))!!
        assertTrue(p.partial)
        assertEquals(Progress.Active, p.progress(end))
        assertEquals(Progress.Uncertain, p.progress(end.copy(year = 631)))
        assertEquals(Progress.Outside, p.progress(end.copy(year = 632)))
        assertEquals(Progress.Uncertain, p.progress(day.copy(day = 0)))
        val unknown = DurationIndex(axis).period(meet.copy(stamp = Stamp(year = 630), duration = EventDuration()))!!
        assertEquals(Progress.Uncertain, unknown.progress(day))
        assertEquals(Progress.Active, unknown.progress(day.copy(year = 631)))
    }

    @Test fun eraMigrationAndOverlayCleanupKeepDurationAndPhaseAnchors() {
        val manual = bond.copy(phases = listOf(phase.copy(eventId = null, since = end)))
        val start = TimelineEvent(id = meet.id, stamp = day, duration = EventDuration(end))
        val m = EraMigration(axis.copy(events = listOf(start)), "base")
        assertEquals("other", m.migrate(manual).phases.single().since!!.eraId)
        assertEquals("other", m.timeline().events.single().duration!!.until!!.eraId)
        val blank = part.copy(title = "", overrides = mapOf("a" to mapOf("role" to "盟使")))
        val cleared = TimelineMath.replaceMoment(axis.copy(events = listOf(treaty, blank)), "a", end, emptyMap(), clear = true)
        assertEquals(2, cleared.events.size)
    }

    @Test fun oldArchivesAndNewPayloadsRoundTrip() {
        val old = codec.decodeFromString<Relation>("""{"id":"r","fromView":"可信"}""")
        assertEquals("可信", old.fromView); assertEquals("", old.fromAddress); assertTrue(old.phases.isEmpty())
        assertNull(codec.decodeFromString<TimelineEvent>("""{"id":"E"}""").duration)
        val next = axis.copy(events = listOf(treaty, part))
        assertEquals(next, codec.decodeFromString<Timeline>(codec.encodeToString(next)))
        assertEquals(bond, codec.decodeFromString<Relation>(codec.encodeToString(bond)))
    }

    @Test fun phaseConflictsChooseAWholeSequence() {
        val local = codec.encodeToString(bond)
        val remote = codec.encodeToString(bond.copy(phases = listOf(phase.copy(name = "疏远"))))
        assertEquals(listOf("/phases"), ConflictMerge.choices(local, remote).map { it.key })
        val merged = ConflictMerge.merge(local, remote, setOf("/phases"))
        assertEquals(bond, codec.decodeFromString<Relation>(merged))
    }

    @Test fun movesPreviewOnlyNewBreakageIncludingCrossEraCollisions() {
        val closer = bond.copy(id = "until", phases = emptyList(), endEventId = part.id)
        val rival = bond.copy(id = "two", phases = listOf(phase, RelationPhase(name = "转冷", since = day.copy(day = 16))))
        val broken = bond.copy(id = "old", startEventId = "removed")
        fun blocked(on: Stamp) = invalidatedBonds(axis.eras, axis.events, part.id, on, listOf(bond, closer, rival, broken))
        assertTrue(blocked(day.copy(day = 29)).isEmpty())
        assertEquals(mapOf("two" to BondIssue.Collision), blocked(Stamp("other", 6, 8, 16)))
        assertEquals(mapOf("until" to BondIssue.Reversed, "r" to BondIssue.Outside, "two" to BondIssue.Outside),
            blocked(day.copy(day = 9)))
        assertTrue(invalidatedBonds(axis.eras, axis.events, letter.id, end, listOf(bond)).isEmpty())
    }

    @Test fun dependencyPreviewChangesOnlyForTheReferencedEvent() {
        val reign = ReignPeriod("承明", day, sourceId = meet.id)
        val table = CountryReigns("p", "country", periods = listOf(reign))
        fun links(r: Relation, t: CountryReigns) = EventLinks.forEvent("p", meet.id,
            listOf(r, bond.copy(id = "other", projectId = "q")), listOf(t))
        val shown = links(bond, table)
        assertEquals(setOf(bond.id), shown.relations.keys)
        assertEquals(listOf(reign), shown.reigns[table.id])
        assertNotEquals(shown, links(bond.copy(startEventId = null), table))
        assertNotEquals(shown, links(bond, table.copy(periods = listOf(reign.copy(start = end)))))
        assertEquals(shown, links(bond, table.copy(periods = listOf(reign, ReignPeriod("永安", day)))))
        assertEquals(shown, links(bond, table.copy(updatedAt = 22)))
    }

    @Test fun partialEndCannotImplyANonexistentDayAfterTheLastDay() {
        val last = day.copy(month = 12, day = 31)
        for (ending in listOf(last.copy(day = 0), last.copy(month = 0, day = 0))) {
            val e = meet.copy(stamp = last, duration = EventDuration(ending))
            assertEquals(DurationIssue.Reversed, DurationIndex(axis).period(e)!!.issue)
            assertNull(axis.replaceWorkEvent(meet, e))
            val possible = DurationIndex(axis).period(e.copy(stamp = last.copy(day = 30)))!!
            assertNull(possible.issue)
            assertEquals(Progress.Uncertain, possible.progress(last.copy(day = 30)))
            assertEquals(Progress.Outside, possible.progress(last))
        }
    }

    @Test fun duplicatesNeverRetargetAChapterOrOverwriteMultipleEvents() {
        val other = meet.copy(stamp = end)
        val damaged = axis.copy(events = axis.events + other)
        val chapter = Article("c", "p", stamp = day, eventId = meet.id)
        assertNull(ChapterTimeline(damaged).moment(chapter))
        assertNull(damaged.replaceWorkEvent(meet, meet.copy(title = "新标题")))
        assertNull(damaged.replaceWorkEvent(null, meet))
        assertNull(damaged.replaceWorkEvent(other, null))
        assertNull(axis.replaceWorkEvent(meet, meet.copy(stamp = day.copy(month = 0))))
        assertTrue(PairChronicle(damaged, "a", "b", listOf(bond), listOf(chapter)).entries.single { it.missing }.event == null)
    }

    @Test fun authorCanFindEitherAddressAndPhaseWithoutWritingAnythingBack() {
        assertEquals("阁下", bond.matchedDetail("阁"))
        assertEquals("反目", bond.matchedDetail("反目"))
        assertEquals("起疑", bond.matchedDetail("疑"))
        assertEquals("Your Highness", bond.copy(toAddress = "Your Highness").matchedDetail("highness"))
        assertNull(bond.matchedDetail(" "))
        assertNull(bond.matchedDetail("密约"))
        assertEquals("殿下", bond.fromAddress)
    }

    @Test fun clearingAnOcMomentNeverDeletesABlankStageSource() {
        val marker = TimelineEvent(part.id, end, overrides = mapOf("a" to mapOf("role" to "使者")))
        val original = axis.copy(events = listOf(meet, marker))
        val cleared = TimelineMath.replaceMoment(original, "a", end, emptyMap(), clear = true)
        assertTrue(cleared.events.single { it.id == marker.id }.overrides.isEmpty())
        assertTrue(TimelineMath.momentsOf(axis.eras, cleared.events, "a").isEmpty())
        val index = BondIndex(cleared)
        assertEquals("阁下", index.history(bond).at(index.key(end)!!)!!.fromAddress)
        assertEquals(cleared, TimelineMath.replaceMoment(cleared, "a", end, emptyMap(), clear = true))
    }
}
