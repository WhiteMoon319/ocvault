package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ProjectLinesTest {
    private val axis = (readMainline(Treaty.owner, Treaty.project, Treaty.source.map { it.entity() },
        emptySet()) as MainlineRead.Ready).axis
    private val main = ProjectLines.initial(Treaty.project)
    private val sample = main.branch(Treaty.bases.getValue(Treaty.defaultCut), "收到密信", "云外")
    private val child = sample.active
    private val ending = Outcome("南渡", false, false, false)

    @Test fun onlyUseConfirmedOrderAndKeepSimultaneousGroupsTogether() {
        for ((i, cut) in Treaty.cuts.withIndex()) {
            val event = axis.events.single { it.id == cut.occurrenceId }
            assertEquals(cut, axis.cutAt(event, cut.before))
            assertEquals(listOf(0, 1, 1, 2)[i], axis.inheritedCount(cut))
        }
        assertNull(axis.copy(dayOrders = emptyList()).cutAt(Treaty.letter, true))
        val tied = axis.copy(dayOrders = listOf(DayOrder(Treaty.day, listOf(listOf("meet", "letter")))))
        assertEquals(2, tied.inheritedCount(tied.cutAt(Treaty.meeting, false)!!))
    }

    @Test fun uniqueCoarseDatesRemainUsableWithoutInventingADay() {
        val e = TimelineEvent(stamp = Stamp(year = 1880))
        val coarse = Timeline("coarse", events = listOf(e))
        assertNull(coarse.cutAt(e, true)!!.occurrenceId)
        assertEquals(1, coarse.inheritedCount(coarse.cutAt(e, false)!!))
        assertNull(coarse.copy(events = listOf(e, e.copy(id = "other"))).cutAt(e, false))
        assertNull(coarse.cutAt(e.copy(title = "changed"), false))
    }

    @Test fun branchEventsAreIndependentOfFutureMainlineEdits() {
        val saved = child.withEvent(null, TimelineEvent("abc", child.nextStamp(), "渡口重开", causeIds = listOf("meet")))
        val edited = saved.withEvent(saved.added.first(), saved.added.first().copy(title = "改稿"))
        assertEquals(listOf("两国会盟", "改稿"), edited.axis(axis.copy(events = emptyList())).events.map { it.title })
        assertEquals(listOf("letter", "meet"), main.active.axis(axis).events.map { it.id })
        assertEquals(child, saved.withEvent(saved.added.first(), null))
        assertThrows(IllegalArgumentException::class.java) { child.withEvent(Treaty.meeting, null) }
        assertThrows(IllegalArgumentException::class.java) { child.withEvent(null, Treaty.letter) }
        assertThrows(IllegalArgumentException::class.java) { child.withEvent(null, TimelineEvent(stamp = Stamp(year = 625))) }
        assertThrows(IllegalArgumentException::class.java) { child.withEvent(null,
            TimelineEvent(stamp = child.nextStamp(), causeIds = listOf("letter"))) }
    }

    @Test fun historyAndNamesSurviveReopeningInAnotherLocale() {
        val changed = sample.write(ending).write(ending.copy(text = "西归")).write(ending)
        val versions = changed.active.versions
        assertEquals(3, versions.size)
        assertEquals(versions[1].id, versions[2].previous)
        assertSame(changed, changed.write(ending))
        assertNull(changed.main.ending)
        for (invalid in listOf(" ", "Main line", " 主线 ", "云外", "a".repeat(33))) assertFalse(changed.accepts(invalid))
        assertEquals(changed, trialJson.decodeFromString<ProjectLines>(trialJson.encodeToString(changed)).checked(Treaty.project))
        assertThrows(IllegalArgumentException::class.java) { changed.checked("other") }
    }

    @Test fun sampleCopiesEveryDraftAndNeverAssumesTheFirstBranchWasSelected() {
        val old = Treaty.initial().fork("旧稿", Treaty.defaultCut)
        val edited = old.write(old.tracks.last(), ending.copy(fall = true))
        val more = edited.write(edited.tracks.last(), ending).fork("又一线", Treaty.cuts.first())
        val imported = ProjectLines.sample(more, edited.tracks.last().id)
        assertEquals(3, imported.lines.size)
        assertEquals(more.tracks[1].versions, imported.active.versions)
        assertEquals(more.tracks[1].base, imported.active.base)
        assertEquals(imported.main, ProjectLines.sample(more, "missing").active)
    }
}
