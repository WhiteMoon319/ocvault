package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test

class HistoryAlphaThreeTest {
    private val rows = Treaty.source.map { it.entity() }
    private val read = readMainline(Treaty.owner,Treaty.project,rows,emptySet()) as MainlineRead.Ready
    private val main = ProjectLines.initial(Treaty.project)
    private val axis = read.axis
    private val facts = HistoryFacts.read(axis,rows,emptySet())
    private val branch = main.branch(main.freezeParent(read,Treaty.letter,false,facts)!!,"信","镜海")
    private val from = Focus(main.selected,Treaty.meeting)
    private val to = Focus(branch.selected,Treaty.meeting)
    private val later = Focus(branch.selected,Treaty.letter)
    private fun ProjectLines.view(point: Focus) = at(point.line).run { resolveAt(axis,anchorAt(axis,point.event,false)!!,facts) }
    @Test fun imageIsReadOnlyUntilLearnedAndExpiresWithoutRegrant() {
        val initial = branch.at(main.selected)
        val link = Encounter("image",from,to,true,"潮声",viewers=setOf("a"),image=Projection(expires=Treaty.letter))
        val linked = initial.reviseLink(axis,null,link).at(branch.selected)
        assertEquals("潮声",link.shownAt(linked,axis,to,"a"))
        assertNull(link.shownAt(linked,axis,later,"a"))
        assertNull(link.shownAt(linked,axis,to,"b"))
        assertTrue(linked.view(to).facts.notes.isEmpty())
        val learned = linked.learnImage(axis,link,"a",to)
        assertEquals("潮声",learned.view(to).facts.notes.single().fact.text)
        assertTrue(learned.view(later).facts.notes.none { it.fact.text == "潮声" })
        assertThrows(IllegalArgumentException::class.java) { linked.learnImage(axis,link,"b",to) }
        val bad = Encounter("more",to,from,true,"潮声",viewers=setOf("a","b"),image=Projection(parent="image"))
        assertThrows(IllegalArgumentException::class.java) { linked.reviseLink(axis,null,bad) }
        assertEquals(learned.at(main.selected),TimeTrack.pack(learned).unpack(TimeTrack.key(Treaty.project)))
    }
    @Test fun meetingSeparatesLocalOutcomesAndCanBeRemoved() {
        val link = Encounter("meeting",from,to,false,"风浪",sourceEffect=Consequence("a", "离岸"),
            targetEffect=Consequence("b","守灯","a","同门"))
        val saved = branch.at(main.selected).reviseLink(axis,null,link)
        assertEquals("离岸",saved.view(from).facts.notes.single().fact.text)
        assertEquals("守灯",saved.view(to).facts.notes.single().fact.text)
        assertTrue(saved.view(to).facts.relations.any { it.type == "同门" })
        assertFalse(saved.view(from).facts.relations.any { it.type == "同门" })
        assertTrue(saved.reviseLink(axis,link,null).view(to).facts.notes.isEmpty())
    }
    @Test fun readerUsesActualChapterOrderAndOnlyTheSelectedRoute() {
        val p=Project(id=Treaty.project)
        val first=Article("first",p.id,"前章",order=0)
        val reveal=Article("reveal",p.id,"后章",order=1)
        val all=listOf(first,reveal)
        val s=branch.bind(axis,to,first,"抵港","a",true)
        val scene=s.studio.scenes.single()
        val revised=s.reviseScene(axis,scene,scene.copy(revealChapter=reveal.id,observedAs="旅人"))
        val before=revised.readerOutline(p,axis,all,facts.people,first.id,first.id)
        assertTrue("旅人" in before && "甲" !in before)
        assertTrue("甲" in revised.readerOutline(p,axis,all,facts.people,first.id,reveal.id))
        assertEquals("",revised.readerOutline(p,axis,all,facts.people,first.id,reveal.id,main.selected))
    }

