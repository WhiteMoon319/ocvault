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
}
