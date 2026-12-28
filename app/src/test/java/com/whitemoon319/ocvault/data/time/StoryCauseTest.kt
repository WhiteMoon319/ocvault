package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import org.junit.Assert.*
import org.junit.Test

class StoryCauseTest {
    private val pid = "letters"
    private val book = ProjectLines.initial(pid)
    private val actor = Oc("hero", pid, "旅人")
    private val receive = TimelineEvent("receive", Stamp(year = 8), "收信", actorIds = listOf(actor.id))
    private val send = TimelineEvent("send", Stamp(year = 18), "出发寄信", actorIds = listOf(actor.id), causeIds = listOf(receive.id))
    private val axis = Timeline(pid, events = listOf(receive, send))
    private val message = "潮涨时，在旧桥等我。"
    private fun point(e: TimelineEvent) = Focus(book.selected, e)
    private fun world(axis: Timeline, lines: ProjectLines): WorldIndex {
        val root = WorldEntry("port", pid, title = "海港", content = "水边", linkedOcIds = listOf(actor.id))
        return WorldIndex(root, listOf(root), listOf(actor), emptyList(), axis, emptyList(), lines.mainCauses(axis))
    }
    private fun review(axis: Timeline, lines: ProjectLines) = CharacterArchive(Project(id = pid), actor,
        mapOf(actor.id to actor), axis, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), false)
        .lintPlan(lines.mainCauses(axis))

    @Test fun t05FutureLetterIsAnAuthorLinkWithoutRetroactiveKnowledgeOrAnotherOccurrence() {
        val linked = book.connectCause(axis, point(send), point(receive), message)
        val saved = TimeTrack.pack(linked).unpack(TimeTrack.key(pid))
        val cause = saved.studio.causes.single()
        assertTrue(cause.current(saved, axis))
        assertEquals(message, cause.text)
        assertEquals(axis, saved.active.axis(axis))
        val index = world(axis, saved)
        assertTrue(index.diagnostics().isEmpty())
        assertEquals(listOf(send.id), WorldSnapshot(index, null).story[receive.id])
        val at = WorldSnapshot(index, SliceAnchor(receive.stamp))
        assertTrue(at.story.isEmpty())
        assertEquals(listOf(receive), at.history)
        assertEquals(listOf(send.id), WorldSnapshot(index, null).effects[receive.id])
        val life = axis.biographyOf(actor, saved.mainCauses(axis))
        assertTrue(life.indexOf(receive.title) < life.indexOf(send.title))
        assertTrue(life.contains("跨时因果 · 出发寄信 → 收信"))
        val plan = review(axis, saved)
        assertEquals(2, plan.eventCount)
        assertTrue(plan.requests.single().entry.toString().contains("作者已声明跨时因果"))
        for (output in listOf(life, plan.toString(), linked.readingCopy(axis, "航行", false))) assertFalse(message in output)
        val refs = saved.references(axis, setOf(send.id), emptyList(), emptyList())
        assertTrue("出发寄信 → 收信" in refs)
        val clipped = saved.clip(axis, setOf(send.id), refs)
        assertFalse(cause.current(clipped, axis))
        assertTrue(clipped.mainCauses(axis).isEmpty())
        assertEquals(saved, clipped.restorePiece(axis, clipped.active.clips.single()))
        assertEquals(book, saved.removeCause(cause))
        assertThrows(IllegalArgumentException::class.java) { saved.connectCause(axis, point(send), point(receive), "重寄") }
        assertThrows(IllegalArgumentException::class.java) { saved.connectCause(axis, point(receive), point(send), "顺时") }
    }

    @Test fun onlyTheDeclaredPairCanExplainAnExistingReverseCauseAndUnrelatedErrorsSurvive() {
        val bad = receive.copy(causeIds = listOf(send.id, "missing"))
        val original = axis.copy(events = listOf(bad, send))
        val linked = book.connectCause(original, point(send), point(bad), message)
        assertTrue(WorldIssue.Causality to bad.id in world(original, book).diagnostics())
        assertEquals(listOf(WorldIssue.Missing to bad.id), world(original, linked).diagnostics())
        val plan = review(original, linked)
        assertTrue(plan.incomplete)
        assertTrue(plan.requests.toString().contains("普通前因缺失"))
        val edited = original.copy(events = listOf(bad, send.copy(title = "改稿")))
        assertTrue(WorldIssue.Causality to bad.id in world(edited, linked).diagnostics())
        assertFalse(review(edited, linked).requests.toString().contains("作者已声明"))
    }

    @Test fun overlappingLoopsShareEventsWithoutReplayingThemOrInvalidatingEachOther() {
        // 收信 → 起航 → 寄信 → 返航。寄信促成收信，返航促成起航。
        val sail = receive.copy(id = "sail", stamp = Stamp(year = 12), title = "起航", causeIds = listOf(receive.id))
        val mail = send.copy(causeIds = listOf(sail.id))
        val home = send.copy(id = "home", stamp = Stamp(year = 20), title = "返航", causeIds = listOf(mail.id))
        val route = axis.copy(events = listOf(receive, sail, mail, home))
        val other = "下一次潮涨前出海。"
        val linked = book.connectCause(route, point(mail), point(receive), message)
            .connectCause(route, point(home), point(sail), other)
        val saved = TimeTrack.pack(linked).unpack(TimeTrack.key(pid))
        val index = world(route, saved)
        val first = mapOf(receive.id to listOf(mail.id))
        assertEquals(first, WorldSnapshot(index, SliceAnchor(mail.stamp)).story)
        val all = WorldSnapshot(index, null)
        assertEquals(first + (sail.id to listOf(home.id)), all.story)
        assertEquals(route.events, all.history)
        assertEquals(route.events.zipWithNext().associate { (a, b) -> a.id to listOf(b.id) }, all.effects)
        val plan = review(route, saved)
        assertEquals(4, plan.eventCount)
        assertEquals(2, Regex("作者已声明跨时因果").findAll(plan.requests.toString()).count())
        assertFalse(message in plan.toString() || other in plan.toString())
        val revised = route.copy(events = route.events.dropLast(1) + home.copy(title = "靠岸"))
        assertEquals(first, WorldSnapshot(world(revised, saved), null).story)
        assertEquals(listOf(message, other), saved.studio.causes.map { it.text })
    }

    @Test fun unknownMonthTiedDatesAndOtherLinesCannotSupplyAnImplicitOrdering() {
        fun connect(axis: Timeline) = book.connectCause(axis, point(axis.events.last()), point(axis.events.first()), message)
        val date = Stamp(year = 8, month = 6, day = 1)
        val uncertain = axis.copy(events = listOf(receive, send.copy(stamp = date)))
        assertThrows(IllegalArgumentException::class.java) { connect(uncertain) }
        val same = uncertain.copy(events = listOf(receive.copy(stamp = date), send.copy(stamp = date)))
        assertThrows(IllegalArgumentException::class.java) { connect(same) }
        val ordered = same.copy(dayOrders = listOf(DayOrder(date, listOf(listOf(receive.id), listOf(send.id)))))
        val linked = connect(ordered)
        assertEquals(1, linked.mainCauses(ordered).size)
        assertTrue(linked.mainCauses(same).isEmpty())
        val fork = book.branch(book.freezeParent(MainlineRead.Ready(axis, null, emptyList(), emptySet()), receive, false)!!,
            receive.title, "另一岸")
        val crossed = fork.connectCause(axis, Focus(fork.selected, receive), point(receive), message).at(book.selected)
        assertTrue(crossed.mainCauses(axis).isEmpty())
        assertEquals(review(axis, book), review(axis, crossed))
    }
}
