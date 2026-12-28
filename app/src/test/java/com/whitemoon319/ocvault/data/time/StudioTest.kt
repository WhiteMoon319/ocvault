package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class StudioTest {
    private val main = ProjectLines.initial(Treaty.project)
    private val m = main.selected
    private val axis = (readMainline(Treaty.owner, Treaty.project, Treaty.source.map { it.entity() }, emptySet()) as MainlineRead.Ready).axis
    private val child = main.branch(Treaty.bases.getValue(Treaty.defaultCut), "来信", "镜海")
    private val sea = child.selected
    private val triple = child.parallel(axis, "灯塔")
    private val light = triple.selected
    private val speeds = mapOf(m to 1L, sea to 2L, light to 1L)
    private val t1 = triple.at(m).advance(speeds, listOf(Focus(m, Treaty.meeting)))
    private val t2 = t1.advance(speeds + (light to 0L))
    private val a = BodyRef(main.main.history, "a")
    private val b = BodyRef(child.active.history, "b")
    private val cast = mapOf("a" to "甲", "b" to "乙")
    private val meet = Focus(m, Treaty.meeting)
    private val letter = Focus(m, Treaty.letter)
    private val abroad = Focus(sea, Treaty.meeting)
    private val chapter = Article("chapter", Treaty.project, "会盟记", eventId = "meet")
    private val memory = "只有甲记得港口沉没"
    private fun ProjectLines.reset() = rewind(axis, Treaty.letter, Treaty.letter, true, mapOf("a" to memory), true, "日出")
    private fun ProjectLines.frame() = studio.replay(this)
    private fun ProjectLines.reopen() = trialJson.decodeFromString<ProjectLines>(trialJson.encodeToString(this)).checked(projectId)

    @Test fun threeSpeedsStopsGapsAndLatePinsAreNotDates() {
        assertEquals(mapOf(m to 2L, sea to 4L, light to 1L), t2.studio.nodes.last().ticks)
        assertEquals(t2.studio.tick(light, 1), t2.studio.tick(light, 2))
        val gap = t2.advance(speeds + (sea to null))
        assertNull(gap.studio.tick(sea))
        assertEquals(6L, gap.advance(speeds).studio.tick(sea))
        assertTrue(runCatching { gap.perform(Move.Share, a, b) }.isFailure)
        assertTrue(runCatching { gap.advance(mapOf(m to -1L)) }.isFailure)
        assertTrue(runCatching { gap.advance(speeds, listOf(meet, letter)) }.isFailure)
        assertTrue(runCatching { gap.advance(mapOf(m to Long.MAX_VALUE)) }.isFailure)
        assertFalse(meet.current(gap, axis.copy(events = listOf(Treaty.meeting.copy(title = "改写")))))
    }

    @Test fun loopKeepsAnExplicitMemoryAndDoesNotRewindOtherClocks() {
        val run = t2.reset().reopen()
        val id = run.selected
        assertNotEquals(m, id)
        assertEquals(m, run.active.history.trackId)
        assertEquals(2, run.active.round!!.number)
        assertEquals(mapOf("a" to memory), run.active.round!!.memories)
        assertEquals(listOf(Treaty.meeting), run.active.axis(axis).events)
        assertEquals(0L, run.studio.tick(id))
        val continued = run.advance(mapOf(sea to 2L, id to 1L, light to 0L)).exitLoop().reopen()
        assertEquals(6L, continued.studio.tick(sea))
        assertTrue(continued.active.round!!.exited)
        assertEquals(axis, continued.at(m).active.axis(axis))
        assertTrue(runCatching { continued.exitLoop() }.isFailure)
        assertTrue(runCatching { t2.rewind(axis,Treaty.letter,Treaty.letter,false,emptyMap(),false,"") }.isFailure)
    }

    @Test fun anotherLoopStartsFromTheCurrentRunWithoutAnAutomaticMemory() {
        val r2 = t2.reset()
        val event = TimelineEvent("rescue", r2.active.nextStamp(), "救港")
        val edited = r2.edit(r2.active.withEvent(null, event))
        val stored = edited.active.added.single()
        val r3 = edited.rewind(axis, stored, stored, true, emptyMap(), false, "").reopen()
        assertEquals(3, r3.active.round!!.number)
        assertTrue(r3.active.round!!.memories.isEmpty())
        assertEquals(stored, r3.line(r2.selected).added.single())
        assertEquals(r2.selected, r3.active.round!!.parent)
        assertTrue(r3.active.added.isEmpty())
    }

    @Test fun woundStaysOnBodyAndPastActionKeepsItsActualAuthor() {
        val entered = t1.perform(Move.Share,a,b).perform(Move.Wound,b,note = "左臂")
            .perform(Move.Act,b,note = "救人",observers = true)
        val next = entered.advance(speeds).perform(Move.Handover,b).reopen()
        assertEquals(a.nativeMind, next.studio.replay(next,1)[b].controller)
        val deed = next.frame().record.single { it.action.move == Move.Act }
        assertEquals(a.nativeMind, deed.controller)
        assertEquals(setOf(a.nativeMind,b.nativeMind), deed.heard)
        assertEquals(b.nativeMind, next.frame()[b].controller)
        val back = next.perform(Move.Wound,a,note = "额头").perform(Move.Return,a,b).frame()
        assertEquals(listOf("左臂"),back[b].wounds)
        assertEquals(listOf("额头"),back[a].wounds)
        assertEquals(a.nativeMind,back[a].controller)
    }

    @Test fun sleepingHostCannotHearAndOccupiedBodyCannotBeBorrowedTwice() {
        val borrowed = t2.perform(Move.Borrow,a,b).perform(Move.Act,b,note = "私语",observers = true)
        assertEquals(setOf(a.nativeMind), borrowed.frame().record.last().heard)
        assertEquals(setOf(b.nativeMind), borrowed.frame().resting(b))
        assertTrue(runCatching { borrowed.perform(Move.Share, BodyRef(Treaty.main,"b"),b) }.isFailure)
        assertTrue(runCatching { borrowed.perform(Move.Act,a,note = "不在场") }.isFailure)
    }

    @Test fun deathElsewhereBlocksReturnAndPermitsDetachedMindToSettle() {
        val result = t1.perform(Move.Share,a,b).perform(Move.Death,a).reset().reopen()
        assertFalse(result.frame().canReturn(a,b))
        assertTrue(runCatching { result.perform(Move.Return,a,b) }.isFailure)
        val detached = result.perform(Move.Depart,b)
        assertTrue(detached.frame().free(a.nativeMind))
        val other = BodyRef(result.active.history, "b")
        val settled = detached.perform(Move.Settle,a,other).frame()
        assertEquals(a.nativeMind, settled[other].controller)
        assertFalse(settled[a].alive)
        assertEquals(b.nativeMind,settled[b].controller)
    }

    @Test fun travelLeavesIndependentYoungerSelfAndCanComeBack() {
        val younger = BodyRef(b.history,"a")
        val there = t2.perform(Move.Travel,a,destination = b.history)
        assertEquals(b.history, there.frame().location(a))
        assertNotEquals(there.frame()[a].controller,there.frame()[younger].controller)
        val home = there.perform(Move.Travel,a,destination = a.history)
        assertEquals(a.history,home.reopen().frame().location(a))
    }

    @Test fun swapIsAnIndivisiblePairEvenInStorage() {
        val pair = t2.perform(Move.Swap,a,b).reopen()
        assertEquals(1,pair.studio.acts.size)
        assertEquals(b.nativeMind,pair.frame()[a].controller)
        assertEquals(a.nativeMind,pair.frame()[b].controller)
        val broken = pair.studio.acts.single().copy(other = null)
        assertTrue(runCatching { pair.copy(studio = pair.studio.copy(acts = listOf(broken))).checked(pair.projectId) }.isFailure)
        assertEquals(a.nativeMind,pair.perform(Move.Swap,a,b).frame()[a].controller)
    }

    @Test fun projectionIsReadOnlyAndDoesNotGrantSecretsOrCreateActions() {
        val joined = t2.join(axis,letter,abroad,true,"远影",viewers = setOf("a"))
        val image = joined.studio.links.single()
        assertEquals("远影", image.visible(joined,axis,"a"))
        assertNull(image.visible(joined,axis,"b"))
        assertNull(image.visible(joined,axis.copy(events = listOf(Treaty.meeting)),"a"))
        assertEquals(t2.frame()[a], joined.frame()[a])
        assertTrue(runCatching { t2.join(axis,letter,abroad,true,"影",a = "伤势") }.isFailure)
        val actual = joined.join(axis,meet,abroad,false,"同盟","留城","返乡")
        assertEquals("返乡",actual.reopen().studio.links.last().right)
    }

    @Test fun publicationAndNarrativeOrderAreSeparateFromHistory() {
        val one = t2.bind(axis,meet,chapter,"一","a",false)
        val two = one.at(sea).bind(axis,abroad,chapter,"二",null,true)
        val result = two.reorder(two.studio.scenes.last(),-1).reopen()
        assertEquals(listOf("二","一"),result.studio.scenes.map { it.title })
        assertEquals(one.studio.scenes.first(),result.studio.scenes.last())
        assertEquals(t2.lines,result.lines)
        assertTrue(runCatching { t2.bind(axis,meet,chapter.copy(projectId="other"),"改",null,true) }.isFailure)
    }

    @Test fun exactCutSuppressesWoundAndReferencesThenRestoresExactlyOnce() {
        val linked = t2.join(axis,letter,abroad,true,"远影").bind(axis,letter,chapter,"回忆",null,true)
            .openChat(axis,letter,cast,"驿站").perform(Move.Wound,a,note="手背",at=letter)
        val ids = setOf("letter")
        val refs = linked.references(axis,ids,listOf(chapter),emptyList())
        assertTrue(refs.containsAll(listOf("a","远影","回忆","驿站","手背")))
        val removed = linked.clip(axis,ids,refs).reopen()
        assertTrue(removed.frame()[a].wounds.isEmpty())
        assertEquals(listOf(Treaty.meeting),removed.active.axis(axis).events)
        assertFalse(removed.studio.chats.single().validNow(removed,axis))
        val piece = removed.active.clips.single()
        val restored = removed.restorePiece(axis,piece)
        assertEquals(linked,restored)
        assertEquals(listOf("手背"),restored.frame()[a].wounds)
        assertTrue(runCatching { restored.restorePiece(axis,piece) }.isFailure)
        assertTrue(runCatching { removed.restorePiece(axis.copy(events = emptyList()),piece) }.isFailure)
    }

    @Test fun cannotCutOneSideOfADependentControlSequence() {
        val sequence = t2.perform(Move.Share,a,b,at=meet).perform(Move.Return,a,b,at=letter)
        assertTrue(runCatching { sequence.clip(axis,setOf("meet"),emptyList()) }.isFailure)
        assertEquals(a.nativeMind,sequence.frame()[a].controller)
    }

    @Test fun moveAndCopyKeepDistinctIdsAndUndoOnlyTheMovedEvent() {
        val cut = t2.clip(axis,setOf("letter"),emptyList())
        val piece = cut.active.clips.single()
        val copy = cut.attach(piece,light,false)
        assertNotEquals("letter",copy.active.added.single().id)
        val moved = cut.attach(piece,light,true).reopen()
        assertEquals(Treaty.letter,moved.active.added.single())
        assertTrue(runCatching { moved.at(m).attach(piece,light,true) }.isFailure)
        val restored = moved.at(m).restorePiece(axis,piece)
        assertEquals(t2, restored)
        assertTrue(runCatching { cut.attach(piece,sea,false) }.isFailure)
    }

    @Test fun groupRequestIsScopedToOneSpeakerAndGrantCanBeWithdrawn() {
        val second = t2.reset()
        val start = second.openChat(axis,Focus(second.selected,Treaty.meeting),cast,"会场")
        val chat = start.studio.chats.single()
        assertFalse(chat.request(start,axis,"a").system.contains(memory))
        val allowed = start.updateChat(chat,chat.copy(grants=setOf("a")))
        val room = allowed.studio.chats.single()
        val request = room.request(allowed,axis,"a")
        assertTrue(request.system.contains(memory))
        assertNull(request.tools)
        assertFalse(room.request(allowed,axis,"b").system.contains(memory))
        assertTrue(runCatching { room.request(allowed.at(m),axis,"a") }.isFailure)
        val spoken = allowed.say(axis,room,"a","天亮了").reopen()
        val after = spoken.studio.chats.single()
        val revoked = spoken.updateChat(after,after.copy(grants=emptySet()))
        val final = revoked.studio.chats.single().request(revoked,axis,"a")
        assertTrue(final.input.contains("天亮了"))
        assertFalse(final.system.contains(memory) || final.system.contains("密约") || final.system.contains("收到密信"))
        assertTrue(runCatching { after.request(revoked,axis,"a") }.isFailure)
    }

    @Test fun controlChangeInvalidatesTheRoomWithoutRewritingSpeech() {
        val original = t2.openChat(axis,meet,cast,"临时会场")
        val previous = original.studio.chats.single()
        val spoken = original.say(axis,previous,"a","晚安")
        val changed = spoken.perform(Move.Swap,a,b)
        val room = changed.studio.chats.single()
        assertTrue(runCatching { room.request(changed,axis,"a") }.isFailure)
        val back = changed.perform(Move.Swap,a,b)
        assertFalse(room.validNow(back,axis))
        assertEquals("晚安",room.lines.single().text)
    }
}
