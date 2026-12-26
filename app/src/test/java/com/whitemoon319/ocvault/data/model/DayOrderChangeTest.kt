package com.whitemoon319.ocvault.data.model

import com.whitemoon319.ocvault.data.repo.EraChange
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DayOrderChangeTest {
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private val meet = TimelineEvent("z", day, title = "会盟", updatedAt = 1)
    private val letter = TimelineEvent("a", day, title = "收信", updatedAt = 1)
    private val base = Timeline("p", events = listOf(letter, meet), updatedAt = 1)
    private val groups = listOf(listOf("z"), listOf("a"))
    private val save = DayOrderChange(base, day, groups)
    private val json = Json { encodeDefaults = true }
    private fun reload(value: Timeline) = json.decodeFromString<Timeline>(json.encodeToString(value))

    @Test fun savingReorderingAndRemovingSurviveRoundTripsAndPreserveTheOriginalRows() {
        val stored = reload(save.apply(reload(base))!!)
        assertTrue(base.dayOrders.isEmpty())
        assertEquals(base.events, stored.events)
        assertEquals(listOf(meet, letter), stored.chronological())
        assertEquals(setOf("z"), DayIndex(stored).boundary(day, "a", true)!!.included)
        val reversed = reload(DayOrderChange(stored, day, groups.reversed()).apply(stored)!!)
        assertEquals(setOf("a"), DayIndex(reversed).boundary(day, "z", true)!!.included)
        val cleared = reload(DayOrderChange(reversed, day, null).apply(reversed)!!)
        assertEquals(base, cleared)
        assertNull(DayIndex(cleared).boundary(day, "z", true))
    }

    @Test fun concurrentChangesRequireANewPreviewEvenIfTheEventIdsStillMatch() {
        val stored = save.apply(base)!!
        for (live in listOf(stored, base.copy(updatedAt = 2), base.copy(projectId = "other"),
            base.copy(events = listOf(letter.copy(title = "急信"), meet)), base.copy(events = listOf(meet)))) {
            assertNull(save.apply(live))
        }
        assertNull(DayOrderChange(stored, day, null).apply(stored.copy(updatedAt = 2)))
        assertNull(DayOrderChange(stored, day, groups).apply(stored))
        assertNull(DayOrderChange(base, day, null).apply(base))
    }

    @Test fun filingAlwaysChecksTheFullPartitionAndItsDependenciesAgain() {
        val linked = base.copy(events = listOf(letter.copy(causeIds = listOf("z")), meet))
        for (bad in listOf(groups.reversed(), listOf(listOf("z", "a")), groups.take(1), groups + groups,
            groups + listOf(emptyList()), groups + listOf(listOf("ghost")))) {
            assertNull(DayOrderChange(linked, day, bad).apply(linked))
        }
        val source = mutableListOf(mutableListOf("z"), mutableListOf("a"))
        val draft = DayOrderChange(linked, day, source)
        source[0].clear()
        assertEquals(groups, draft.apply(linked)!!.dayOrders.single().groups)
    }

    @Test fun staleClaimsCanBeRemovedByOriginalDateWithoutClearingAnotherDay() {
        val tomorrow = day.copy(day = 11)
        val unrelated = DayOrder(day.copy(day = 12), listOf(listOf("x"), listOf("y")))
        val moved = save.apply(base)!!.copy(events = base.events.map { it.copy(stamp = tomorrow) },
            dayOrders = listOf(DayOrder(day, groups), unrelated))
        assertNull(DayOrderChange(moved, tomorrow, groups).apply(moved))
        assertNull(DayOrderChange(moved, tomorrow, null).apply(moved))
        val cleared = DayOrderChange(moved, day, null).apply(moved)!!
        assertEquals(listOf(unrelated), cleared.dayOrders)
        assertEquals(moved.events, cleared.events)
        assertNotNull(DayOrderChange(cleared, tomorrow, groups).apply(cleared))
    }

    @Test fun deletingAnEraMigratesItsDayDeclarationsAlongWithTheEvents() {
        val era = Era("new", "新历", 301)
        val ordered = save.apply(base)!!.copy(eras = base.eras + era)
        val moved = EraChange.remove(ordered, day.eraId)!!.next
        val date = day.copy(eraId = era.id)
        assertEquals(date, moved.dayOrders.single().day)
        assertEquals(groups, DayIndex(reload(moved)).groups(date))
    }
}
