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
}
