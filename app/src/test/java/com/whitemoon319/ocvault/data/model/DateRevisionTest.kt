package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DateRevisionTest {
    private val ten = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val twelve = ten.copy(day = 12)
    private val meet = TimelineEvent("meet", ten, "会盟", note = "private-note", updatedAt = 1)
    private val letter = TimelineEvent("letter", ten, "密信", updatedAt = 1)
    private val axis = Timeline("p", updatedAt = 1, events = listOf(meet, letter))
    private val chapter = Article("a", "p", "private-title", "private-draft", eventId = "meet",
        scenes = listOf(ChapterScene("s", "private-scene", eventId = "meet")))
    private val bond = Relation("b", "p", "x", "y", startEventId = "meet")
    private val source = DateSources(axis, chapters = listOf(chapter), relations = listOf(bond))
    private fun DateSources.move(day: Stamp = twelve) = DateChange(this, previewDate("meet", day)!!)
    private fun DateSources.undo(id: String = axis.dateRevisions.single().id) = DateChange(this, previewUndo(id)!!)
    private fun DateSources.moved() = copy(axis = move().apply(this, 42)!!)
    private fun DateSources.changed(events: List<TimelineEvent>) = copy(axis = axis.copy(events = events))

    @Test fun reopenedHistoryRestoresJustTheDayAndPreservesIndependentChanges() {
        val moved = source.moved()
        val entry = moved.axis.dateRevisions.single()
        assertEquals(ten, entry.before)
        assertEquals(twelve, entry.after)
        assertEquals(42L, entry.changedAt)
        assertEquals(setOf("a", "b", "s", "letter"), entry.references.map { it.id }.toSet())
        assertEquals("a", entry.references.single { it.id == "s" }.owner)
        assertFalse(Json.encodeToString(entry).contains("private-"))
        assertEquals(twelve, ChapterTimeline(moved.axis).moment(chapter))
        assertEquals(twelve, BondIndex(moved.axis).span(bond).since)
        val restored = Json.decodeFromString<Timeline>(Json.encodeToString(moved.axis))
        val edited = restored.events.first().copy(title = "改名", note = "新设定", overrides = mapOf("x" to mapOf("role" to "使者")))
        val live = moved.changed(listOf(edited, letter)).copy(chapters = listOf(chapter.copy(body = "后来改写")))
        val result = live.undo().apply(live, 84)!!
        assertEquals(edited.copy(stamp = ten, updatedAt = 84), result.events.first())
        assertEquals(letter, result.events.last())
        assertEquals(ten, ChapterTimeline(result).moment(chapter))
        assertEquals(ten, BondIndex(result).span(bond).since)
        assertEquals(entry.copy(undoneAt = 84), result.dateRevisions.single())
        assertNull(DateSources(result).previewUndo(entry.id))
        assertEquals("后来改写", live.chapters.single().body)
    }

    @Test fun staleVersionsIdenticalLookingLinksAndFalsifiedReportsCannotBeApplied() {
        val change = source.move()
        val first = change.apply(source)!!
        assertNull(change.apply(source.copy(axis = first)))
        assertNull(change.apply(source.copy(versions = mapOf("a" to DateVersion(2, 3, 4, 5)))))
        assertNull(change.apply(source.copy(knowledge = listOf(EvidenceLink("new", "x", "meet")))))
        assertNull(change.apply(source.copy(relations = listOf(bond.copy(until = ten.copy(day = 20))))))
        assertNull(change.apply(source.copy(incomplete = true)))
        val partial = source.copy(incomplete = true)
        assertNull(partial.move().apply(partial))
        val blocked = source.changed(listOf(meet, letter.copy(causeIds = listOf("meet"))))
        val invalid = blocked.move()
        assertNull(invalid.apply(blocked))
        assertNull(DateChange(blocked, invalid.report.copy(impacts = emptyList())).apply(blocked))
        assertNull(DateChange(source, change.report.copy(orders = listOf(DayOrder(ten, listOf(listOf("meet")))))).apply(source))
    }

    @Test fun undoChecksCurrentIntervalsAndCausalLinksEvenAfterTheOriginalReferencesDisappear() {
        val moved = source.moved()
        val newBond = bond.copy(startEventId = null, since = ten.copy(day = 11), endEventId = "meet")
        val linked = moved.copy(relations = listOf(newBond), chapters = emptyList())
        assertFalse(linked.undo().report.allowed)
        assertNull(linked.undo().apply(linked))
        val changed = moved.changed(listOf(moved.axis.events.first().copy(causeIds = listOf("letter")), letter.copy(stamp = ten.copy(day = 11))))
        assertNull(changed.undo().apply(changed))
        val replaced = moved.copy(chapters = listOf(chapter.copy(id = "new")))
        assertNull(moved.undo().apply(replaced))
        assertTrue(replaced.undo().report.impacts.any { it.id == "new" })
        assertNotNull(replaced.undo().apply(replaced))
    }

    @Test fun restoresOnlyTheTwoRemovedPartitionsAndRejectsRepartitionOrChangedMembership() {
        val old = DayOrder(ten, listOf(listOf("letter"), listOf("meet")))
        val next = DayOrder(twelve, listOf(listOf("one"), listOf("two")))
        val other = DayOrder(ten.copy(day = 20), listOf(listOf("a", "b")))
        val t = axis.copy(events = axis.events + listOf(letter.copy(id = "one", stamp = twelve),
            letter.copy(id = "two", stamp = twelve), letter.copy(id = "a", stamp = other.day), letter.copy(id = "b", stamp = other.day)),
            dayOrders = listOf(old, other, next))
        val moved = source.copy(axis = t).moved()
        assertEquals(listOf(other), moved.axis.dayOrders)
        assertEquals(listOf(old, next), moved.axis.dateRevisions.single().removedOrders)
        val independent = other.copy(groups = listOf(listOf("b"), listOf("a")))
        val live = moved.copy(axis = moved.axis.copy(dayOrders = listOf(independent)))
        val undo = live.undo().apply(live)!!
        assertEquals(setOf(independent, old, next), undo.dayOrders.toSet())
        assertEquals(old.groups, DayIndex(undo).groups(ten))
        assertEquals(next.groups, DayIndex(undo).groups(twelve))
        val overlap = DayIndex(moved.axis).preview(twelve, next.groups + listOf(listOf("meet")))!!
        for (input in listOf(moved.copy(axis = overlap), moved.changed(moved.axis.events + letter.copy(id = "new")),
            moved.changed(moved.axis.events.filterNot { it.id == "two" }))) {
            assertFalse(input.undo().report.allowed)
            assertNull(input.undo().apply(input))
        }
    }

    @Test fun restoredPartitionIsUsedWhenRecheckingNewSameDayRelationship() {
        val ordered = DayIndex(axis).preview(ten, listOf(listOf("letter"), listOf("meet")))!!
        val input = source.copy(axis = ordered, relations = listOf(bond.copy(startEventId = "letter", endEventId = "meet")))
        val moved = input.moved()
        val back = moved.undo().apply(moved)!!
        assertEquals(ordered.dayOrders, back.dayOrders)
        assertNull(BondIndex(back).history(input.relations.single()).issue)
    }

    @Test fun malformedOrCrossDayDeclarationsCannotBeLostOrInjected() {
        for (row in listOf(DayOrder(ten, listOf(listOf("absent"))), DayOrder(ten.copy(day = 20), listOf(listOf("meet"))))) {
            val damaged = source.copy(axis = axis.copy(dayOrders = listOf(row)))
            assertNull(damaged.move().apply(damaged))
            val moved = source.moved()
            val forged = moved.axis.dateRevisions.single().copy(removedOrders = listOf(row))
            val live = moved.copy(axis = moved.axis.copy(dateRevisions = listOf(forged)))
            assertNull(live.undo().apply(live))
        }
    }

    @Test fun onlyTheLastActiveMoveOfThisEventCanBeUndoneEvenWhenADateRepeats() {
        val one = source.moved()
        val two = one.copy(axis = one.move(ten).apply(one, 43)!!)
        val three = two.moved()
        val (first, second, last) = three.axis.dateRevisions.map { it.id }
        assertNull(three.previewUndo(first))
        assertNull(three.previewUndo(second))
        val back = three.copy(axis = three.undo(last).apply(three)!!)
        assertNull(back.previewUndo(last))
        val again = back.copy(axis = back.undo(second).apply(back)!!)
        assertNotNull(again.undo(first).apply(again))
        assertNull(one.changed(listOf(meet.copy(stamp = ten.copy(day = 14)))).previewUndo(first))
        assertNull(one.changed(listOf(letter)).previewUndo(first))
        assertNull(one.copy(axis = one.axis.copy(dateRevisions = one.axis.dateRevisions + one.axis.dateRevisions)).previewUndo(first))
    }

    @Test fun missingReferenceIdsDoNotCreateUnusableHistory() {
        val badScene = ChapterScene("", "无编号", eventId = meet.id)
        val bad = source.copy(chapters = listOf(chapter.copy(scenes = listOf(badScene))))
        val change = bad.move()
        assertTrue(change.report.incomplete)
        assertFalse(change.report.allowed)
        assertNull(change.apply(bad))
    }

    @Test fun partialOldDatesRemainPartialAndAnEraCannotBeSilentlyRebased() {
        val dates = listOf(Timeline.DEFAULT_ERA, Era("regnal", "承明", 630))
        val input = source.copy(axis = axis.copy(eras = dates, events = listOf(meet.copy(stamp = ten.copy(day = 0, eraId = "")))))
        val shifted = input.copy(axis = input.move(Stamp("regnal", 1, 8, 12)).apply(input)!!)
        val entry = shifted.axis.dateRevisions.single()
        assertEquals(ten.copy(day = 0), entry.before)
        assertEquals(entry.before, shifted.undo().apply(shifted)!!.events.single().stamp)
        fun check(eras: List<Era>) = shifted.copy(axis = shifted.axis.copy(eras = eras)).previewUndo(entry.id)
        assertNull(check(dates.drop(1)))
        assertNull(check(dates.map { it.copy(startAbsolute = it.startAbsolute + 1) }))
        assertNotNull(check(dates.reversed()))
        assertNotNull(check(dates.map { it.copy(name = "新名") }))
    }
}
