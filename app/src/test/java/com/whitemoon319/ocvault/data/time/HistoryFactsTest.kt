package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class HistoryFactsTest {
    private val rows = Treaty.source.map { it.entity() }
    private val read = readMainline(Treaty.owner, Treaty.project, rows, emptySet()) as MainlineRead.Ready
    private val axis = read.axis
    private val live = HistoryFacts.read(axis, rows, emptySet())
    private val main = ProjectLines.initial(Treaty.project)
    private fun ProjectLines.branchAt(event: TimelineEvent, label: String) =
        branch(requireNotNull(freezeParent(read, event, false, live)), event.title, label)
    private fun ProjectLines.view(event: TimelineEvent, before: Boolean = false) =
        resolveAt(axis, requireNotNull(anchorAt(axis, event, before)), live)

    @Test fun sameDayBeforeAndAfterUseOneHistoryAndOnlyConfirmedFacts() {
        val start = main.view(Treaty.meeting, true)
        assertTrue(start.events.isEmpty() && start.facts.relations.isEmpty() && start.chapters.isEmpty())
        val signed = main.view(Treaty.letter, true)
        assertEquals("盟使", signed.facts.people.first().role)
        assertEquals(Treaty.meeting, signed.origins["a"]?.get("role"))
        assertEquals("同盟", signed.facts.relations.single().type)
        assertEquals(setOf("chapter"), signed.chapters)
        assertTrue(signed.facts.notes.isEmpty())
        assertEquals("密约", main.view(Treaty.letter).facts.notes.single().fact.text)
        val child = main.branchAt(Treaty.meeting, "西岸")
        assertTrue(child.view(Treaty.meeting).facts.notes.isEmpty())
        assertEquals(2, child.view(Treaty.meeting).facts.reigns.size)
        assertThrows(IllegalArgumentException::class.java) { child.resolveAt(axis, signed.anchor, live) }
        assertThrows(TrialConflict::class.java) { HistoryFacts.read(axis, rows, setOf("treaty_note")) }
    }

    @Test fun aNewRunCannotRestoreExpiredKnowledgeOrFutureBirthDeathAndDissolution() {
        val expiry = Stamp(year = 631)
        val draft = TimelineEvent("later", expiry, "来年", overrides = mapOf("zhao" to mapOf("title" to "复国")))
        val prepared = live.copy(people = live.people.map { it.copy(death = expiry) } +
            Oc("future", Treaty.project, "未出生", birth = expiry),
            worlds = live.worlds.map { it.copy(ended = expiry) },
            notes = live.notes.map { it.copy(fact = it.fact.copy(until = expiry)) })
        val fork = main.branch(main.freezeParent(read, Treaty.letter, false, prepared)!!, "信", "折返")
        val child = fork.edit(fork.active.withEvent(null, draft))
        val later = child.active.added.single()
        val nested = child.branchAt(later, "港口")
        val snap = TimeTrack.pack(nested).unpack(TimeTrack.key(Treaty.project)).at(nested.selected)
        assertEquals("密约", snap.view(Treaty.letter).facts.notes.single().fact.text)
        val after = snap.view(later)
        assertTrue(after.facts.notes.isEmpty())
        assertEquals(setOf("a", "b"), after.facts.people.map { it.id }.toSet())
        assertEquals("复国", after.facts.worlds.single { it.id == "zhao" }.title)
        val parents = live.people.map { it.copy(name = "主线新名") }
        assertEquals("甲", snap.active.namesAt(axis, later, parents)["a"])
        val cut = snap.clip(axis, setOf(later.id), emptyList())
        assertEquals("大昭", cut.view(Treaty.letter).facts.worlds.single { it.id == "zhao" }.title)
        assertEquals(after, cut.restorePiece(axis, cut.active.clips.single()).view(later))
    }

    @Test fun t06ReorderedRetellingsAndFlashbacksLeaveOneOccurrenceAndNoCrossLineKnowledge() {
        val fork = main.branchAt(Treaty.meeting, "未收信")
        val chapter = Article("chapter2", Treaty.project, "交替")
        val witness = chapter.copy(id = "witness", title = "证词")
        val left = Focus(fork.selected, Treaty.meeting)
        val right = Focus(main.selected, Treaty.letter)
        val book = fork.bind(axis, left, chapter, "救人", "a", false).at(main.selected)
            .bind(axis, right, chapter, "来信", "b", true).at(fork.selected)
            .bind(axis, left, chapter, "回忆", "a", false)
            .bind(axis, left, witness, "再述", "b", true)
        val story = book.reorder(book.studio.scenes[2], -1)
        val saved = story.view(Treaty.meeting)
        assertEquals(listOf(Treaty.meeting), saved.events)
        assertEquals(setOf("chapter", "chapter2", "witness"), saved.chapters)
        assertEquals(book.view(Treaty.meeting), saved)
        assertTrue(saved.facts.notes.isEmpty())
        val project = Project(id = Treaty.project)
        val chapters = listOf(chapter.copy(order = 2, body = "剧透", chapterOutline = "秘密"), witness.copy(order = 1))
        fun render(lines: ProjectLines) = lines.readerOutline(project, axis, chapters, live.people, chapter.id)
        assertEquals("证词\n1. 再述 · 乙\n\n交替\n1. 救人\n2. 回忆\n3. 来信 · 乙\n", render(story))
        assertFalse(render(story).contains("甲"))
        assertNotEquals(render(book), render(story))
        assertThrows(IllegalArgumentException::class.java) { render(story.clip(axis, setOf(Treaty.meeting.id), emptyList())) }
        assertEquals("密约", story.at(main.selected).view(Treaty.letter).facts.notes.single().fact.text)
    }

    @Test fun t03AndT07AStoppedClockDoesNotExtendAHostGrantOrTransferItToAnImage() {
        val fork = main.branchAt(Treaty.meeting, "镜海")
        val third = fork.branchAt(Treaty.meeting, "灯塔")
        val home = BodyRef(fork.active.history, "b")
        val host = BodyRef(main.active.history, "a")
        val speed = third.lines.associate { it.id to if (it == main.main) 0L else 1L }
        val event = Focus(main.selected, Treaty.letter)
        val image = Focus(third.selected, Treaty.meeting)
        val borrowed = third.at(main.selected).advance(speed).perform(Move.Share, home, host)
            .join(axis, event, image, true, "远影", viewers = setOf("b"))
        val members = mapOf("a" to "甲", "b" to "乙")
        val scene = borrowed.openChat(axis, event, members, "甲板")
        val room = scene.studio.chats.single()
        val packet = TimePacket(Treaty.source.sortedBy { it.id }, scene).validate()
        val grant = packet.options(axis, room, "a").single()
        assertTrue(packet.options(axis, room, "b").isEmpty())
        assertFalse(packet.dialogue(axis, room, "a", null).system.contains("密约"))
        val allowed = packet.dialogue(axis, room, "a", grant)
        assertTrue(allowed.system.contains("密约"))
        assertFalse(allowed.system.contains("收到密信"))
        assertNull(allowed.tools)
        assertThrows(IllegalArgumentException::class.java) { packet.dialogue(axis, room, "b", grant) }
        val other = scene.openChat(axis, event, members, "另一场")
        assertThrows(IllegalArgumentException::class.java) {
            packet.copy(book = other).dialogue(axis, other.studio.chats.last(), "a", grant)
        }
        val limited = packet.copy(source = packet.source.map { source ->
            if (source.id != "a") source else {
                val oc = trialJson.decodeFromString<Oc>(source.payload)
                source.copy(payload = trialJson.encodeToString(oc.copy(playVisibility =
                    mapOf("knowledge:treaty_note" to PlayVisibility(hidden = true)))))
            }
        })
        assertTrue(limited.options(axis, room, "a").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { limited.dialogue(axis, room, "a", grant) }
        val next = scene.say(axis, room, "a", "晚安").advance(speed)
        val existing = next.studio.chats.single()
        assertTrue(packet.copy(book = next).options(axis, existing, "a").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { packet.copy(book = next).dialogue(axis, existing, "a", grant) }
        val back = next.perform(Move.Return, home, host)
        assertEquals(back.studio.tick(main.selected, 1), back.studio.tick(main.selected, 2))
        for (node in listOf(2, 1, 2, 1)) assertEquals(if (node == 1) home.nativeMind else host.nativeMind,
            back.studio.replay(back, node)[host].controller)
        assertEquals("晚安", back.studio.chats.single().lines.single().text)
        assertFalse(existing.validNow(back, axis))
        val distant = back.at(third.selected).openChat(axis, image, members, "远处")
        val thirdRequest = packet.copy(book = distant).dialogue(axis, distant.studio.chats.last(), "b", null)
        assertFalse(thirdRequest.toString().contains("密约"))
        assertTrue(distant.view(Treaty.meeting).facts.notes.isEmpty())
        assertEquals("远影", distant.studio.links.single().visible(distant, axis, "b"))
    }
    @Test fun t07DirectChatWithholdsBorrowedTurnsFromLaterPromptsSearchSummaryAndOtherHistories() {
        val other = main.branchAt(Treaty.meeting, "海岛")
        val third = other.branchAt(Treaty.meeting, "灯塔")
        val subject = BodyRef(main.active.history, "a")
        val borrower = BodyRef(other.active.history, "b")
        val event = Focus(main.selected, Treaty.letter)
        val image = Focus(third.selected, Treaty.meeting)
        val ticks = third.lines.associate { it.id to 0L }
        val loan = third.at(main.selected).advance(ticks).perform(Move.Share, borrower, subject)
            .join(axis, event, image, true, "倒影").startDirect(axis, event, "a", "甲")
        val sheet = TimePacket(Treaty.source.sortedBy { it.id }, loan).validate()
        val first = loan.studio.direct.single()
        val grant = sheet.options(axis, first).single()
        assertFalse(sheet.directRequest(axis, first, "谁？", null).toString().contains("密约"))
        assertTrue(sheet.directRequest(axis, first, "谁？", grant).system.contains("密约"))
        val used = sheet.acceptReply(axis, first, "谁？", "密约暗号", grant)
        val second = used.studio.direct.single()
        val next = sheet.copy(book = used)
        assertThrows(IllegalArgumentException::class.java) { next.directRequest(axis, second, "再说一遍", grant) }
        assertTrue(second.ordinaryTurns().isEmpty())
        assertNull(next.summaryPage(axis, second))
        val said = next.acceptReply(axis, second, "风向？", "东风", null)
        val saved = TimeTrack.pack(said).unpack(TimeTrack.key(loan.projectId))
        val current = saved.studio.direct.single()
        val stored = sheet.copy(book = saved)
        val request = stored.directRequest(axis, current, "继续", null)
        assertNull(request.tools)
        assertEquals("东风", request.history.single().reply)
        assertFalse(request.toString().contains("密约"))
        assertFalse(stored.summaryPage(axis, current)!!.request().input.contains("密约"))
        assertEquals("密约暗号", current.exchanges.first().reply)
        val transcript = current.copy(exchanges = current.exchanges + List(31) { Exchange("问$it", "答$it", false) } +
            current.exchanges.first())
        val pages = stored.copy(book = saved.copy(studio = saved.studio.copy(direct = listOf(transcript))))
        val recent = pages.summaryPage(axis, transcript)!!
        val earlier = pages.summaryPage(axis, transcript, recent.turns.size)!!
        assertEquals(32, recent.total)
        assertEquals(recent.start - 1, earlier.end)
        assertEquals("东风", earlier.turns.first().reply)
        for (page in listOf(recent, earlier)) assertFalse("密约" in page.request().input)
        val later = saved.advance(ticks)
        val advanced = sheet.copy(book = later)
        assertTrue(advanced.options(axis, current).isEmpty())
        assertFalse(current.available(later, axis))
        assertThrows(IllegalArgumentException::class.java) { advanced.directRequest(axis, current, "继续", null) }
        assertThrows(IllegalArgumentException::class.java) { advanced.summaryPage(axis, current) }
        assertEquals("东风", later.studio.direct.single().exchanges.last().reply)
        val remote = later.at(third.selected).startDirect(axis, image, "b", "乙")
        val packet = sheet.copy(book = remote)
        assertTrue(remote.view(Treaty.meeting).facts.notes.isEmpty())
        assertFalse(packet.directRequest(axis, remote.studio.direct.last(), "你好", null).toString().contains("密约"))
        assertThrows(IllegalArgumentException::class.java) { packet.directRequest(axis, current, "你好", null) }
        val returned = later.perform(Move.Return, borrower, subject)
        assertFalse(current.available(returned, axis))
        assertEquals("密约暗号", returned.studio.direct.single().exchanges.first().reply)
    }

    @Test fun compareOnlyPinnedEventsEvenOnTheSameDateAndAtTheSameTick() {
        val fork = main.branchAt(Treaty.meeting, "北岸")
        val third = fork.branchAt(Treaty.meeting, "南岸")
        val a = Focus(main.selected, Treaty.letter)
        val b = Focus(fork.selected, Treaty.meeting)
        val link = third.at(main.selected).join(axis, a, b, true, "远影")
        val ticks = third.lines.associate { it.id to 2L }
        val first = link.advance(ticks, listOf(a))
        val second = first.advance(ticks + (third.selected to null), listOf(a, b))
        val packet = TimePacket(Treaty.source.sortedBy { it.id }, second)
        val before = packet.overview(axis, 1)
        assertEquals(listOf(PinStatus.Ready, PinStatus.Unpinned, PinStatus.Unpinned), before.rows.map { it.status })
        assertTrue(before.links.isEmpty())
        val now = packet.overview(axis, 2)
        assertEquals(listOf(PinStatus.Ready, PinStatus.Ready, PinStatus.Unaligned), now.rows.map { it.status })
        assertEquals(listOf(2, 1, 0), now.rows.map { it.events.size })
        assertEquals("远影", now.links.single().caption)
        assertEquals("甲", now.rows[1].cast["a"])
        assertFalse(now.rows[1].events.contains(a))
        val changed = second.at(fork.selected).clip(axis, setOf(Treaty.meeting.id), emptyList())
        val clipped = packet.copy(book = changed).overview(axis, 2)
        assertEquals(PinStatus.Changed, clipped.rows[1].status)
        assertTrue(clipped.links.isEmpty())
        assertEquals(before.rows, packet.overview(axis, 1).rows)
    }

    @Test fun graphUsesScopedEndpointsAndHidesMissingPinsStaleEventsAndPrivateText() {
        val branch = main.branchAt(Treaty.meeting, "镜海")
        val left = Focus(main.selected, Treaty.letter)
        val right = Focus(branch.selected, Treaty.meeting)
        val hours = branch.lines.associate { it.id to 1L }
        val book = branch.at(main.selected).join(axis, left, right, false, "会面", "左侧私记", "右侧私记")
            .connectCause(axis, left, right, "不公开的原文").advance(hours, listOf(left)).advance(hours, listOf(left, right))
            .perform(Move.Share, BodyRef(main.main.history, "a"), BodyRef(branch.active.history, "b"))
        val packet = TimePacket(Treaty.source.sortedBy { it.id }, book)
        val early = packet.overview(axis, 1).graph(book)
        assertTrue(early.edges.all { it.kind == ClockEdgeKind.Bond })
        val now = packet.overview(axis, 2)
        val graph = now.graph(book)
        assertEquals(2, graph.labels.keys.count { it.person && it.key == "a" })
        assertEquals(2, graph.edges.count { it.kind == ClockEdgeKind.Bond })
        val controller = graph.edges.single { it.kind == ClockEdgeKind.Control }
        assertEquals(left, graph.at(controller.source, now))
        assertEquals(right, graph.at(controller.target, now))
        val edge = graph.edges.single { it.kind == ClockEdgeKind.Cause }
        assertEquals(left, graph.at(edge.source, now))
        assertEquals(right, graph.at(edge.target, now))
        assertEquals("会面", graph.edges.single { it.kind == ClockEdgeKind.Meeting }.label)
        for (secret in listOf("私记", "不公开的原文", "密约")) assertFalse(secret in graph.toString())
        val clipped = book.at(branch.selected).clip(axis, setOf(right.event.id), emptyList())
        val after = packet.copy(book = clipped).overview(axis, 2).graph(clipped)
        assertTrue(after.edges.all { it.kind == ClockEdgeKind.Bond && it.source.line == main.selected })
    }

    @Test fun legacySameDayNamesEndOfBondAndUnknownEraKeepTheirOriginalBoundaries() {
        val first = Treaty.meeting.copy(overrides = mapOf("a" to mapOf("name" to "甲一")))
        val second = Treaty.letter.copy(overrides = mapOf("a" to mapOf("name" to "甲二")))
        val legacy = axis.copy(events = listOf(second, first))
        val relation = live.relations.single().copy(endEventId = second.id)
        val facts = live.copy(relations = listOf(relation), notes = emptyList())
        fun slice(before: Boolean) = main.resolveAt(legacy, main.anchorAt(legacy, second, before)!!, facts)
        val early = slice(true)
        assertEquals("甲一", early.facts.people.first { it.id == "a" }.name)
        assertEquals(first, early.origins["a"]?.get("name"))
        assertEquals("同盟", early.facts.relations.single().type)
        val late = slice(false)
        assertEquals("甲二", late.facts.people.first { it.id == "a" }.name)
        assertEquals(second, late.origins["a"]?.get("name"))
        assertTrue(late.facts.relations.isEmpty())
        val coarse = Stamp(year = 630)
        val yearly = legacy.copy(events = listOf(first.copy(stamp = coarse)), dayOrders = emptyList())
        val anchor = main.anchorAt(yearly, yearly.events.single(), false)!!
        assertEquals(coarse, anchor.stamp)
        assertNull(anchor.occurrenceId)
        assertEquals(0, main.resolveAt(yearly, anchor, facts).events.single().stamp.day)
        assertThrows(IllegalArgumentException::class.java) {
            main.resolveAt(yearly, anchor.copy(stamp = coarse.copy(eraId = "missing")), facts)
        }
    }
}
