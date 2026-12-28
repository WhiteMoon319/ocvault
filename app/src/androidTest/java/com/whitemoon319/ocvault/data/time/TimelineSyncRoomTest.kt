package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.auth.*
import com.whitemoon319.ocvault.data.webdav.*
import com.whitemoon319.ocvault.data.sync.SyncEngine
import com.whitemoon319.ocvault.data.repo.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineSyncRoomTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun fresh() = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).build()
    private suspend fun inVault(block: suspend (AppDb) -> Unit) {
        val db = fresh()
        try { block(db) } finally { db.close() }
    }
    private val pid = "harbor_0001"
    private val uid = VaultRepo.LOCAL_UID
    private val id = TimeTrack.key(pid)
    private val event = TimelineEvent(title = "出海", stamp = Stamp(year = 18))
    private val axis = Timeline(pid, events = listOf(event))
    private val ending = Outcome("上岸", false, false, false)
    private suspend fun create(db: AppDb): ProjectLineStore {
        val repo = VaultRepo(db)
        repo.saveProject(Project(id = pid, name = "港口"))
        repo.saveTimeline(axis)
        return ProjectLineStore(db, uid)
    }
    private fun ItemEntity.asRemote(revision: Int) = SyncRecord(id,kind,revision,revision.toLong(),deleted,
        Json.parseToJsonElement(payload).jsonObject,clientUpdatedAt,updatedAt)

    @Test fun localAndEnrolledBooksRehearseExportDeleteAndRestore() = runBlocking<Unit> {
        for (sync in listOf(false,true)) inVault { db ->
            val repo = VaultRepo(db)
            val store = create(db)
            val child = store.fork(store.load(pid),axis,event,false,"西岸")
            val book = if (sync) store.enroll(child) else child
            assertEquals(sync, id in repo.dirtyIds())
            val saved = store.write(book,ending)
            val file = java.io.File.createTempFile("copy", ".zip", ctx.cacheDir)
            try {
                db.writeUpgradeCopy(file)
                val report = file.inputStream().use { rehearseUpgrade(ctx,it) }
                assertEquals(report.problems.toString(),0,report.problemCount)
            } finally { file.delete() }
            val out = java.io.StringWriter()
            repo.exportAll(out)
            val snapshot = Json.parseToJsonElement(out.toString()).jsonObject
            assertEquals(snapshot.getValue("count").jsonPrimitive.int,snapshot.getValue("items").jsonArray.size)
            assertTrue(out.toString().contains(if (sync) "timeTrack" else "localTimeTrack"))
            repo.deleteProject(pid)
            assertTrue(runCatching { store.load(pid) }.isFailure)
            assertFalse(repo.restoreItem(id))
            assertTrue(repo.restoreItem(pid))
            assertEquals(saved,store.load(pid))
            assertEquals(axis,repo.loadTimeline(pid))
            val preview = requireNotNull(store.undoPreview(saved))
            assertEquals(book,preview)
            val restored = store.undo(saved,preview)
            assertNull(restored.active.ending)
            assertNull(store.undoPreview(restored))
            assertTrue(runCatching { store.undo(saved,preview) }.isFailure)
        }
    }

    @Test fun twoStoresKeepTheirCursorsMergeIndependentEditsAndRejectBrokenDownload() = runBlocking<Unit> {
        inVault { west -> inVault { east ->
            val a = create(west)
            val b = create(east)
            val repo = VaultRepo(west)
            val peer = VaultRepo(east)
            val fork = a.enroll(a.fork(a.load(pid),axis,event,false,"另一线"))
            val sent = repo.rawItem(id)!!
            assertTrue(repo.syncStore.adoptIfSameContent(sent,sent.asRemote(1)))
            assertTrue(peer.syncStore.applyRemote(sent.asRemote(1)))
            val main = b.load(pid)
            assertEquals(fork.lines,main.lines)
            assertEquals(main.main,main.active)
            assertEquals(fork,a.load(pid))
            val left = a.write(fork,ending)
            val right = b.write(main,ending.copy(text="留守"))
            val remote = peer.rawItem(id)!!.asRemote(2)
            assertTrue(repo.syncStore.reconcileTracks(repo.rawItem(id)!!,remote))
            val both = a.load(pid)
            assertEquals(left.active,both.active)
            assertEquals(right.main,both.main)
            assertTrue(id in repo.dirtyIds())
            val damaged = remote.copy(rev=3,payload=JsonObject(remote.payload + ("data" to JsonPrimitive("bad"))))
            assertTrue(runCatching { repo.syncStore.applyRemote(damaged) }.isFailure)
            assertEquals(both,a.load(pid))
            assertNull(a.undoPreview(both))
        } }
    }

    @Test fun t08TwoDevicesCannotPublishRivalControllersOrResolveAnOldCandidate() = runBlocking<Unit> {
        inVault { west -> inVault { east ->
            val a = create(west)
            val b = create(east)
            val repo = VaultRepo(west)
            val peer = VaultRepo(east)
            val initial = a.load(pid)
            val ready = initial.advance(mapOf(initial.selected to 1L))
            val common = a.enroll(a.applyChange(initial, axis, ready))
            val seed = repo.rawItem(id)!!
            assertTrue(repo.syncStore.adoptIfSameContent(seed, seed.asRemote(1)))
            assertTrue(peer.syncStore.applyRemote(seed.asRemote(1)))
            val host = BodyRef(common.main.history, "host")
            val one = BodyRef(common.main.history, "one")
            val two = BodyRef(common.main.history, "two")
            val left = a.applyChange(common, axis, common.perform(Move.Share, one, host))
            val right = b.applyChange(b.load(pid), axis, common.perform(Move.Share, two, host))
            val local = repo.rawItem(id)!!
            val remote = peer.rawItem(id)!!.asRemote(2)
            assertFalse(repo.syncStore.reconcileTracks(local, remote))
            repo.syncStore.recordConflict(local, remote)
            val conflict = west.conflicts().openFor(id)!!
            assertEquals(LineStorage.Conflict, a.storage(pid))
            assertEquals(left, TimeTrack.read(id, conflict.localPayload))
            assertEquals(right, TimeTrack.read(id, conflict.serverPayload))
            assertFalse(repo.resolveConflictWith(conflict, remote.payload.toString()))
            assertTrue(runCatching { a.write(left, ending) }.isFailure)
            assertEquals(one.nativeMind, left.studio.replay(left)[host].controller)
            assertEquals(host.nativeMind, left.studio.replay(left, 0)[host].controller)
            assertFalse(repo.syncStore.applyRemote(remote.copy(rev = 3, serverSeq = 3)))
            assertFalse(repo.resolveConflict(conflict, false))
            assertTrue(repo.resolveConflict(west.conflicts().openFor(id)!!, false))
            val chosen = a.load(pid)
            assertEquals(two.nativeMind, chosen.studio.replay(chosen)[host].controller)
            assertEquals(LineStorage.Synced, a.storage(pid))
        } }
    }

    @Test fun t10FrozenEventsProjectionsAndClipsSurviveThirtyFiveParentEditsAndAnIncompleteCopy() = runBlocking<Unit> {
        inVault { db ->
            val repo = VaultRepo(db)
            val store = create(db)
            repo.saveOc(Oc("captain", pid, "旧船长"))
            val fork = store.fork(store.load(pid), axis, event, false, "西岸")
            val again = store.fork(fork, axis, event, false, "返航")
            val focus = Focus(again.selected, event)
            val linked = again.join(axis, focus, Focus(fork.selected, event), true, "桅杆倒影")
            val draft = TimelineEvent(title = "重逢", stamp = Stamp(year = 19))
            val next = store.applyChange(again, axis, linked)
            val edited = store.event(next, null, draft)
            val clipped = store.applyChange(edited, axis, edited.clip(axis, setOf(draft.id), listOf("寄信")))
            val book = store.enroll(clipped)
            repeat(35) { step ->
                repo.saveTimeline(axis.copy(events = listOf(event.copy(title = "出海 $step"))))
                repo.saveOc(Oc("captain", pid, "新船长 $step"))
            }
            repo.purgeOldTombstones(1)
            val current = repo.loadTimeline(pid)
            val snapshot = TimeArchive.decode(TimeArchive.encode(store.packet(book))).book
            assertEquals("桅杆倒影", snapshot.studio.links.single().caption)
            assertTrue(snapshot.studio.links.single().from.current(snapshot, current))
            assertEquals("旧船长", snapshot.resolveAt(current, snapshot.anchorAt(current, event, false)!!).facts.people.single().name)
            val recovered = snapshot.restorePiece(current, snapshot.active.clips.single())
            assertEquals(listOf("出海", "重逢"), recovered.active.axis(current).events.map { it.title })
            val file = java.io.File.createTempFile("frozen", ".zip", ctx.cacheDir)
            try {
                db.writeUpgradeCopy(file)
                val report = file.inputStream().use { rehearseUpgrade(ctx, it) }
                assertEquals(report.problems.toString(), 0, report.problemCount)
                val partial = java.io.ByteArrayOutputStream()
                java.util.zip.ZipFile(file).use { zip ->
                    java.util.zip.ZipOutputStream(partial).use { out ->
                        for (entry in zip.entries()) if (entry.name != CopyBlock.Items.entry) {
                            out.putNextEntry(java.util.zip.ZipEntry(entry.name))
                            zip.getInputStream(entry).use { it.copyTo(out) }
                            out.closeEntry()
                        }
                    }
                }
                val error = runCatching { rehearseUpgrade(ctx, partial.toByteArray().inputStream()) }.exceptionOrNull()
                assertEquals(listOf(CopyBlock.Items), (error as DamagedCopy).blocks)
                assertEquals(book, store.load(pid))
                assertEquals(current, repo.loadTimeline(pid))
            } finally { file.delete() }
        }
    }

    private class Folder : DavFiles {
        val data = linkedMapOf<String, Pair<ByteArray, String>>()
        var seq = 0
        var dropReply = false
        override suspend fun list(path: String) = data.filterKeys { it.startsWith("$path/") }
            .map { (key, v) -> DavEntry(key, v.second, seq.toLong(), v.first.size.toLong(), false) }
        override suspend fun get(path: String) = data[path]?.first
        override suspend fun getVersioned(path: String) = data[path]
        override suspend fun put(path: String, bytes: ByteArray, ifMatch: String?, createOnly: Boolean): String {
            if (createOnly && path in data || !createOnly && (ifMatch == null || ifMatch != data[path]?.second))
                throw DavException(412, "changed")
            val tag = "\"${++seq}\""
            data[path] = bytes to tag
            if (dropReply && path.startsWith("timeTrack/")) {
                dropReply = false
                throw java.io.IOException("lost acknowledgement")
            }
            return tag
        }
    }

    @Test fun webDavRetryAfterLostReplyAndAutomaticMergeCompleteInOneSync() = runBlocking<Unit> {
        val network = Folder()
        val auth = HttpAuthProvider(object : LoginStore {
            override fun load(): StoredLogin? = null
            override fun save(login: StoredLogin) = error("No credentials in DAV test")
            override fun clear() = Unit
            override fun rebuild() = Unit
        })
        val tags = mutableMapOf<AppDb, MutableMap<String, String>>()
        suspend fun sync(db: AppDb): Boolean {
            val local = tags.getOrPut(db) { mutableMapOf() }
            val transport = WebDavTransport(network, { local[it].orEmpty() }, { path, etag -> local[path] = etag })
            val result = SyncEngine(ctx, VaultRepo(db), auth).exchange(transport, "dav:test")
            return result.ok && result.conflicts == 0
        }
        inVault { west -> inVault { east ->
            val a = create(west)
            val b = ProjectLineStore(east, uid)
            val fork = a.enroll(a.fork(a.load(pid), axis, event, false, "西岸"))
            network.dropReply = true
            assertFalse(sync(west))
            assertTrue(id in VaultRepo(west).dirtyIds())
            val path = "timeTrack/$id.json"
            val version = network.data.getValue(path).second
            assertTrue(sync(west))
            assertEquals(version, network.data.getValue(path).second)
            assertTrue(sync(east))
            val main = b.load(pid)
            assertEquals(fork.lines, main.lines)
            val westStory = a.write(fork, ending)
            val eastStory = b.write(main, ending.copy(text = "留守"))
            assertTrue(sync(east))
            assertTrue(sync(west))
            assertFalse(id in VaultRepo(west).dirtyIds())
            assertTrue(sync(east))
            assertEquals(a.load(pid).lines, b.load(pid).lines)
            assertEquals(westStory.active, a.load(pid).active)
            assertEquals(eastStory.main, b.load(pid).active)
            val synced = network.data.getValue(path)
            network.data[path] = "broken".encodeToByteArray() to "\"bad\""
            assertFalse(sync(west))
            assertEquals(westStory.active, a.load(pid).active)
            assertEquals(synced.second, tags.getValue(west)[path])
            network.data[path] = synced
            assertTrue(sync(west))
        } }
    }
}
