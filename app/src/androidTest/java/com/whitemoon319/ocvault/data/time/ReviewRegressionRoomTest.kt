package com.whitemoon319.ocvault.data.time
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewRegressionRoomTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "review_alpha"
    private val uid = VaultRepo.LOCAL_UID
    private val key = TimeTrack.key(pid)
    private val e = TimelineEvent("reef", Stamp(year=4), "旧港")
    private val axis = Timeline(pid, events=listOf(e))
    private fun fresh() = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).build()
    private suspend fun seed(db:AppDb): ProjectLineStore {
        val repo=VaultRepo(db)
        repo.saveProject(Project(id=pid,name="远航"));repo.saveTimeline(axis)
        return ProjectLineStore(db,uid)
    }
    private fun ItemEntity.remote(n:Int) = SyncRecord(id,kind,n,n.toLong(),deleted,Json.parseToJsonElement(payload).jsonObject,clientUpdatedAt,updatedAt)
    @Test fun restoreState() = runBlocking<Unit> {
        val db=fresh(); val other=fresh(); val file=java.io.File.createTempFile("zip", ".zip", ctx.cacheDir)
        try {
            val a=seed(db);val source=a.enroll(a.fork(a.load(pid),axis,e,false,"支线"))
            db.writeUpgradeCopy(file)
            val report=file.inputStream().use{rehearseUpgrade(ctx,it)}
            file.inputStream().use{other.restoreLibrary(ctx,it,report)}
            val b=ProjectLineStore(other,uid);val repo=VaultRepo(other);val back=b.load(pid);assertEquals(source,back)
            repo.syncStore.prepareTarget("http:another",true)
            assertEquals(LineStorage.Restored,b.storage(pid)); assertTrue(repo.dirtyIds().isEmpty()); b.enroll(back)
            assertTrue(repo.dirtyIds().containsAll(listOf(key,pid,"timeline-$pid")))
            b.write(back,Outcome("回家",false,false,false))
            assertTrue(repo.dirtyIds().containsAll(listOf(key,pid)))
        } finally { db.close();other.close();file.delete() }
    }
    @Test fun clippedEventEditedByPeer()=runBlocking<Unit>{
        val db=fresh();val file=java.io.File.createTempFile("zip", ".zip", ctx.cacheDir)
        try {
            val a=seed(db);val repo=VaultRepo(db);val base=a.load(pid);val k="timeline-$pid";val t=repo.rawItem(k)!!
            assertTrue(repo.syncStore.adoptIfSameContent(t,t.remote(1)))
            val cut=a.applyChange(base,axis,base.clip(axis,setOf(e.id),emptyList()))
            val later=a.write(cut,Outcome("出航",false,false,false)); a.packet(later)
            val edit=axis.copy(events=listOf(e.copy(title="新港")))
            assertTrue(repo.syncStore.applyRemote(t.remote(2).copy(payload=Json.encodeToJsonElement(Timeline.serializer(),edit).jsonObject)))
            val now=repo.loadTimeline(pid);assertEquals(edit,now)
            val b=a.load(pid);val piece=b.main.clips.single()
            val restore=runCatching{b.restorePiece(now,piece)}.isSuccess
            val packet=runCatching{a.packet(b)}.isSuccess
            db.writeUpgradeCopy(file);val report=file.inputStream().use{rehearseUpgrade(ctx,it)}
            assertFalse(restore); assertTrue(packet)
            val rescue = a.applyChange(b,now,b.recoverChanged(now,piece,"备份"))
            assertEquals("旧港",rescue.active.axis(now).events.single().title)
            assertEquals("新港",rescue.main.axis(now).events.single().title)
            assertTrue(rescue.main.clips.isEmpty())
             assertEquals(1,b.main.axis(now).events.size); assertEquals(0,report.problemCount)
        }finally{db.close();file.delete()}
    }
    @Test fun undoVsArchive()=runBlocking<Unit>{
        val db=fresh();try{
            val a=seed(db);val branch=a.fork(a.load(pid),axis,e,false,"支线")
            val old=a.packet(branch)
            val undone=a.undo(branch,a.undoPreview(branch)!!);val local=a.packet(undone)
            assertTrue(runCatching { local.merge(old) }.exceptionOrNull() is TrialConflict)
            assertEquals(1, a.load(pid).lines.size)
        }finally{db.close()}
    }
    @Test fun restoredLocalOnlyRemoteDelete()=runBlocking<Unit>{
        val db=fresh();try{
            val a=seed(db);val repo=VaultRepo(db);val row=repo.rawItem(pid)!!
            assertTrue(repo.syncStore.adoptIfSameContent(row,row.remote(1)))
            val branch=a.fork(a.load(pid),axis,e,false,"支线")
            assertFalse(repo.syncStore.applyRemote(row.remote(2).copy(deleted=true)))
            val result=runCatching{repo.exportAll(java.io.StringWriter())}
            assertTrue(result.isSuccess); assertTrue(db.conflicts().hasOpen(pid)); assertTrue(repo.resolveConflict(db.conflicts().openFor(pid)!!,false)); assertTrue(db.items().localLineOwners("$uid/project-lines/").isEmpty()); assertTrue(repo.restoreItem(pid)); assertEquals(branch,a.load(pid))
        }finally{db.close()}
    }
    @Test fun twoManualDavWriters()=runBlocking<Unit> {
        val original=ProjectLines.initial(Treaty.project)
        val base=TimePacket(Treaty.source.sortedBy{it.id},original)
        fun revision(text: String)=base.copy(book=original.write(Outcome(text,false,false,false)).recordEdit(original))
        class Fixed:com.whitemoon319.ocvault.data.webdav.DavFiles {
            var bytes=TimeArchive.encode(base)
            override suspend fun list(path:String)=emptyList<com.whitemoon319.ocvault.data.webdav.DavEntry>()
            override suspend fun get(path:String)=bytes
            override suspend fun getVersioned(path:String)=bytes to "\"unchanged\""
            override suspend fun put(path:String,bytes:ByteArray,ifMatch:String?,createOnly:Boolean):String {
                check(ifMatch=="\"unchanged\"" && !createOnly);this.bytes=bytes;return "unchanged"
            }
        }
        val endpoint=Fixed();val east=revision("E");val west=revision("W")
        val planA=TimeExchange(endpoint).prepare(east);val planB=TimeExchange(endpoint).prepare(west)
        val a=runCatching{planA.commit(east)};val b=runCatching{planB.commit(west)}
        assertTrue(a.isFailure && b.isFailure);assertEquals("E",TimeArchive.decode(endpoint.bytes).book.main.ending?.text)
    }
    @Test fun firstRestoredLibraryPullAfterEdit() = runBlocking<Unit> {
        val db=fresh();val other=fresh();val file=java.io.File.createTempFile("zip", ".zip",ctx.cacheDir)
        try {
            val a=seed(db);val old=a.enroll(a.fork(a.load(pid),axis,e,false,"支线"))
            db.writeUpgradeCopy(file)
            val report=file.inputStream().use{rehearseUpgrade(ctx,it)}
            file.inputStream().use{other.restoreLibrary(ctx,it,report)}
            val b=ProjectLineStore(other,uid);val repo=VaultRepo(other)
            b.write(b.load(pid),Outcome("新结局",false,false,false))
            val target=fresh()
            try {
                val peer=VaultRepo(target)
                for(id in repo.dirtyIds()) peer.syncStore.applyRemote(repo.rawItem(id)!!.remote(1))
                assertFalse(peer.rawItem(key)!=null);assertTrue(peer.listProjects().isEmpty())
            } finally {target.close()}
        } finally{db.close();other.close();file.delete()}
    }
    @Test fun unresolvedTrackConflictBlocksSceneRequests()=runBlocking<Unit>{
        val db=fresh();try{
            val store=ProjectLineStore(db,uid); val repo=VaultRepo(db)
            val main=store.addSample(Treaty.initial(),null);val original=repo.loadTimeline(Treaty.project)
            val active=store.enroll(main);val headKey=TimeTrack.key(Treaty.project)
            val at=Focus(active.selected,Treaty.letter)
            val withChat=store.applyChange(active,original,active.startDirect(original,at,"a","甲"))
            val local=repo.rawItem(headKey)!!
            val west=withChat.advance(mapOf(withChat.selected to 1L)).perform(Move.Swap,BodyRef(withChat.main.history,"a"),BodyRef(withChat.main.history,"b"))
            val remote=local.remote(1).copy(payload=trialJson.encodeToJsonElement(TimeTrack.serializer(),TimeTrack.pack(west)).jsonObject)
            repo.syncStore.recordConflict(local,remote)
            val current=store.load(Treaty.project);val scene=current.studio.direct.single()
            val send=runCatching{store.packet(current).directRequest(original,scene,"test",null)}
            val save=runCatching{store.saveExchange(store.packet(current),original,scene,"test","reply",null)}
            assertEquals(LineStorage.Conflict,store.storage(Treaty.project)); assertTrue(send.isFailure && save.isFailure);assertEquals(current,store.exportPacket(current).book)
        }finally{db.close()}
    }
}
