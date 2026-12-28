package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Alpha.2 regression cases with release-path assertions. */
@RunWith(AndroidJUnit4::class)
class ContinuityRoomTest {
    private val rows = Treaty.source.map { it.entity() }
    private val read = readMainline(Treaty.owner, Treaty.project, rows, emptySet()) as MainlineRead.Ready
    private val axis = read.axis
    private val facts = HistoryFacts.read(axis, rows, emptySet())
    private val original = ProjectLines.initial(Treaty.project)
    private val branch = original.branch(original.freezeParent(read, Treaty.letter, false, facts)!!, "密信", "镜海")
    private val a = BodyRef(original.main.history, "a")
    private val b = BodyRef(branch.active.history, "b")
    private val ticks = branch.lines.associate { it.id to 1L }
    private val linked = branch.advance(ticks)
    private val packet get() = TimePacket(Treaty.source.sortedBy { it.id }, original)

    @Test fun castAddedOnMainAfterFork() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        try {
            val repo = VaultRepo(db)
            val store = ProjectLineStore(db,repo.uid)
            val root = store.addSample(Treaty.initial(),null)
            val fork = store.fork(root,axis,Treaty.letter,false,"镜海")
            val main = store.select(fork,root.main.id)
            repo.saveOc(Oc("late",Treaty.project,"分叉后新建"))
            val current = store.applyChange(main,axis,main.advance(main.lines.associate { it.id to 1L }))
            val guest = BodyRef(current.main.history,"a")
            val target = BodyRef(fork.active.history,"late")
            val onMain = store.facts(current,axis)!!.people.any { it.id == target.id }
            val inFork = fork.active.base!!.facts!!.people.any { it.id == target.id }
            check(onMain && !inFork)
            val saved = runCatching { store.applyChange(current,axis,current.perform(Move.Swap,guest,target)) }
            val after = store.load(Treaty.project)
            check(saved.isFailure && after == current)
        } finally { db.close() }
    }
    @Test fun rewindOnlyHostLineWhileBorrowed() {
        val held = linked.perform(Move.Share,a,b).perform(Move.Wound,b,note="左手伤")
        val draft = RoundDraft(Treaty.letter,Treaty.letter,true,emptyMap(),false,"")
        check(runCatching { held.previewRound(axis,facts,draft) }.isFailure)
        val back = held.beginReviewedRound(axis,draft.copy(decisions=mapOf(b to CrossingChoice.Return)))
        check(back.studio.replay(back)[a].controller == a.nativeMind)
        check(back.studio.replay(back,1)[b].controller == a.nativeMind)
        val dead = held.perform(Move.Death,a)
        check(runCatching { dead.beginReviewedRound(axis,draft.copy(decisions=mapOf(b to CrossingChoice.Return))) }.isFailure)
        val free = dead.beginReviewedRound(axis,draft.copy(decisions=mapOf(b to CrossingChoice.Depart)))
        check(free.studio.replay(free).free(a.nativeMind))
        val nextRound = held.beginReviewedRound(axis,draft.copy(decisions=mapOf(b to CrossingChoice.Follow)))
        check(nextRound.studio.replay(nextRound)[BodyRef(nextRound.active.history,"b")].controller == a.nativeMind)
        val next = held.beginReviewedRound(axis,draft.copy(decisions=mapOf(b to CrossingChoice.Stay)))
        val newHost = BodyRef(next.active.history,"b")
        val forward = next.advance(next.latest().associate { it.id to 1L })
        val frame = forward.studio.replay(forward)
        check(frame[b].controller == a.nativeMind && frame[newHost].controller == newHost.nativeMind)
    }
    @Test fun pinEarlierEventAfterLaterOne() {
        val line = original.selected
        val first = original.advance(mapOf(line to 1L),listOf(Focus(line,Treaty.letter)))
        val backwards = first.advance(mapOf(line to 1L),listOf(Focus(line,Treaty.meeting)))
        val view = packet.copy(book=backwards)
        val counts=(1..2).map { view.overview(axis,it).rows.single().events.size }
        check(runCatching { first.checkPins(axis,backwards.studio.nodes.takeLast(1)) }.isFailure)
    }
    @Test fun actionSourceChanged() {
        val marked=linked.at(original.selected).perform(Move.Share,a,b,at=Focus(original.selected,Treaty.letter))
        val revised=axis.copy(events=axis.events.map { if(it.id==Treaty.letter.id) it.copy(title="改稿") else it })
        val fresh=marked.studio.acts.single().at!!.current(marked,revised)
        val changed=marked.studio.replay(marked)
        check(!fresh && marked.staleActs(revised).size==1); check(runCatching {marked.checkBodies(revised, facts.people, marked.studio.acts)}.isFailure)
    }
    @Test fun groupAndDirectAtOldNode() {
        val loc=Focus(original.selected,Treaty.letter)
        val b=original.advance(mapOf(original.selected to 1L)).openChat(axis,loc,mapOf("a" to "甲","b" to "乙"),"会盟").startDirect(axis,loc,"a","甲")
        val next=b.advance(mapOf(original.selected to 1L))
        val group=next.studio.chats.single();val direct=next.studio.direct.single()
        val local=packet.copy(book=next)
        check(runCatching{local.dialogue(axis,group,"a",null)}.isFailure && runCatching{next.say(axis,group,"a","晚安")}.isFailure && runCatching{local.directRequest(axis,direct,"晚安",null)}.isFailure)
    }
}
