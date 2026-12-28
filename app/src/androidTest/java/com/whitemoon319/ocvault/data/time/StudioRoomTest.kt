package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.VaultRepo
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioRoomTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = Treaty.project
    private val axis = (readMainline(Treaty.owner,pid,Treaty.source.map { it.entity() },emptySet()) as MainlineRead.Ready).axis
    private fun fresh() = Room.inMemoryDatabaseBuilder(context,AppDb::class.java).build()
    private val ending = Outcome("月出",false,false,false)

    @Test fun previousIndexAndTrackRowsRemainReadableWithoutRewriting() = runBlocking<Unit> {
        val db = fresh()
        try {
            val store = ProjectLineStore(db,"guest")
            val state = store.addSample(Treaty.initial().fork("旧线", Treaty.defaultCut), null)
            val owner = "guest/project-lines/$pid"
            val dao = db.items()
            val index = dao.get(owner,"#index")!!
            val rows = listOf(index) + state.lines.map { dao.get(owner,it.id)!! }
            val old = rows.map { row ->
                val data = trialJson.parseToJsonElement(row.payload).jsonObject
                val obj = JsonObject(data.filterKeys { it !in setOf("studio","round","independent","clips","revisions") })
                row.copy(payload = obj.toString())
            }
            dao.upsertAll(old)
            assertEquals(state,store.load(pid))
            assertEquals(old,old.map { dao.get(owner,it.id) })
            val upgraded = store.applyChange(state,axis,state.parallel(axis,"镜海"))
            assertEquals(3,upgraded.lines.size)
            assertEquals(state.lines,upgraded.lines.take(2))
        } finally { db.close() }
    }

    @Test fun secondInstallationReceivesCompleteRoundSwapAndChatWithoutDirtyRows() = runBlocking<Unit> {
        val file = "studio-${newId()}.db"
        fun open() = Room.databaseBuilder(context,AppDb::class.java,file).build()
        val db = fresh()
        try {
            val source = ProjectLineStore(db,"one")
            val book = source.addSample(Treaty.initial(),null)
            assertEquals(mapOf("letter" to listOf("a")),source.knowledge(book))
            val branch = source.fork(book,axis,Treaty.letter,true,"海上")
            val aligned = branch.advance(branch.lines.associate { it.id to 1L })
            val home = BodyRef(book.main.history,"a")
            val host = BodyRef(branch.active.history,"b")
            val next = aligned.perform(Move.Swap,home,host).at(book.selected)
                .rewind(axis,Treaty.letter,Treaty.letter,true,mapOf("a" to "旧港"),true,"日出")
            val chat = next.openChat(axis,Focus(next.selected,Treaty.meeting),mapOf("a" to "甲","b" to "乙"),"甲板")
            val written = source.applyChange(branch,axis,chat.say(axis,chat.studio.chats.single(),"a","早安"))
            val packet = source.packet(written)
            assertEquals(Treaty.source.sortedBy { it.id },packet.source)
            val bytes = TimeArchive.encode(packet)
            val other = open()
            try {
                val target = ProjectLineStore(other,"two")
                assertEquals(written,target.install(TimeArchive.read(bytes.inputStream()),null))
                assertTrue(VaultRepo(other,"two").dirtyIds().isEmpty())
                assertTrue(runCatching { target.install(packet,null) }.exceptionOrNull() is TrialConflict)
            } finally { other.close() }
            val reopened = open()
            try {
                val target = ProjectLineStore(reopened,"two")
                val loaded = target.load(pid)
                assertEquals(packet,target.packet(loaded))
                assertEquals(home.nativeMind,loaded.studio.replay(loaded)[host].controller)
                assertEquals(host.nativeMind,loaded.studio.replay(loaded)[home].controller)
                assertEquals("早安",loaded.studio.chats.single().lines.single().text)
                val west = target.write(loaded,ending)
                val east = source.write(source.select(written,book.selected),ending.copy(text="东行"))
                val local = target.packet(west)
                val merged = local.merge(source.packet(east))
                val both = target.install(merged,local)
                assertEquals(ending,both.active.ending)
                assertEquals("东行",both.main.ending!!.text)
                assertTrue(runCatching { target.install(merged,local) }.exceptionOrNull() is TrialConflict)
            } finally { reopened.close() }
        } finally { db.close(); context.deleteDatabase(file) }
    }

    @Test fun staleAxisStaleCopyAndForeignCollisionLeaveBothStoresIntact() = runBlocking<Unit> {
        val db = fresh()
        val other = fresh()
        try {
            val repo = VaultRepo(db)
            val store = ProjectLineStore(db,repo.uid)
            val original = store.addSample(Treaty.initial(),null)
            val archived = store.packet(original)
            val receiver = VaultRepo(other)
            receiver.saveProject(Project(id="other",name="另一企划"))
            receiver.saveOc(Oc(id="a",projectId="other",name="不能覆盖"))
            val ids = other.items().exportIds(receiver.uid)
            val target = ProjectLineStore(other,receiver.uid)
            assertTrue(runCatching { target.install(archived,null) }.exceptionOrNull() is TrialConflict)
            assertEquals(ids,other.items().exportIds(receiver.uid))
            repo.saveTimeline(axis.copy(updatedAt = 900))
            assertTrue(runCatching { store.applyChange(original,axis,original.parallel(axis,"镜海")) }.exceptionOrNull() is TrialConflict)
            assertTrue(runCatching { store.install(archived,archived) }.exceptionOrNull() is TrialConflict)
            assertEquals(original,store.load(pid))
        } finally { db.close();other.close() }
    }

    @Test fun selfCreatedProjectWorksBeforeFirstMainlineEvent() = runBlocking<Unit> {
        val db = fresh()
        try {
            val repo = VaultRepo(db)
            val project = Project(name="远海")
            repo.saveProject(project)
            val store = ProjectLineStore(db,repo.uid)
            val original = store.load(project.id)
            val blank = repo.loadTimeline(project.id)
            val next = store.applyChange(original,blank,original.parallel(blank,"灯塔"))
            val first = TimelineEvent(title="点灯",stamp=Stamp(year=630))
            val saved = store.event(next,null,first)
            val row = saved.active.axis(blank).events.single()
            assertTrue(row.updatedAt >= first.updatedAt)
            assertEquals(first.copy(updatedAt = row.updatedAt), row)
            assertTrue(repo.loadTimeline(project.id).events.isEmpty())
            val file = store.packet(saved)
            assertEquals(file,TimeArchive.decode(TimeArchive.encode(file)))
        } finally { db.close() }
    }
}