    @Test fun sameRunVisitorHasDistinctIdentityWithoutMemoriesAndClockSkipsNoYears() {
        val start = main.advance(mapOf(main.selected to 1L))
        val body = BodyRef(main.main.history,"a")
        val source = Focus(main.selected,Treaty.letter)
        val guest = start.perform(Move.Travel,body,destination=body.history,at=source,
            arrival=Arrival(from,"来客",22,"远客"))
        val step = guest.studio.acts.single()
        val frame = guest.studio.replay(guest)
        assertNotEquals(frame[body].controller, frame[BodyRef(body.history,step.guestId)].controller)
        val at = guest.view(from)
        assertEquals(setOf("甲","乙","来客"), at.facts.people.map { it.name }.toSet())
        assertTrue(at.facts.notes.isEmpty())
        assertEquals(1L,guest.elapsed(body,1).body)
        assertEquals(guest, TimeTrack.pack(guest).unpack(TimeTrack.key(Treaty.project)))
    }
    @Test fun selectedRoleSurvivesOnlyAtTheNewBoundaryAndCanBeSuperseded() {
        val changes=main.active.carryOptions(axis,Treaty.meeting,Treaty.letter,true)
        assertEquals("盟使",changes.single().value)
        val draft=RoundDraft(Treaty.meeting,Treaty.letter,true,emptyMap(),false,"",kept=changes)
        val next=main.beginReviewedRound(axis,draft)
        val local=next.active
        val start=TimelineEvent("new",Stamp(year=631),"归港")
        val finish=TimelineEvent("later",Stamp(year=632),"退居",overrides=mapOf("a" to mapOf("role" to "隐士")))
        val saved=next.copy(lines=next.lines.dropLast(1)+local.copy(added=listOf(start,finish),base=local.base!!.copy(facts=facts)))
        fun role(event: TimelineEvent) = saved.resolveAt(axis,saved.anchorAt(axis,event,false)!!).facts.people.single { it.id=="a" }.role
        assertEquals("盟使",role(start))
        assertEquals("隐士",role(finish))
        assertTrue(saved.requiresParts())
        assertTrue(runCatching { main.beginReviewedRound(axis,draft.copy(kept=listOf(changes.single().copy(value="伪造")))) }.isFailure)
    }
    @Test fun carriedIdentityIsFrozenOnlyAtAndAfterTheResetInNestedForks() {
        val first = TimelineEvent("first", Stamp(year=1), "入港")
        val trigger = TimelineEvent("trigger", Stamp(year=8), "受命",
            overrides=mapOf("a" to mapOf("role" to "盟使")))
        val start = TimelineEvent("start", Stamp(year=4), "风起")
        val later = TimelineEvent("again", Stamp(year=6), "重逢")
        val end = TimelineEvent("end", Stamp(year=7), "退居", overrides=mapOf("a" to mapOf("role" to "隐士")))
        val clock = Timeline(Treaty.project, events=listOf(first,start,trigger))
        val source = MainlineRead.Ready(clock, null, emptyList(), emptySet())
        val fields = main.main.carryOptions(clock,start,trigger,false)
        val round = main.beginReviewedRound(clock,RoundDraft(start,trigger,false,emptyMap(),false,"",kept=fields))
        val local = round.active
        val people = HistoryFacts(facts.people.map { it.copy(birth=null) }, emptyList(), emptyList(), emptyList(), emptyList())
        val parent = round.copy(lines=round.lines.dropLast(1)+local.copy(added=listOf(later,end),base=local.base!!.copy(facts=people)))
        fun ProjectLines.child(event: TimelineEvent, name: String) = branch(freezeParent(source,event,false)!!,event.title,name)
        fun ProjectLines.role(event: TimelineEvent) = resolveAt(clock,anchorAt(clock,event,false)!!).facts.people.single { it.id=="a" }.role
        val branch = parent.child(end,"再会")
        assertEquals("书记", parent.child(first,"早年").role(first))
        assertEquals("书记", branch.role(first))
        assertEquals("盟使", branch.role(start))
        assertEquals("盟使", branch.child(later,"重逢后").role(later))
        assertEquals("隐士", branch.role(end))
        assertEquals(branch,trialJson.decodeFromString<ProjectLines>(trialJson.encodeToString(ProjectLines.serializer(),branch)).checked(Treaty.project))
    }
    @Test fun visitorMindCarriesSkillWhileBondStaysWithVesselAndSharedSkillsExpire() {
        val a=BodyRef(main.main.history,"a")
        val b=BodyRef(main.main.history,"b")
        fun arrival(owner: Belongs) = main.advance(mapOf(main.selected to 1L)).perform(Move.Travel,a,destination=a.history,
            at=Focus(main.selected,Treaty.letter),arrival=Arrival(from,"来客",22,relation="血缘",ability="观潮",abilityOwner=owner))
        val start=arrival(Belongs.Mind)
        val guest=BodyRef(a.history,start.studio.acts.single().guestId)
        val shared=start.perform(Move.Share,guest,b)
        val frame=shared.studio.replay(shared)
        assertEquals(listOf("血缘"),frame.holdings(guest).map { it.value })
        assertEquals(listOf("观潮"),frame.holdings(b).map { it.value })
        assertEquals("观潮",shared.view(from).holdings.getValue("b").single().value)
        assertTrue(frame.holdings(a).isEmpty())
        val back=shared.perform(Move.Return,guest,b)
        val loaded=TimeTrack.pack(back).unpack(TimeTrack.key(Treaty.project))
        assertEquals(listOf("血缘","观潮"),loaded.studio.replay(loaded).holdings(guest).map { it.value })
        val swapped=back.perform(Move.Swap,guest,b)
        assertEquals("观潮",swapped.studio.replay(swapped).holdings(b).single().value)
        val limited=arrival(Belongs.Together)
        val visitor=BodyRef(a.history,limited.studio.acts.single().guestId)
        val first=limited.perform(Move.Share,visitor,b)
        assertEquals("观潮",first.studio.replay(first).holdings(b).single().value)
        val again=first.perform(Move.Return,visitor,b).perform(Move.Share,visitor,b)
        assertTrue(again.studio.replay(again).holdings(b).isEmpty())
        val scene=shared.startDirect(axis,from,"b","乙")
        val request=TimePacket(Treaty.source.sortedBy { it.id },scene).directRequest(axis,scene.studio.direct.single(),"问",null)
        assertFalse(request.system.contains("观潮"))
    }
    @Test fun differentClocksCanBeReconciledWithoutDroppingUnrelatedScenes() {
        val ticks = branch.lines.associate { it.id to 2L }
        val here=branch.advance(ticks).bind(axis,to,Article("one",Treaty.project,"甲"),"新章",null,false)
        val there=branch.advance(ticks.mapValues { 4L }).addLane("出发")
        val merged=here.resolveRange(there,TrackSelection(1,1,emptySet(),true))
        assertEquals(4L,merged.studio.tick(branch.selected))
        assertEquals("新章",merged.studio.scenes.single().title)
        assertEquals("出发",merged.studio.lanes.single().label)
    }
    @Test fun retimedMoveRebindsDependencyAndOnlyChosenScene() {
        val other=branch.at(main.selected).branch(main.freezeParent(read,Treaty.letter,false,facts)!!,"信","北海")
        val left=other.at(branch.selected)
        val event=TimelineEvent("depart",Stamp(year=631),"离开",causeIds=listOf(Treaty.meeting.id))
        val added=left.edit(left.active.withEvent(null,event))
        val at=Focus(added.selected,added.active.added.single())
        val attached=added.bind(axis,at,Article("one",Treaty.project,"甲"),"甲",null,false)
            .bind(axis,at,Article("two",Treaty.project,"乙"),"乙",null,false)
        val clip=attached.clip(axis,setOf(event.id),emptyList())
        val moved=clip.attach(clip.active.clips.single(),other.selected,true,choices=mapOf(
            attached.studio.scenes[0].id to ClipChoice.Follow,attached.studio.scenes[1].id to ClipChoice.Keep,
            "external/${Treaty.meeting.id}" to ClipChoice.Pending))
        assertTrue(moved.active.added.single().causeIds.isEmpty())
        assertEquals(listOf(other.selected,left.selected),moved.studio.scenes.map { it.at.line })
        val source=moved.at(left.selected)
        val relinked=source.reconnect(source.active.clips.single(),"external/${Treaty.meeting.id}",Treaty.letter)
        assertEquals(listOf(Treaty.letter.id),relinked.line(other.selected).added.single().causeIds)
        assertEquals(attached,relinked.restorePiece(axis,relinked.active.clips.single()))
    }
    @Test fun encounterEffectsAreAtomicAndNeverGiveAnImageARealBody() {
        val link=Encounter("storm",from,to,false,"风暴",sourceEffect=Consequence("a",injury="折臂"),targetEffect=Consequence("b",death=true))
        val start=branch.at(main.selected)
        val next=start.reviseLink(axis,null,link)
        val frame=next.studio.replay(next)
        val local=BodyRef(main.main.history,"a");val guest=BodyRef(branch.active.history,"b")
        assertEquals(listOf("折臂"),frame[local].wounds)
        assertTrue(frame[local].alive);assertFalse(frame[guest].alive);assertTrue(frame.free(guest.nativeMind))
        assertEquals(2,next.studio.acts.count { it.meeting==link.id })
        val removed=next.reviseLink(axis,link,null)
        assertTrue(removed.studio.replay(removed)[guest].alive)
        assertTrue(runCatching { start.reviseLink(axis,null,link.copy(projection=true)) }.isFailure)
        assertTrue(runCatching { next.copy(studio=next.studio.copy(acts=next.studio.acts.drop(1))).checked(next.projectId) }.isFailure)
    }
    @Test fun witnessCorrectionIsIndependentOfReaderRevealAndNotAPlayGrant() {
        val story=branch.bind(axis,to,Article("chapter",Treaty.project,"见闻"),"初见","a",false)
        val scene=story.studio.scenes.single()
        val revised=story.reviseScene(axis,scene,scene.copy(observedAs="陌客",witness="b",corrected=Treaty.letter))
        assertEquals("陌客",revised.view(to).facts.notes.single { it.ocId=="b" }.fact.text)
        assertEquals("甲",revised.view(later).facts.notes.single { it.ocId=="b" }.fact.text)
        assertFalse(revised.studio.scenes.single().revealed)
        assertTrue(runCatching { story.reviseScene(axis,scene,scene.copy(witness="b",observedAs="陌客",corrected=Treaty.meeting)) }.isFailure)
    }
    @Test fun visitorAndLocalSelfSpeakSeparatelyAndDepartureInvalidatesTheOldRoom() {
        val body=BodyRef(main.main.history,"a")
        val start=branch.advance(branch.lines.associate { it.id to 1L })
        val travel=start.perform(Move.Travel,body,destination=branch.active.history,at=from,
            arrival=Arrival(to,"远客",22,ability="私术"))
        val guest=travel.studio.acts.single().guestId
        val names=travel.localNames(axis,travel.active,Treaty.meeting,facts.people)
        assertEquals("远客",names[guest]);assertEquals("甲",names["a"])
        val talk=travel.startDirect(axis,to,guest,"远客").openChat(axis,to,mapOf(guest to "远客","a" to "甲"),"同行")
        val room=talk.studio.chats.single()
        assertEquals(body.nativeMind,room.identities[guest]); assertNotEquals(room.identities[guest],room.identities["a"])
        val direct=talk.studio.direct.single()
        val packet=TimePacket(Treaty.source.sortedBy { it.id },talk)
        assertTrue(direct.available(talk,axis)); assertTrue(packet.options(axis,direct).isEmpty())
        assertFalse(packet.directRequest(axis,direct,"问",null).system.contains("私术"))
        val returned=talk.perform(Move.Travel,body,destination=body.history,at=to)
        assertFalse(room.validNow(returned,axis)); assertFalse(direct.available(returned,axis))
        assertFalse(guest in returned.localNames(axis,returned.active,Treaty.meeting,facts.people))
    }
    @Test fun titlesAreMaskedBeforeRevealAndAuthorCopyRemainsUnmodified() {
        val first=Article("arrival",Treaty.project,"甲的船",order=0)
        val second=Article("reveal",Treaty.project,"回家",order=1)
        val bound=branch.bind(axis,to,first,"甲登船","a",true)
        val row=bound.studio.scenes.single()
        val story=bound.reviseScene(axis,row,row.copy(observedAs="旅客",revealChapter=second.id))
        fun outline(limit: String) = story.readerOutline(Project(id=Treaty.project),axis,listOf(first,second),facts.people,first.id,limit)
        assertFalse(outline(first.id).contains("甲")); assertTrue(outline(first.id).contains("旅客登船"))
        assertTrue(outline(second.id).contains("甲登船")); assertEquals("甲登船",story.studio.scenes.single().title)
    }
}
