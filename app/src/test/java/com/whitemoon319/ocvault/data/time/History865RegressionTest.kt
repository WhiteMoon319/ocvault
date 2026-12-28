package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test

class History865RegressionTest {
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
    @Test fun revokedProjectionMergedWithOlderCopy() {
        val link=Encounter("image",from,to,true,"潮声",viewers=setOf("a"),image=Projection())
        val base=branch.at(main.selected).reviseLink(axis,null,link).at(branch.selected).learnImage(axis,link,"a",to)
        val removed=base.reviseLink(axis,base.studio.links.single(),null).recordEdit(base)
        val other=base.addLane("外海").recordEdit(base)
        val merged=removed.resolveRange(other,TrackSelection(0,0,emptySet()))
        val notes=listOf(base,removed,merged).map{ book -> book.view(to).facts.notes.count {it.fact.text=="潮声"} }
        assertEquals(listOf(1,0,0),notes)
        assertTrue(other.resolveRange(removed,TrackSelection(0,0,emptySet())).studio.links.isEmpty())
        val chosen=removed.resolveRange(other,TrackSelection(0,0,emptySet(),images=mapOf(link.id to ImageChoice.Server)))
        assertEquals(1,chosen.view(to).facts.notes.count { it.fact.text=="潮声" })
    }
    @Test fun departureAtLetterDoesNotEraseMeeting() {
        val a=BodyRef(main.main.history,"a")
        val ticks=branch.lines.associate { it.id to 1L }
        val arrive=branch.advance(ticks).perform(Move.Travel,a,destination=branch.active.history,at=from,arrival=Arrival(to,"远客",22,ability="辨潮"))
        val back=arrive.advance(ticks).perform(Move.Travel,a,destination=a.history,at=later)
        val result=listOf(arrive.view(to),back.view(to),back.view(later)).map { snap -> snap.facts.people.any { it.name=="远客" } }
        assertEquals(listOf(true,true,false),result)
        val guest=arrive.studio.acts.single().guestId
        assertEquals("辨潮",back.view(to).holdings.getValue(guest).single().value)
        assertTrue(back.view(later).holdings[guest].isNullOrEmpty())
        assertTrue(back.localNames(axis,branch.active,Treaty.meeting,facts.people).containsKey(guest))
        val third=back.at(main.selected).parallel(axis,"北岸")
        val laterTrip=third.advance(third.lines.associate { it.id to 1L }).perform(Move.Travel,a,destination=third.active.history)
        assertEquals("远客",laterTrip.view(to).facts.people.single { it.id==guest }.name)
    }
    @Test fun routeShouldNotImportHiddenAliasFromOtherTimeline() {
        val p=Project(id=Treaty.project)
        val first=Article("first",p.id,"海岸",order=0)
        val base=branch.at(main.selected).bind(axis,from,first,"甲到港","a",true)
        val story=base.at(branch.selected).bind(axis,to,first,"另一条线","a",false)
        val scene=story.studio.scenes.last()
        val edited=story.reviseScene(axis,scene,scene.copy(observedAs="另一线独有的称呼"))
        val text=edited.readerOutline(p,axis,listOf(first),facts.people,first.id,first.id,main.selected)
        assertEquals("海岸\n1. 甲到港 · 甲\n",text)
    }
    @Test fun archivedBranchDisabledForCrossingByDefault() {
        val saved=branch.archiveLine(branch.selected,true)
        assertFalse(saved.latest().any { it.id==branch.selected })
    }
    @Test fun crossingCanBePickedIndependentlyForEveryMind() {
        val third=branch.at(main.selected).branch(main.freezeParent(read,Treaty.letter,false,facts)!!,"另","灯塔")
        val body=BodyRef(branch.active.history,"b"); val a=BodyRef(main.main.history,"a");val c=BodyRef(third.active.history,"a")
        val book=third.at(branch.selected).advance(third.lines.associate { it.id to 1L }).perform(Move.Swap,c,body).perform(Move.Depart,a).perform(Move.Settle,a,body)
        val choices=book.crossingsHere()
        assertEquals(3,choices.size)
        val d=RoundDraft(Treaty.letter,Treaty.letter,true,emptyMap(),false,"",byCrossing=choices.associate { it.key to CrossingChoice.Stay })
        assertEquals(3,d.byCrossing.size)
        book.previewRound(axis,facts,d)
        val next=book.beginReviewedRound(axis,d.copy(byCrossing=choices.associate { it.key to if (it.guest==a) CrossingChoice.Depart else CrossingChoice.Stay }))
        val frame=next.studio.replay(next)
        assertTrue(frame.free(a.nativeMind))
        assertEquals(c.nativeMind,frame[body].controller)
    }
}
