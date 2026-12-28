package com.whitemoon319.ocvault.data.time

import com.whitemoon319.ocvault.data.model.*
import org.junit.Assert.*
import org.junit.Test
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.repo.VaultRepo
import com.whitemoon319.ocvault.data.net.SyncRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject

@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class ProjectionMergeRoomTest {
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
    @Test fun deleteAndMergeReopen()=kotlinx.coroutines.runBlocking<Unit> {
        val ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val db=androidx.room.Room.inMemoryDatabaseBuilder(ctx,AppDb::class.java).build()
        val uid=VaultRepo.LOCAL_UID
        val repo=VaultRepo(db)
        val store=ProjectLineStore(db,uid)
        val pid=Treaty.project
        val id=TimeTrack.key(pid)
        try {
            val link=Encounter("image",from,to,true,"潮声",viewers=setOf("a"),image=Projection())
            val base=branch.at(main.selected).reviseLink(axis,null,link).at(branch.selected).learnImage(axis,link,"a",to)
            val seeded=store.install(TimePacket(Treaty.source.sortedBy { it.id },base), null)
            store.enroll(seeded)
            val initial=repo.rawItem(id)!!
            check(repo.syncStore.adoptIfSameContent(initial,SyncRecord(id,initial.kind,1,1,false,trialJson.parseToJsonElement(initial.payload).jsonObject)))
            val local=store.applyChange(base,axis,base.reviseLink(axis,base.studio.links.single(),null))
            val other=base.addLane("外海").recordEdit(base)
            val head=db.items().stageBook(uid,other,false)
            check(head.format==2)
            repo.syncStore.recordConflict(repo.rawItem(id)!!,SyncRecord(id,initial.kind,2,2,false,trialJson.parseToJsonElement(trialJson.encodeToString(head)).jsonObject))
            val conflict=db.conflicts().openFor(id)!!
            val ok=repo.resolveConflictWith(conflict,trialJson.encodeToString(TrackSelection(0,0,emptySet())))
            val loaded=ProjectLineStore(db,uid).load(pid)
            val notes=listOf(base,local,loaded).map { it.view(to).facts.notes.count { n->n.fact.text=="潮声" } }
            assertTrue(ok)
            assertEquals(listOf(1,0,0),notes)
            assertTrue(loaded.studio.links.isEmpty())
            assertEquals("外海", loaded.studio.lanes.single().label)
            assertTrue(repo.rawItem(id)!!.dirty)
        }finally { db.close() }
    }
}
