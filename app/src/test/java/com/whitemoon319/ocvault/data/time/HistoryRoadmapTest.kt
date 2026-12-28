package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.sync.ConflictMerge
import com.whitemoon319.ocvault.data.sync.canPush
import com.whitemoon319.ocvault.data.repo.EraChange
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class HistoryRoadmapTest {
    private val pid = "harbor_timeline"
    private val book = ProjectLines.initial(pid)
    private val start = TimelineEvent("start",Stamp(year=1),"围城",duration=EventDuration(endEventId="end"))
    private val outage = TimelineEvent("outage",Stamp(year=2),"断电",overrides=mapOf("tower" to mapOf("title" to "熄灯")))
    private val end = TimelineEvent("end",Stamp(year=3),"解围")
    private val draft = PendingEvent("reply","回信",EventOrder(start.id,end.id))
    private val axis = Timeline(pid,events=listOf(start,outage,end),pendingEvents=listOf(draft))
    private fun read(value: Timeline = axis) = MainlineRead.Ready(value,null,emptyList(),emptySet())
    private fun ProjectLines.fork(event: TimelineEvent, label: String) =
        branch(requireNotNull(freezeParent(read(),event,false)), event.title,label)

    @Test fun t01PendingStaysUnconfirmedAndSiegeSurvivesNestedCuts() {
        val child = book.fork(outage,"甲")
        val nested = child.fork(outage,"乙")
        val inherited = nested.active.axis(axis)
        assertEquals(listOf(start.id,outage.id),inherited.events.map { it.id })
        assertEquals(EventDuration(),inherited.events.first().duration)
        assertEquals(listOf(draft.copy(order=EventOrder(afterId=start.id))),inherited.pendingEvents)
        assertEquals(child.active.history,nested.active.base!!.cut.history)
        val run = child.rewind(axis,outage,outage,true,emptyMap(),false,"")
        assertEquals(inherited.pendingEvents,run.active.axis(axis).pendingEvents)
        val another = run.fork(run.active.axis(axis).events.first(),"第三种可能")
        assertEquals(run.active.history,another.active.base!!.cut.history)
        val independent = book.parallel(axis,"灯塔")
        val written = independent.edit(independent.active.withEvent(null,outage))
        val fork = written.fork(written.active.added.single(),"灯塔分支")
        assertEquals(written.active.history,fork.active.base!!.cut.history)
        assertFalse(fork.active.independent)
    }

    @Test fun t02SharedEventsAreCountedOnceAndClipsKeepBothReferences() {
        var b = book.addLane("海上").addLane("城内")
        for (lane in b.lanesHere()) b = b.linkLane(axis,lane,outage.id,true)
        val lanes = b.lanesHere()
        val both = lanes.map { it.id }.toSet()
        assertEquals(listOf(outage),b.laneEvents(axis,both))
        b = b.linkLane(axis,lanes.first(),outage.id,false)
        assertEquals(listOf(outage),b.laneEvents(axis,both))
        assertEquals(axis,b.active.axis(axis))
        val refs = b.references(axis,setOf(outage.id),emptyList(),emptyList())
        assertTrue("城内" in refs && "海上" !in refs)
        val cut = b.clip(axis,setOf(outage.id),refs)
        assertTrue(cut.laneEvents(axis,both).isEmpty())
        assertTrue(TimelineMath.overridesAt(axis.eras,cut.active.axis(axis).events,end.stamp,"tower").isEmpty())
        val restored = cut.restorePiece(axis,cut.active.clips.single())
        assertEquals(b,restored)
        assertEquals("熄灯",TimelineMath.overridesAt(axis.eras,restored.active.axis(axis).events,end.stamp,"tower")["title"])
        val other = restored.parallel(axis,"他史")
        assertTrue(other.lanesHere().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { other.removeLane(lanes.last()) }
    }

    @Test fun t05BadInheritanceAndCrossProjectParentsNeverBecomeActive() {
        val a = book.fork(outage,"另案")
        val b = a.fork(outage,"再分")
        val line = a.active
        val base = line.base!!
        for (parent in listOf(line.history,b.active.history,HistoryRef.main("another"))) {
            val changed = line.copy(base=base.copy(cut=base.cut.copy(history=parent)))
            val error = assertThrows(IllegalArgumentException::class.java) {
                b.copy(lines = listOf(b.main, changed, b.active)).checked(pid)
            }
            when (parent) {
                line.history -> assertEquals(listOf(line.id, line.id), (error as InheritanceCycle).path)
                b.active.history -> assertEquals(listOf(line.id, b.active.id, line.id), (error as InheritanceCycle).path)
                else -> assertFalse(error is InheritanceCycle)
            }
        }
    }

    @Test fun changesRequireTheOriginalEventAndAnExplicitDecision() {
        val child = book.fork(outage,"甲")
        assertNull(child.reviewParent(read(axis.copy(events=listOf(start,outage,end.copy(title="撤兵")),updatedAt=22))))
        val edit = start.copy(title="围城三日")
        val review = child.reviewParent(read(axis.copy(events=listOf(edit,outage,end))))!!
        assertTrue(review.safe)
        assertEquals("围城",child.active.axis(axis).events.first().title)
        assertEquals("围城三日",child.acceptParent(review).active.axis(axis).events.first().title)
        val substituted = child.reviewParent(read(axis.copy(events=listOf(start,outage.copy(id="copy"),end))))!!
        assertFalse(substituted.safe)
        assertThrows(IllegalArgumentException::class.java) { child.acceptParent(substituted) }
    }

    @Test fun t08ConcurrentActIdsClaimingTheSameBodyDoNotMerge() {
        val other = book.parallel(axis,"海上")
        val shared = other.advance(other.lines.associate { it.id to 1L })
        val host = BodyRef(shared.active.history,"host")
        val a = shared.perform(Move.Share,BodyRef(shared.main.history,"a"),host).recordEdit(shared)
        val b = shared.perform(Move.Share,BodyRef(shared.main.history,"b"),host).recordEdit(shared)
        assertThrows(TrialConflict::class.java) { a.combineTracks(shared,b) }
        assertThrows(TrialConflict::class.java) { b.combineTracks(shared,a) }
        val wire = TimeTrack.pack(a)
        assertEquals(a.at(a.main.id),TimeTrack.read(wire.id,trialJson.encodeToString(wire)))
        for (bad in listOf(wire.copy(size=wire.size-1),wire.copy(data=wire.data.dropLast(1)),
            wire.copy(digest="0".repeat(64)),wire.copy(projectId="other"),wire.copy(format=2))) {
            assertTrue(runCatching { bad.unpack(wire.id) }.isFailure)
        }
        assertFalse(SyncStatResponse().canPush(Kind.TimeTrack.wire))
        assertTrue(SyncStatResponse(kinds=listOf("timeTrack")).canPush(Kind.TimeTrack.wire))
        assertFalse(ConflictMerge.allowsFieldMerge(Kind.TimeTrack.wire))
        assertFalse(ConflictMerge.allowsCopy(Kind.TimeTrack.wire))
    }

    @Test fun t09MovingAndRemovingTheFirstEraDoesNotResolveUnknownDatesOrRebaseBranches() {
        val eras = listOf(Era("old", "故历", 1), Era("new", "新历", 100))
        val ship = TimelineEvent("ship", Stamp(year = 2), "出海")
        val lamp = TimelineEvent("lamp", Stamp("new", 1), "灯塔")
        val original = Timeline(pid, eras, listOf(ship, lamp))
        val child = book.branch(book.freezeParent(read(original), ship, false)!!, ship.title, "不归")
        val chapter = Article("book", pid, "未明", eventId = ship.id)
        for (change in listOf(EraChange.edit(original, eras.first().copy(startAbsolute = 140))!!,
                EraChange.remove(original, "old")!!)) {
            val impact = change.impact(child, listOf(chapter), emptyList(), emptyList()).first()
            assertEquals(1, impact.previousOrder)
            assertEquals(2, impact.nextOrder)
            assertEquals(0, impact.next.month)
            assertEquals(0, impact.next.day)
            assertEquals(listOf("未明"), impact.references)
            assertEquals(listOf(child.selected), impact.frozen)
            assertEquals(2L, TimelineMath.absoluteYear(child.active.axis(change.next).eras, ship.stamp))
            assertFalse(child.reviewParent(read(change.next))!!.safe)
        }
        assertNull(child.reviewParent(read(original)))
    }
    @Test fun readingCopyIsOneRunAndIncludesOnlyApprovedTextAndExactDatePrecision() {
        val branch = book.fork(outage, "海港")
        val event = TimelineEvent("last", Stamp(year = 4, month = 3), "船归", action = "靠岸", note = "密约",
            overrides = mapOf("oc" to mapOf("name" to "隐藏身份")))
        val next = branch.edit(branch.active.withEvent(null, event)).write(Outcome("旧稿",false,false,false))
            .write(Outcome("新结局",false,false,false)).clip(axis, setOf(outage.id), listOf("机密"))
        val text = next.readingCopy(axis, "海港", false)
        for (hidden in listOf("断电", "机密", "解围", "密约", "隐藏身份", "旧稿", "新结局", "4-03-01")) assertFalse(text.contains(hidden))
        for (shown in listOf("海港", "围城", "4-03", "船归", "靠岸")) assertTrue(text.contains(shown))
        val end = next.readingCopy(axis, "海港", true)
        assertTrue(end.contains("新结局"))
        assertFalse(end.contains("旧稿"))
        val bytes = end.encodeToByteArray()
        assertTrue(bytes.inputStream().matchesReadingCopy(bytes))
        assertFalse(bytes.inputStream().matchesReadingCopy(bytes.copyOf(bytes.size - 1)))
        assertFalse(bytes.inputStream().matchesReadingCopy(bytes.copyOf(bytes.size + 1)))
    }
    @Test fun threeWayFieldsKeepTheChildAndRecordRejectedChanges() {
        val child = book.fork(outage,"甲")
        val old = child.active.axis(axis).events.single { it.id==outage.id }
        val draft = child.reviseInherited(old,old.copy(title="子线治疗"))
        val incoming = outage.copy(title="父线伤病",action="点灯",overrides=mapOf("tower" to mapOf("title" to "新灯")))
        val fresh = read(axis.copy(events=listOf(start,incoming,end)))
        val review = requireNotNull(draft.reviewParent(fresh))
        assertEquals(3,review.fields().size)
        val picked = draft.decideParent(review,setOf(ParentField(outage.id,"action")))
        val result = picked.active.axis(axis).events.single { it.id==outage.id }
        assertEquals("子线治疗",result.title)
        assertEquals("点灯",result.action)
        assertEquals(old.overrides,result.overrides)
        assertNull(picked.reviewParent(fresh))
        assertEquals(incoming, picked.active.base!!.past.events.single { it.id==outage.id })
    }

    @Test fun rangeReplaysSuffixAndRejectsAnImpossibleHandover() {
        val parallel = book.parallel(axis,"海上")
        val ticks = parallel.lines.associate { it.id to 1L }
        val start = parallel.advance(ticks)
        val a = BodyRef(parallel.main.history,"a")
        val b = BodyRef(parallel.active.history,"b")
        val here = start.perform(Move.Share,a,b).advance(ticks).perform(Move.Return,a,b)
        val there = start.perform(Move.Wound,b,note="伤").advance(ticks)
        assertTrue(runCatching { here.resolveRange(there,TrackSelection(1,1,emptySet())) }.isFailure)
        val full = here.resolveRange(there,TrackSelection(1,2,emptySet()))
        assertEquals(listOf("伤"),full.studio.replay(full)[b].wounds)
        val alive = full.perform(Move.Death,b).perform(Move.Revive,b)
        assertNull(alive.studio.replay(alive)[b].controller)
        val settled = alive.perform(Move.Reclaim,b)
        assertEquals(b.nativeMind,settled.studio.replay(settled)[b].controller)
        assertTrue(runCatching { settled.perform(Move.Reclaim,b) }.isFailure)
    }
    @Test fun parentInsertCanBeDeclinedAndUnrelatedFieldAccepted() {
        val story = book.fork(outage,"甲")
        val new = TimelineEvent("injury",Stamp(year=-1),"旧伤")
        val edited = start.copy(action="守城",updatedAt=5)
        val incoming = read(axis.copy(events=listOf(new,edited,outage,end)))
        val review = story.reviewParent(incoming)!!
        assertTrue(review.fields().any { it.field.key=="add" })
        val saved = story.decideParent(review,setOf(ParentField(start.id,"action")))
        assertTrue(saved.active.axis(axis).events.none { it.id == new.id })
        assertEquals("守城",saved.active.axis(axis).events.first().action)
        assertNull(saved.reviewParent(incoming))
        assertNotNull(saved.reviewParent(read(axis.copy(events=listOf(new.copy(title="改稿"),edited,outage,end)))))
    }
}
