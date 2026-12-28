package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class TrialBookTest {
    private val initial = Treaty.initial()
    private val fork = initial.fork("未寄之信", Treaty.defaultCut)
    private val child = fork.tracks.last()
    private val peace = Outcome("停兵，边关重开。", false, false, false)
    private val war = Outcome("烽烟四起。", true, true, true)

    @Test fun allFourCutsRespectTheActualDayOrderAndKnowledge() {
        val expected = listOf(emptyList(), listOf("meet"), listOf("meet"), listOf("meet", "letter"))
        for ((i, cut) in Treaty.cuts.withIndex()) {
            val line = initial.fork("分线", cut).tracks.last()
            assertEquals(expected[i], line.base.past.events.map { it.id })
            assertEquals(expected[i], line.base.past.dayOrders.flatMap { it.groups.flatten() })
            val a = line.base.people.getValue("a")
            assertEquals(if (i == 0) "书记" else "盟使", a.role)
            assertEquals(i > 0, line.allied)
            assertEquals(i > 0, "会盟记" in a.chapters)
            assertEquals(i == 3, line.knowsLetter)
            assertTrue(line.base.people.getValue("b").knowledge.isEmpty())
        }
        assertEquals(listOf("承明", "永安"), Treaty.reigns.map { ReignIndex(it, initial.main.base.past.eras).lookup(Treaty.day).single().period.name })
    }

    @Test fun writingDifferentEndingsCannotMoveOrLeakTheCut() {
        val after = fork.write(fork.main, war).write(child, peace)
        assertEquals(initial.main, fork.main)
        assertTrue(after.main.knowsLetter)
        assertFalse(after.main.alive || after.main.countryExists || after.main.allied)
        val saved = after.find(child.id)!!
        assertTrue(saved.alive && saved.countryExists && saved.allied)
        assertFalse(saved.knowsLetter)
        assertEquals(peace, saved.ending)
        assertEquals(war, after.main.ending)
        assertTrue(saved.occurrences().intersect(after.main.occurrences().toSet()).isEmpty())
        assertFalse(trialJson.encodeToString(saved).contains("密约"))
        assertEquals(after, TrialArchive.decode(TrialArchive.encode(after)))
    }

    @Test fun futureFactsAndEndpointsDoNotCrossIntoAnOngoingScene() {
        val later = Treaty.day.copy(month = 9)
        val start = Treaty.meeting.copy(duration = EventDuration(endEventId = "end"))
        val end = TimelineEvent("end", later, "会盟结束")
        val axis = Timeline(Treaty.project, events = listOf(start, Treaty.letter, end),
            dayOrders = listOf(DayOrder(Treaty.day, listOf(listOf("meet"), listOf("letter")))),
            pendingEvents = listOf(PendingEvent("draft", "回信", EventOrder("meet", "end"))))
        val rows = Treaty.source.map { it.entity() }.map { row ->
            val json = trialJson
            val next = when (row.id) {
                "timeline-${Treaty.project}" -> json.encodeToString(axis)
                "a" -> json.encodeToString(json.decodeFromString<Oc>(row.payload).copy(death = later))
                "zhao" -> json.encodeToString(json.decodeFromString<WorldEntry>(row.payload).copy(ended = later))
                "bond" -> json.encodeToString(json.decodeFromString<Relation>(row.payload).copy(endEventId = "end"))
                else -> row.payload
            }
            row.copy(payload = next)
        }
        val ready = readMainline(Treaty.owner, Treaty.project, rows, emptySet()) as MainlineRead.Ready
        val base = ready.freeze(Treaty.defaultCut, Treaty.cast)!!
        assertEquals(EventDuration(), base.past.events.single().duration)
        assertEquals(EventOrder(afterId = "meet"), base.past.pendingEvents.single().order)
        assertEquals("大昭", base.people.getValue("a").countries["zhao"])
        assertEquals(listOf("bond"), base.people.getValue("a").bonds)
        assertFalse(trialJson.encodeToString(base).contains("会盟结束"))
        assertNull(ready.freeze(Treaty.defaultCut.copy(history = child.history), Treaty.cast))
        assertNull(ready.freeze(Treaty.defaultCut.copy(stamp = later), Treaty.cast))
        assertNull(ready.freeze(Treaty.defaultCut.copy(occurrenceId = "draft"), Treaty.cast))
    }

    @Test fun badNamesDuplicateIdentitiesAndUnknownCutsAreRejected() {
        for (name in listOf(" ", "主线", "Main line", " main LINE ", " 未寄之信 ", "a\nb", "a".repeat(33)))
            assertThrows(IllegalArgumentException::class.java) { fork.fork(name, Treaty.defaultCut) }
        assertThrows(IllegalArgumentException::class.java) { fork.fork("分线", Treaty.defaultCut, child.id) }
        assertThrows(IllegalArgumentException::class.java) { initial.fork("分线", Treaty.defaultCut.copy(occurrenceId = "x")) }
        assertThrows(IllegalArgumentException::class.java) { fork.write(child, peace.copy(text = "")) }
        assertThrows(IllegalArgumentException::class.java) { fork.write(child, peace.copy(text = "x".repeat(12001))) }
    }

    @Test fun independentVersionsMergeInEitherDirectionButNeverSpliceAConflict() {
        val left = fork.write(child, peace)
        val right = fork.write(fork.main, war)
        val merged = left.merge(right)
        assertEquals(merged, right.merge(left))
        assertEquals(merged, merged.merge(left))
        assertEquals(merged, merged.merge(merged))
        assertEquals(merged, merged.write(merged.main, war))
        assertThrows(TrialConflict::class.java) { merged.write(child, war) }
        assertThrows(TrialConflict::class.java) { left.merge(fork.write(child, war)) }
        assertThrows(TrialConflict::class.java) { fork.merge(initial.fork(child.name, Treaty.cuts.first())) }
    }

    @Test fun restoreOneBranchKeepsIndependentEditsAndPreviousDrafts() {
        val backup = fork.write(child, peace)
        val before = backup.write(backup.tracks.last(), war).write(backup.main, war)
            .fork("别路", Treaty.cuts.first())
        val restored = before.restoreBranch(TrialArchive.decode(TrialArchive.encode(backup)), child.id)
        assertEquals(before.main, restored.main)
        assertEquals(before.tracks.last(), restored.tracks.last())
        assertEquals(listOf(peace, war, peace), restored.find(child.id)!!.versions.map { it.value })
        assertEquals(backup, initial.restoreBranch(backup, child.id))
        assertThrows(TrialConflict::class.java) { before.restoreBranch(backup, backup.main.id) }
        assertThrows(TrialConflict::class.java) { before.restoreBranch(backup, "not_here") }
    }

    @Test fun restoringANewerBranchPreservesEveryRevisionAndCanSyncBack() {
        val first = fork.write(child, peace)
        val second = first.write(first.find(child.id)!!, war)
        val backup = second.write(second.find(child.id)!!, peace)
        val local = first.write(first.main, war)
        val restored = local.restoreBranch(backup, child.id)
        assertEquals(backup.find(child.id), restored.find(child.id))
        assertEquals(local.main, restored.main)
        assertEquals(restored, restored.merge(backup))
        assertEquals(backup, fork.restoreBranch(backup, child.id))
    }

    @Test fun truncatedTamperedOrCrossProjectRestoreCannotPassValidation() {
        val book = fork.write(child, peace)
        val bytes = TrialArchive.encode(book)
        assertEquals(book, TrialArchive.read(bytes.inputStream()))
        val raw = bytes.decodeToString()
        for (bad in listOf(raw.dropLast(1), raw.replace("停兵", "出战"), raw.replace("oc-treaty-1", "oc-treaty-2"),
                raw.replace(Treaty.owner, "someone_else"), raw.replace("treaty_630", "elsewhere")))
            assertThrows(IllegalArgumentException::class.java) { TrialArchive.decode(bad.toByteArray()) }
        val huge = ByteArray(TrialArchive.limit + 1)
        assertThrows(IllegalArgumentException::class.java) { TrialArchive.read(huge.inputStream()) }
        val version = book.tracks.last().head!!
        for (bad in listOf(child.copy(base = child.base.copy(past = initial.main.base.past)),
                child.copy(versions = listOf(version.copy(previous = "missing")))))
            assertThrows(IllegalArgumentException::class.java) { TrialArchive.encode(TrialBook(listOf(initial.main, bad))) }
    }
}
