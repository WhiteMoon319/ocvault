package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DayOrderTest {
    private val day = Stamp("base", 630, 8, 10)
    private val meet = TimelineEvent("meet", day, updatedAt = 1, overrides = mapOf("a" to mapOf("role" to "使者")))
    private val letter = TimelineEvent("letter", Stamp("alt", 6, 8, 10), updatedAt = 1, overrides = mapOf("a" to mapOf("role" to "使节")))
    private val base = Timeline("p", listOf(Era("base", "纪元", 1), Era("alt", "新历", 625)), listOf(meet, letter), updatedAt = 1)
    private val groups = listOf(listOf(meet.id), listOf(letter.id))
    private val together = listOf(groups.flatten())
    private val order = DayOrder(day, groups)
    private val axis = base.copy(dayOrders = listOf(order))

    @Test fun displayOrderCannotGrantAPartialDay() {
        val index = DayIndex(base)
        assertEquals(listOf("letter", "meet"), index.sorted().map { it.id })
        assertNull(index.groups(day))
        assertNull(index.boundary(day, meet.id, false))
        val preview = requireNotNull(index.preview(day, groups))
        assertEquals(axis, preview)
        assertEquals(groups.flatten(), preview.chronological().map { it.id })
        assertEquals(base, DayIndex(preview).preview(letter.stamp, null))
        assertTrue(base.dayOrders.isEmpty())
        assertEquals(axis, Json.decodeFromString<Timeline>(Json.encodeToString(axis)))
        assertFalse("dayOrders" in Json.encodeToString(base))
    }

    @Test fun anEventBoundaryIsAnEntirePrefix() {
        val index = DayIndex(axis)
        assertEquals(setOf("meet"), index.boundary(day, "letter", true)!!.included)
        assertEquals(setOf("meet"), index.boundary(letter.stamp, "meet", false)!!.included)
        assertNull(index.boundary(day, "absent", false))
        assertNull(index.boundary(day.copy(day = 11), "meet", false))
        val linked = base.copy(events = listOf(meet, letter.copy(overrides = emptyMap())))
        val simultaneous = DayIndex(DayIndex(linked).preview(day, together)!!)
        for (id in groups.flatten()) {
            assertTrue(simultaneous.boundary(day, id, true)!!.included.isEmpty())
            assertEquals(setOf("meet", "letter"), simultaneous.boundary(day, id, false)!!.included)
        }
    }

    @Test fun incompleteRepeatedOrAmbiguousRowsNeverUnlockAnEvent() {
        val index = DayIndex(axis)
        for (bad in listOf(emptyList(), listOf(emptyList()), groups.drop(1), groups + listOf(listOf("missing")),
            listOf(listOf("meet"), listOf("meet")), groups + listOf(emptyList()))) {
            assertNull(index.preview(day, bad))
            assertNull(DayIndex(axis.copy(dayOrders = listOf(DayOrder(day, bad)))).groups(day))
        }
        for (broken in listOf(axis.copy(events = axis.events + meet), axis.copy(events = listOf(meet)),
            axis.copy(events = axis.events + TimelineEvent("more", day)), axis.copy(pendingEvents = listOf(PendingEvent("meet"))),
            axis.copy(eras = axis.eras + axis.eras.first()), axis.copy(dayOrders = listOf(order, order)),
            axis.copy(dayOrders = listOf(order, order.copy(groups = groups.reversed()))),
            axis.copy(dayOrders = listOf(order, order.copy(day = day.copy(day = 11)))))) {
            assertNull(DayIndex(broken).groups(day))
        }
        val single = base.copy(events = listOf(meet))
        assertEquals(listOf(listOf("meet")), DayIndex(single).groups(day))
        for (bad in listOf(day.copy(day = 0), day.copy(month = 0), day.copy(eraId = "lost"))) {
            assertNull(DayIndex(single.copy(events = listOf(meet.copy(stamp = bad)))).groups(bad))
        }
    }

    @Test fun conflictingWritesToOneSlotMustBeSeparated() {
        fun canGroup(a: String, b: String, value: String = "2"): Boolean {
            val axis = base.copy(events = listOf(meet.copy(overrides = mapOf("a" to mapOf(a to "1"))),
                letter.copy(overrides = mapOf("a" to mapOf(b to value)))))
            return DayIndex(axis).valid(day, together)
        }
        assertFalse(canGroup("role", "role"))
        assertFalse(canGroup("f:item", "-item"))
        assertFalse(canGroup("+token", "f:ov-token"))
        assertFalse(canGroup("-ov-token", "+token"))
        assertTrue(canGroup("name", "role"))
        assertTrue(canGroup("role", "role", "1"))
    }

    @Test fun explicitCausesCannotOccurLaterOrSimultaneously() {
        val effect = letter.copy(causeIds = listOf("meet"), overrides = emptyMap())
        val index = DayIndex(base.copy(events = listOf(effect, meet)))
        assertTrue(index.valid(day, groups))
        assertFalse(index.valid(day, together))
        assertFalse(index.valid(day, groups.reversed()))
        val self = meet.copy(causeIds = listOf("meet"))
        assertFalse(DayIndex(base.copy(events = listOf(self, effect))).valid(day, groups))
    }

    @Test fun sameFieldUsesTheConfirmedOrderEvenForWholeDayAndEdits() {
        val people = listOf(Oc("a", "p", role = "书记"))
        assertEquals("使者", TimelineMath.castAt(people, base, day).single().role)
        assertEquals("使节", TimelineMath.castAt(people, axis, day).single().role)
        val changed = TimelineMath.replaceMoment(axis, "a", letter, mapOf("role" to "信使"))
        assertEquals(meet, changed.events.single { it.id == "meet" })
        assertEquals("信使", changed.events.single { it.id == "letter" }.overrides["a"]?.get("role"))
    }

    @Test fun unresolvedCrossDayClaimsAndBrokenCausesRequireReview() {
        val later = day.copy(day = 11)
        val duplicate = axis.copy(dayOrders = listOf(order, order.copy(day = later)))
        assertNull(DayIndex(duplicate).preview(day, groups))
        val cause = TimelineEvent("cause", later)
        val dependent = meet.copy(causeIds = listOf(cause.id))
        for (extra in listOf(emptyList(), listOf(cause))) {
            val bad = base.copy(events = listOf(dependent, letter) + extra)
            assertFalse(DayIndex(bad).valid(day, groups))
        }
        val good = base.copy(events = listOf(dependent, letter, cause.copy(stamp = day.copy(day = 9))))
        assertTrue(DayIndex(good).valid(day, groups))
    }

    @Test fun cardDeltaSeesEarlierGroupsButNeverGuessesFromTheId() {
        fun changes(timeline: Timeline) = TimelineMath.changesBefore(timeline.eras, timeline.chronological(), letter,
            DayIndex(timeline).boundary(day, "letter", true))
        assertEquals("使者", changes(axis).single().from)
        assertEquals("", changes(base).single().from)
    }
}
