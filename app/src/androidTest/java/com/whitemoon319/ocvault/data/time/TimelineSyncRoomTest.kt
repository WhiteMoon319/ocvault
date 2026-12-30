package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncPullResponse
import com.whitemoon319.ocvault.data.net.SyncPushResponse
import com.whitemoon319.ocvault.data.sync.SyncTransport
import com.whitemoon319.ocvault.data.auth.*
import com.whitemoon319.ocvault.data.webdav.*
import com.whitemoon319.ocvault.data.sync.SyncEngine
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.data.roleplay.*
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
            for (person in listOf("host", "one", "two")) {
                repo.saveOc(Oc(person, pid, person))
                peer.saveOc(Oc(person, pid, person))
            }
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
                assertEquals(listOf(CopyProject(pid, "港口")), report.recoverable)
                val packet = file.inputStream().use { recoverProject(ctx, it, report, pid) }
                assertEquals(store.packet(book), packet)
                assertTrue(runCatching { store.install(packet, null) }.exceptionOrNull() is TrialConflict)
                inVault { fresh ->
                    val target = ProjectLineStore(fresh, uid)
                    val restored = target.install(packet, null)
                    assertEquals(packet, target.packet(restored))
                    assertEquals(LineStorage.Local, target.storage(pid))
                    assertTrue(fresh.items().dirtyIds(uid).isEmpty())
                    assertNull(fresh.syncState().get(uid))
                    assertEquals("桅杆倒影", restored.studio.links.single().caption)
                    val reopened = ProjectLineStore(fresh, uid).load(pid)
                    val result = target.applyChange(reopened, current, reopened.restorePiece(current, reopened.active.clips.single()))
                    assertEquals(listOf("出海", "重逢"), result.active.axis(current).events.map { it.title })
                    assertEquals("旧船长", result.resolveAt(current, result.anchorAt(current, event, false)!!).facts.people.single().name)
                }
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
                val blocked = runCatching { recoverProject(ctx, partial.toByteArray().inputStream(), report, pid) }.exceptionOrNull()
                assertEquals(listOf(CopyBlock.Items), (blocked as DamagedCopy).blocks)
                assertEquals(book, store.load(pid))
                assertEquals(current, repo.loadTimeline(pid))
                // Simulate acknowledged deletion and 35 days of retention in the test database only.
                val scope = "$uid/project-lines/$pid"
                val privateRows = db.items().exportIds(scope)
                assertTrue(privateRows.containsAll(listOf("#undo","#cursor")) && privateRows.any { it.startsWith("#snapshot:") })
                repo.deleteProject(pid)
                assertTrue(runCatching { store.install(packet, null) }.exceptionOrNull() is TrialConflict)
                val old = nowMs() - 35L * 86_400_000
                for (key in listOf(pid, "timeline-$pid", "captain", id)) {
                    val row = requireNotNull(db.items().get(uid, key))
                    assertTrue(row.deleted)
                    db.items().upsert(row.copy(dirty = false, updatedAt = old))
                }
                for (key in privateRows) {
                    val row = requireNotNull(db.items().get(scope, key))
                    assertTrue(row.deleted && !row.dirty)
                    db.items().upsert(row.copy(updatedAt = old))
                }
                assertEquals(4 + privateRows.size, repo.purgeOldTombstones())
                assertFalse(db.items().hasRows(scope))
                assertNull(db.items().get(uid, pid))
                assertTrue(runCatching { recoverProject(ctx, partial.toByteArray().inputStream(), report, pid) }.isFailure)
                assertNull(db.items().get(uid, pid))
                val fromDisk = file.inputStream().use { recoverProject(ctx, it, report, pid) }
                store.install(fromDisk, null)
                assertEquals(packet, store.packet(store.load(pid)))
                assertTrue(repo.dirtyIds().isEmpty())
            } finally { file.delete() }
        }
    }

    @Test fun changedDocumentAndFirstRemotePullCannotReplaceAnOfflineRecovery() = runBlocking<Unit> {
        inVault { source -> inVault { restored ->
            val origin = create(source)
            val before = origin.fork(origin.load(pid), axis, event, false, "南岸")
            val file = java.io.File.createTempFile("verified", ".zip", ctx.cacheDir)
            try {
                source.writeUpgradeCopy(file)
                val report = file.inputStream().use { rehearseUpgrade(ctx, it) }
                val packet = file.inputStream().use { recoverProject(ctx, it, report, pid) }
                origin.write(before, ending)
                source.writeUpgradeCopy(file)
                val newer = file.inputStream().use { rehearseUpgrade(ctx, it) }
                assertNotEquals(report.blockHashes, newer.blockHashes)
                assertTrue(runCatching { file.inputStream().use { recoverProject(ctx, it, report.copy(created = newer.created), pid) } }.isFailure)
                val target = ProjectLineStore(restored, uid)
                val sync = VaultRepo(restored).syncStore
                target.install(packet, null)
                assertTrue(sync.prepareTarget("one", false))
                assertTrue(sync.prepareTarget("two", true))
                assertTrue(restored.items().dirtyIds(uid).isEmpty())
                val project = restored.items().get(uid, pid)!!
                assertTrue(sync.applyRemote(project.asRemote(1)))
                assertEquals(1, restored.items().get(uid, pid)!!.rev)
                val prior = restored.items().get(uid, "timeline-$pid")!!
                assertFalse(sync.applyRemote(prior.asRemote(4).copy(deleted = true)))
                assertTrue(restored.conflicts().hasOpen(prior.id))
                assertEquals(prior.payload, restored.items().get(uid, prior.id)!!.payload)
                assertFalse(restored.items().get(uid, prior.id)!!.deleted)
                assertEquals(before, target.load(pid))
            } finally { file.delete() }
        } }
    }

    @Test fun t07OriginalChatAndWorldBatchRecheckTheActiveLineAndTheControllerInsideRoom() = runBlocking<Unit> {
        inVault { db ->
            val store = create(db)
            val repo = VaultRepo(db)
            val captain = Oc("captain", pid, "船长", role = "船长")
            repo.saveOc(captain)
            val draftRoot = WorldEntry("island", pid, title = "海岛", content = "海风")
            repo.saveWorld(draftRoot)
            val root = requireNotNull(repo.getWorld(draftRoot.id))
            val main = repo.loadTimeline(pid)
            val index = WorldIndex(root, listOf(root), listOfNotNull(repo.getOc(captain.id)), emptyList(), main, emptyList())
            val packet = WorldContextBuilder.author(WorldSnapshot(index, null), root.id, WorldTask.Organize, "")
            val draft = WorldDraft(WorldSuggestion("风向", "东风", listOf(1)), root.id, ApprovalKind.Event, stamp = Stamp(year = 20))
            val batch = packet.approve(index, listOf(draft))
            assertTrue(repo.worldSourcesCurrent(root.id, packet))
            val archived = (CharacterSource(db, uid).current(pid, captain.id) as ArchiveRead.Ready).archive
            val cast = archived.casting(SliceAnchor(event.stamp))!!
            val session = cast.freeze(cast.defaults, "")
            assertTrue(repo.roleplay.create(session, cast))
            val old = repo.roleplay.read(session.id)!!
            val child = store.fork(store.load(pid), main, event, false, "东岸")
            assertTrue(repo.roleplay.read(session.id)!!.outsideHistory)
            assertFalse(repo.roleplay.create(cast.freeze(cast.defaults, ""), cast))
            assertNull(repo.roleplay.begin(old, "不应发出"))
            assertFalse(repo.worldSourcesCurrent(root.id, packet))
            assertNull(repo.approveWorld(batch))
            assertNull(repo.rawItem(draft.noteId))
            assertEquals(main, repo.loadTimeline(pid))
            val home = store.select(child, child.main.id)
            assertFalse(repo.roleplay.read(session.id)!!.readOnly)
            val owner = BodyRef(child.active.history, captain.id)
            val host = BodyRef(home.main.history, captain.id)
            val borrowed = store.applyChange(home, main, home.advance(home.lines.associate { it.id to 1L })
                .perform(Move.Share, owner, host))
            assertNull(repo.roleplay.begin(old, "不应发出"))
            assertTrue(repo.roleplay.read(session.id)!!.readOnly)
            store.applyChange(borrowed, main, borrowed.perform(Move.Return, owner, host))
            assertEquals(old, repo.roleplay.read(session.id))
            assertNotNull(repo.approveWorld(batch))
            assertNotNull(repo.rawItem(draft.noteId))
            assertNull(repo.approveWorld(batch))
        }
    }

    @Test fun t05AuthorReviewAndBiographyUseOnlyCurrentLocalEndpoints() = runBlocking<Unit> {
        inVault { db ->
            val store = create(db)
            val repo = VaultRepo(db)
            val oc = Oc("lead", pid, "船长")
            val receive = event.copy(actorIds = listOf(oc.id))
            val send = TimelineEvent(title = "寄信", stamp = Stamp(year = 19), actorIds = listOf(oc.id), causeIds = listOf(receive.id))
            repo.saveOc(oc)
            repo.saveTimeline(axis.copy(events = listOf(receive, send)))
            val main = repo.loadTimeline(pid)
            val old = store.load(pid)
            val archive = (CharacterSource(db, uid).current(pid, oc.id) as ArchiveRead.Ready).archive
            val before = archive.lintPlan()
            assertTrue(repo.reviewCurrent(pid, oc.id, before))
            val linked = store.applyChange(old, main, old.connectCause(main, Focus(old.selected, send), Focus(old.selected, receive), "密函原文"))
            assertFalse(repo.reviewCurrent(pid, oc.id, before))
            val after = archive.lintPlan(linked.mainCauses(main))
            assertTrue(repo.reviewCurrent(pid, oc.id, after))
            val branch = store.fork(linked, main, receive, false, "退潮")
            assertFalse(repo.reviewCurrent(pid, oc.id, after))
            assertNull(repo.saveBiography(pid, oc.id))
            store.select(branch, linked.selected)
            val saved = repo.getArticle(requireNotNull(repo.saveBiography(pid, oc.id)))!!
            assertTrue(saved.body.contains("跨时因果 · 寄信 → 出海"))
            assertFalse(saved.body.contains("密函原文"))
            assertFalse(repo.reviewCurrent(pid, oc.id, after))
        }
    }

    private fun noLogin() = HttpAuthProvider(object : LoginStore {
        override fun load(): StoredLogin? = null
        override fun save(login: StoredLogin) = error("No credentials in sync test")
        override fun clear() = Unit
        override fun rebuild() = Unit
    })

    @Test fun t08BrokenSecondPageRollsBackThenAnOlderSwapAndItsRetryCannotRewindEitherBody() = runBlocking<Unit> {
        inVault { west -> inVault { east ->
            val store = create(west)
            val writer = VaultRepo(west)
            val reader = VaultRepo(east)
            val peer = ProjectLineStore(east, uid)
            for (person in listOf("one", "two")) writer.saveOc(Oc(person, pid, person))
            val child = store.enroll(store.fork(store.load(pid), axis, event, false, "北岸"))
            val base = writer.rawItem(id)!!.asRemote(1)
            val a = BodyRef(child.main.history, "one")
            val b = BodyRef(child.active.history, "two")
            val swapped = store.applyChange(child, axis, child.advance(child.lines.associate { it.id to 1L }).perform(Move.Swap, a, b))
            val both = writer.rawItem(id)!!.asRemote(2).copy(serverSeq = 5)
            val project = writer.rawItem(pid)!!.asRemote(1)
            val timeline = writer.rawItem("timeline-$pid")!!.asRemote(1)
            val second = project.copy(rev = 2, serverSeq = 4, payload = JsonObject(project.payload + ("name" to JsonPrimitive("改名"))))
            var broken = true
            var confirmations = 0
            val transport = object : SyncTransport {
                override suspend fun push(deviceId: String, ops: List<SyncOp>): SyncPushResponse = error("No queued writes")
                override fun confirmPull() { confirmations++ }
                override suspend fun pull(since: Long, limit: Int) = when (since) {
                    0L -> SyncPullResponse(listOf(project, timeline.copy(serverSeq = 2), base.copy(serverSeq = 3)), 3, true)
                    3L -> SyncPullResponse(listOf(second, if (broken) both.copy(payload = JsonObject(emptyMap())) else both), 5, true)
                    5L -> SyncPullResponse(listOf(both, base), 6, false)
                    else -> SyncPullResponse(emptyList(), 6, false)
                }
            }
            val engine = SyncEngine(ctx, reader, noLogin())
            assertFalse(engine.exchange(transport, "http:test").ok)
            assertEquals(1, confirmations)
            assertEquals(3L, reader.syncStore.syncCursor())
            assertEquals(1, reader.rawItem(pid)!!.rev)
            assertEquals(child.at(child.main.id), peer.load(pid))
            broken = false
            assertTrue(engine.exchange(transport, "http:test").ok)
            assertEquals(3, confirmations)
            assertEquals(6L, reader.syncStore.syncCursor())
            assertEquals(2, reader.rawItem(pid)!!.rev)
            assertEquals(2, reader.rawItem(id)!!.rev)
            val ready = peer.load(pid)
            assertEquals(swapped.at(child.main.id), ready)
            val frame = ready.studio.replay(ready)
            assertEquals(b.nativeMind, frame[a].controller)
            assertEquals(a.nativeMind, frame[b].controller)
            assertEquals(0, engine.exchange(transport, "http:test").pulled)
            assertEquals(ready, peer.load(pid))
        } }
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
        val auth = noLogin()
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
    @Test fun historyRestoresAnIndependentDraftAcrossReopenAndHonorsPause() = runBlocking<Unit> {
        inVault { db ->
            val store = create(db)
            val branch = store.fork(store.load(pid),axis,event,false,"镜海")
            val prior = store.write(branch,ending)
            val latest = store.write(prior,ending.copy(text="启航"))
            val log = store.history(latest)
            val record = log.single { it.expected == TimeTrack.stamp(latest) }
            store.protect(latest,true)
            val reopened = ProjectLineStore(db,uid)
            assertEquals(prior,reopened.version(latest,record))
            assertTrue(runCatching { reopened.write(latest,ending) }.isFailure)
            assertTrue(reopened.exportPacket(latest).book == latest)
            reopened.protect(latest,false)
            val repaired = reopened.repair(latest,record,prior.selected,"修复")
            assertEquals(ending,repaired.active.ending)
            assertEquals("启航",repaired.line(prior.selected).ending!!.text)
            assertTrue(runCatching { reopened.repair(latest,record,prior.selected,"过期") }.isFailure)
        }
    }
    @Test fun standaloneUsesOnlyLegacyRowsAndDoesNotReplaceTheSource() = runBlocking<Unit> {
        inVault { db ->
            val store = create(db)
            val fork = store.fork(store.load(pid),axis,event,false,"南行")
            val draft = store.event(fork,null,TimelineEvent(title="过江",stamp=Stamp(year=19)))
            val packet = store.exportPacket(draft)
            val copy = store.saveSingle(packet,"南行单线")
            assertNotEquals(pid,copy)
            assertNull(db.items().get(uid,TimeTrack.key(copy)))
            assertFalse(db.items().hasRows("$uid/project-lines/$copy"))
            assertEquals(listOf("出海","过江"),VaultRepo(db).loadTimeline(copy).events.map { it.title })
            assertEquals(packet,store.exportPacket(draft))
            assertEquals(listOf(event),VaultRepo(db).loadTimeline(pid).events)
        }
    }
    @Test fun unconfirmedRoundIsLocalDurableAndNeverCommitsOnReopen() = runBlocking<Unit> {
        inVault { db ->
            val store=create(db)
            val book=store.load(pid)
            val draft=RoundDraft(event,event,true,emptyMap(),false,"",mapOf(BodyRef(book.main.history,"x") to CrossingChoice.Stay))
            val prior=store.packet(book)
            store.keepRound(book,draft)
            val other=ProjectLineStore(db,uid)
            assertEquals(draft,other.pendingRound(book))
            assertEquals(prior,other.packet(book))
            val fresh=draft.copy(decisions=emptyMap())
            other.keepRound(book,fresh)
            val next=other.commitRound(book.previewRound(axis,other.facts(book,axis),fresh))
            val old=other.select(next,book.selected)
            assertNull(store.pendingRound(old))
        }
    }
    @Test fun reverseByIdPreservesAnUnrelatedLaterEndingAndRepairWorksWhilePaused() = runBlocking<Unit> {
        inVault { db ->
            val store=create(db)
            val repo=VaultRepo(db)
            repo.saveOc(Oc("east",pid,"甲")); repo.saveOc(Oc("west",pid,"乙"))
            val parallel=store.fork(store.load(pid),axis,event,false,"彼岸")
            val ready=store.applyChange(parallel,axis,parallel.advance(parallel.lines.associate { it.id to 1L }))
            val a=BodyRef(ready.main.history,"east"); val b=BodyRef(ready.active.history,"west")
            val swap=store.applyChange(ready,axis,ready.perform(Move.Swap,a,b))
            val record=store.history(swap).single { swap.studio.acts.single().id in it.operations }
            val written=store.write(swap,ending)
            val preview=store.inverse(written,record)
            assertTrue(preview.studio.acts.isEmpty()); assertEquals(ending,preview.active.ending)
            val saved=store.undoEntry(written,record,preview)
            assertEquals(a.nativeMind,saved.studio.replay(saved)[a].controller)
            assertEquals(b.nativeMind,saved.studio.replay(saved)[b].controller)
            assertTrue(runCatching { store.undoEntry(saved,record,preview) }.isFailure)
            store.protect(saved,true)
            val repaired=store.repair(saved,record,parallel.selected,"另存")
            assertEquals(saved.lines,repaired.lines.dropLast(1)); assertEquals(saved.studio,repaired.studio)
            assertTrue(store.editingPaused(pid)); assertTrue(runCatching { store.write(repaired,ending) }.isFailure)
        }
    }
    @Test fun perLineCommitUsesThePriorLineAndPullKeepsBothIndependentEdits() = runBlocking<Unit> {
        inVault { db ->
            val store=create(db); val repo=VaultRepo(db)
            val a=store.fork(store.load(pid),axis,event,false,"甲线")
            val b=store.fork(store.select(a,a.main.id),axis,event,false,"乙线")
            val enrolled=store.enroll(b)
            val initial=repo.rawItem(id)!!
            assertTrue(repo.syncStore.adoptIfSameContent(initial,initial.asRemote(1)))
            val local=store.event(enrolled,null,TimelineEvent(stamp=Stamp(year=20),title="乙事"))
            val item=repo.rawItem(id)!!
            val op=repo.syncStore.lineCommit(item,repo.syncStore.baseFor(item)!!)!!
            assertEquals(3,op["format"]!!.jsonPrimitive.int)
            assertEquals(b.selected,op["edits"]!!.jsonArray.single().jsonObject["id"]!!.jsonPrimitive.content)
            assertFalse(op.toString().contains("甲线"))
            val other=local.at(a.selected).edit(local.line(a.selected).withEvent(null,TimelineEvent(stamp=Stamp(year=21),title="甲事"))).recordEdit(local)
            val server=trialJson.encodeToJsonElement(TimeTrack.serializer(),TimeTrack.pack(other)).jsonObject
            assertTrue(repo.syncStore.applyRemote(initial.asRemote(3).copy(payload=server)))
            val merged=store.load(pid)
            assertEquals("甲事",merged.line(a.selected).added.single().title)
            assertEquals("乙事",merged.line(b.selected).added.single().title)
            assertFalse(repo.rawItem(id)!!.dirty)
        }
    }
    @Test fun syncEngineUsesLineProtocolOnlyWhenNegotiatedAndRecoversLostReply() = runBlocking<Unit> {
        inVault { db ->
            val store=create(db);val repo=VaultRepo(db)
            val a=store.fork(store.load(pid),axis,event,false,"南岸")
            val enrolled=store.enroll(a)
            val initial=repo.rawItem(id)!!
            assertTrue(repo.syncStore.adoptIfSameContent(initial,initial.asRemote(1)))
            val written=store.event(enrolled,null,TimelineEvent(stamp=Stamp(year=19),title="靠岸"))
            val server=repo.rawItem(id)!!.asRemote(2)
            var lost=true
            var lines=0
            val transport=object:SyncTransport {
                override suspend fun capabilities() = com.whitemoon319.ocvault.data.net.SyncStatResponse(
                    kinds=listOf("timeTrack","timeBlock"),protocols=listOf(2),features=listOf("lineEditsV1"))
                override suspend fun push(deviceId:String,ops:List<SyncOp>):SyncPushResponse {
                    return SyncPushResponse(ops.map { op ->
                        if (op.id==id) {
                            assertEquals(3,op.payload.getValue("format").jsonPrimitive.int)
                            lines++
                            if (lost) { lost=false; throw java.io.IOException("reply lost") }
                            com.whitemoon319.ocvault.data.net.SyncOpResult(id,"lineApplied",2,2,false,server)
                        } else com.whitemoon319.ocvault.data.net.SyncOpResult(op.id,"ok",1,1)
                    })
                }
                override suspend fun pull(since:Long,limit:Int)=SyncPullResponse(listOf(server),2,false)
            }
            val engine=SyncEngine(ctx,repo,noLogin())
            assertFalse(engine.exchange(transport,"http:line-test").ok)
            assertTrue(repo.rawItem(id)!!.dirty)
            val report=engine.exchange(transport,"http:line-test")
            assertTrue(report.toString(),report.ok);assertEquals(2,lines)
            assertEquals(written,store.load(pid));assertFalse(repo.rawItem(id)!!.dirty)
        }
    }

    @Test fun rejectedProjectDeleteHoldsEveryChildUntilChoiceAndSurvivesReopen() = runBlocking<Unit> {
        val network = Folder()
        val auth = noLogin()
        suspend fun sync(db: AppDb) = SyncEngine(ctx, VaultRepo(db), auth).exchange(
            WebDavTransport(network, { "" }, { _, _ -> }), "dav:delete-test")
        val name = "cascade-${newId()}.db"
        fun open() = Room.databaseBuilder(ctx, AppDb::class.java, name).build()
        var west = open()
        try {
            val writer = VaultRepo(west)
            create(west)
            val person = Oc("actor_001", pid, "林照夜")
            val article = Article(id = "chapter_a", projectId = pid, title = "信", body = "原稿")
            val earlier = article.copy(id = "chapter_b")
            val world = WorldEntry(id = "world_port", projectId = pid, title = "码头")
            writer.saveOc(person)
            writer.saveTimeline(axis.copy(events = listOf(event.copy(actorIds = listOf(person.id)))))
            writer.saveArticle(article, false)
            writer.saveArticle(earlier, false)
            writer.saveWorld(world)
            assertTrue(writer.recordAnswer(AnswerLog(id = "answer_01", projectId = pid, answer = "航海")))
            val bytes = ByteArray(WorldFile.BLOCK + 31) { it.toByte() }
            val staged = java.io.File.createTempFile("rc-attachment", ".bin", ctx.cacheDir)
            val file = try {
                staged.outputStream().use { WorldFile.stage(pid, world.id, world.id, "船票.bin", bytes.inputStream(), it) }
                    .also { assertTrue(writer.worldFiles.add(it, staged)) }
            } finally { staged.delete() }
            assertTrue(sync(west).ok)
            inVault { east ->
                assertTrue(sync(east).ok)
                val peer = VaultRepo(east)
                peer.saveProject(peer.listProjects().single().copy(name = "新港"))
                assertTrue(sync(east).ok)
            }
            writer.delete(earlier.id)
            writer.saveArticle(article.copy(body = "未发送的本机新稿"), false)
            val snapshot = network.data.toMap()
            writer.deleteProject(pid)
            val refused = sync(west)
            assertNull(refused.error)
            assertTrue(refused.conflicts >= 1 && refused.deferred > 0)
            assertEquals(snapshot, network.data)
            west.close()
            west = open()
            val again = VaultRepo(west)
            assertTrue(sync(west).deferred > 0)
            assertEquals(snapshot, network.data)
            val choice = again.rawItem(pid)!!
            assertTrue(again.resolveConflict(west.conflicts().openFor(pid)!!, false, choice.rev))
            assertEquals("新港", again.listProjects().single().name)
            assertEquals(person.name, again.getOc(person.id)?.name)
            assertEquals("未发送的本机新稿", again.getArticle(article.id)?.body)
            assertTrue(again.rawItem(article.id)!!.dirty)
            assertFalse(again.rawItem(person.id)!!.dirty)
            assertTrue(again.rawItem(earlier.id)!!.deleted)
            assertFalse(again.rawItem("answer_01")!!.deleted)
            val output = java.io.ByteArrayOutputStream()
            assertTrue(again.worldFiles.read(file, output))
            assertArrayEquals(bytes, output.toByteArray())
            assertTrue(sync(west).ok)
            inVault { target ->
                assertTrue(sync(target).ok)
                val reader = VaultRepo(target)
                assertEquals("未发送的本机新稿", reader.getArticle(article.id)?.body)
                assertNull(reader.getArticle(earlier.id))
                assertEquals(person.name, reader.getOc(person.id)?.name)
                assertEquals(person.id, reader.loadTimeline(pid).events.single().actorIds.single())
            }
        } finally { west.close(); ctx.deleteDatabase(name) }
    }

    @Test fun parentAckPrecedesAllChildPagesAndRetryKeepsTheDeletionContext() = runBlocking<Unit> {
        inVault { db ->
            val repo = VaultRepo(db)
            create(db)
            repeat(17) { repo.saveArticle(Article(id = "chapter_$it", projectId = pid, body = "原稿"), false) }
            for (key in repo.dirtyIds()) {
                val row = repo.rawItem(key)!!
                assertTrue(repo.syncStore.adoptIfSameContent(row, row.asRemote(1)))
            }
            repo.deleteProject(pid)
            val batch = repo.rawItem(pid)!!.clientUpdatedAt
            var acknowledged = false
            var lose = true
            val ids = linkedSetOf<String>()
            val transport = object : SyncTransport {
                override suspend fun capabilities() = com.whitemoon319.ocvault.data.net.SyncStatResponse(
                    maxPushOps = 2, protocols = listOf(2), features = listOf("projectDeleteV1"))
                override suspend fun push(deviceId: String, ops: List<SyncOp>): SyncPushResponse {
                    assertTrue(ops.size <= 2)
                    if (!acknowledged) {
                        assertEquals(listOf(pid, "timeline-$pid"), ops.map { it.id })
                        acknowledged = true
                    } else {
                        for (op in ops) {
                            assertTrue(op.deleted)
                            assertEquals(com.whitemoon319.ocvault.data.net.DeleteContext(pid, 2, "project", batch), op.deleteContext)
                            ids.add(op.id)
                        }
                        if (lose) { lose = false; throw java.io.IOException("lost acknowledgement") }
                    }
                    return SyncPushResponse(ops.map { com.whitemoon319.ocvault.data.net.SyncOpResult(it.id, "ok", 2, 2) })
                }
                override suspend fun pull(since: Long, limit: Int) = SyncPullResponse(emptyList(), 2L, false)
            }
            assertFalse(SyncEngine(ctx, repo, noLogin()).exchange(transport, "http:rc").ok)
            assertTrue(acknowledged && !lose)
            assertTrue(SyncEngine(ctx, VaultRepo(db), noLogin()).exchange(transport, "http:rc").ok)
            assertEquals(17, ids.size)
            assertTrue(repo.dirtyIds().isEmpty())
        }
    }

    @Test fun davRestoreBetweenPagesRejectsChildTombstone() = runBlocking<Unit> {
        val net = Folder()
        val dav = WebDavTransport(net, { "" }, { _, _ -> })
        val p = SyncOp(pid, "project", 0, false, buildJsonObject { put("id", pid) }, 1)
        val a = SyncOp("actor_001", "oc", 0, false, buildJsonObject { put("projectId", pid) }, 1)
        dav.push("phone", listOf(p, a))
        dav.push("phone", listOf(p.copy(baseRev = 1, deleted = true, clientUpdatedAt = 500)))
        val pending = a.copy(baseRev = 1, deleted = true, clientUpdatedAt = 500,
            deleteContext = com.whitemoon319.ocvault.data.net.DeleteContext(pid, 2, "project", 500))
        dav.push("tablet", listOf(p.copy(baseRev = 2, clientUpdatedAt = 700)))
        val old = net.data.toMap()
        assertEquals("conflict", dav.push("phone", listOf(pending)).results.single().status)
        assertEquals(old, net.data)
    }
}
