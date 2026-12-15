package com.whitemoon319.ocvault.ui

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class WorkSpaceTest {
    private val work = StoryWork(id = "w", title = "来信", outline = "倒叙", volumes = listOf(Volume("卷一")))
    private val second = work.copy(id = "w2", title = "别传")
    private val project = Project(id = "p", works = listOf(work, second))
    private val letter = TimelineEvent("letter", Stamp(year = 11), "来信", actorIds = listOf("lin", "du"))
    private val leave = TimelineEvent("leave", Stamp(year = 10), "出发", actorIds = listOf("du"))
    private val time = Timeline("p", events = listOf(letter, leave))
    private val first = Article("a", "p", workId = "w", book = "卷一", linkedOcIds = listOf("lin")).atEvent(letter)

    @Test fun existingOutlineIsNotASynopsis() {
        val old = Json.decodeFromString<StoryWork>("""{"id":"w","title":"来信","outline":"倒叙"}""")
        assertEquals("", old.synopsis)
        assertEquals("倒叙", old.outline)
        assertTrue(old.plans.isEmpty() && old.clues.isEmpty())
    }

    @Test fun creationAndEditingKeepBookDetailsSeparateFromPlanning() {
        val new = StoryWork(title = "新作", synopsis = "一封旧信")
        val created = project.withWork(new)
        assertEquals("", created.work(new.id)!!.outline)
        assertEquals(created, created.withWork(new.copy(id = "duplicate")))
        val updated = created.editWork("w") { it.copy(synopsis = "新的简介") }
            .editWork("w") { it.withSource(true, "letter", true) }
        assertEquals(work.copy(synopsis = "新的简介", eventIds = listOf("letter")), updated.work("w"))
        assertEquals(second, updated.work("w2"))
        assertEquals(updated, updated.editWork("w") { it.copy(title = second.title) })
        assertEquals(updated, updated.editWork("missing") { new })
    }

    @Test fun planningSurvivesSerializationAndDoesNotNeedAnyChapters() {
        val next = work.copy(
            synopsis = "简介",
            plans = listOf(WorkPlan(title = "线索", eventId = "letter"), WorkPlan(title = "主角", ocId = "third")),
            clues = listOf(WorkClue(title = "信封", setupId = "a")),
        ).withSource(true, "leave", true).withSource(false, "guest", true)
        assertEquals(next, Json.decodeFromString<StoryWork>(Json.encodeToString(next)))
        val sources = WorkSources(next, emptyList(), time)
        assertEquals(listOf(leave, letter), sources.events)
        assertEquals(setOf("lin", "du", "guest", "third"), sources.ocIds)
    }

    @Test fun automaticLinksAndManualPinsAreIndependentAndScoped() {
        val pinned = work.withSource(true, "letter", true).withSource(true, "letter", true)
        assertEquals(listOf("letter"), pinned.eventIds)
        val unpinned = pinned.withSource(true, "letter", false)
        val foreign = first.copy(id = "x", projectId = "other", linkedOcIds = listOf("foreign"))
        val sibling = first.copy(id = "y", workId = "w2", linkedOcIds = listOf("sibling")).atEvent(leave)
        val refs = WorkSources(unpinned, listOf(first, foreign, sibling), time)
        assertEquals(setOf("lin", "du"), refs.ocIds)
        assertEquals(listOf(first), refs.chaptersAt("letter"))
        assertEquals(listOf(letter), refs.events)
        assertEquals(listOf("lin"), first.linkedOcIds)
        assertTrue(WorkSources(unpinned, emptyList(), time).ocIds.isEmpty())
    }

    @Test fun unavailableEventsRemainRepairableAndUndatedChaptersStayVisible() {
        val other = letter.copy(id = "same-day")
        val old = first.copy(id = "old", eventId = null)
        val loose = old.copy(id = "loose", stamp = null)
        val refs = WorkSources(work, listOf(first, old, loose), time.copy(events = listOf(other)))
        assertEquals(listOf(first), refs.chaptersAt("letter"))
        assertEquals(listOf(old), refs.chaptersAt("same-day"))
        assertEquals(listOf(loose), refs.unplaced)
    }

    @Test fun clueReopensWhenAChapterLeavesTheWork() {
        val clue = WorkClue(title = "纸船", setupId = "a", payoffId = "b")
        assertTrue(clue.resolvedIn(setOf("a", "b")))
        assertFalse(clue.resolvedIn(setOf("b")))
        assertFalse(clue.copy(payoffId = null).resolvedIn(setOf("a")))
    }

    @Test fun emptyVolumesRemainAndEventDatesDoNotChangeManuscriptOrder() {
        val early = first.copy(id = "b", book = "卷二").atEvent(leave)
        val loose = first.copy(id = "c", book = "").atEvent(null)
        val p = project.withVolumes("w", listOf(Volume("序"), Volume("卷一")))
        val chapters = listOf(loose, early, first)
        val volumes = p.directory("w", chapters)
        assertEquals(listOf("序", "卷一", "卷二"), volumes.map { it.name })
        assertEquals(listOf(first, early, loose), chapters.inManuscriptOrder(volumes))
        assertEquals(listOf(early, first, loose), ChapterTimeline(time).chronology(chapters))
    }
}
