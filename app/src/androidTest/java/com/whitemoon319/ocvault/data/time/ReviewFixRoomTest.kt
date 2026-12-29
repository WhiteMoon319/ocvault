package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.sync.toSyncOp
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewFixRoomTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "review_alpha"
    private val uid = VaultRepo.LOCAL_UID
    private val key = TimeTrack.key(pid)
    private val e = TimelineEvent("reef", Stamp(year = 4), "旧港")
    private val axis = Timeline(pid, events = listOf(e))
    private fun fresh() = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).build()
    private suspend fun <T> inVault(block: suspend (AppDb) -> T): T {
        val db = fresh()
        return try { block(db) } finally { db.close() }
    }
    private suspend fun seed(db: AppDb): ProjectLineStore {
        val repo = VaultRepo(db)
        repo.saveProject(Project(id = pid, name = "远航"))
        repo.saveTimeline(axis)
        return ProjectLineStore(db, uid)
    }
    private fun ItemEntity.remote(n: Int) = SyncRecord(id, kind, n, n.toLong(), deleted,
        Json.parseToJsonElement(payload).jsonObject, clientUpdatedAt, updatedAt)
    private suspend fun chunked(db: AppDb): ProjectLineStore {
        val store = seed(db)
        val fork = store.fork(store.load(pid), axis, e, false, "支线")
        val revised = store.applyChange(fork, axis, fork.reviseInherited(e, e.copy(title = "已删原稿ABC")))
        store.enroll(revised)
        return store
    }
    private suspend fun ack(repo: VaultRepo) {
        for (id in repo.dirtyIds()) {
            val row = repo.rawItem(id)!!
            assertTrue(repo.syncStore.adoptIfSameContent(row, row.remote(row.rev + 1)))
        }
    }
    private suspend fun VaultRepo.parts() = trialJson.decodeFromString<TimeTrack>(rawItem(key)!!.payload).parts(key)

    @Test fun projectDeletionBeforeHeadSuppressesBothFormatsEvenWhenSwitchingTargets() = runBlocking<Unit> {
        for (parts in listOf(false, true)) inVault { db ->
            val store = if (parts) chunked(db) else seed(db).also {
                it.enroll(it.fork(it.load(pid), axis, e, false, "支线"))
            }
            val repo = VaultRepo(db)
            repo.syncStore.prepareTarget("one", true)
            val latest = store.write(store.load(pid), Outcome("离线改稿", false, false, false))
            ack(repo)
            val rows = listOf(pid, "timeline-$pid").map {
                repo.rawItem(it)!!.remote(2).copy(deleted = true, clientUpdatedAt = 100)
            }
            repo.syncStore.applyPage(rows, 2)
            val json = java.io.StringWriter().also { repo.exportAll(it) }.toString()
            assertTrue(Json.parseToJsonElement(json).jsonObject["items"]!!.jsonArray.isEmpty())
            assertTrue(repo.syncStore.prepareTarget("two", true))
            assertTrue(db.items().dirtyIds(uid).isEmpty())
            assertTrue(repo.dirtyIds().isEmpty())
            assertTrue(repo.restoreItem(pid))
            assertEquals(latest, store.load(pid))
            assertTrue(key in repo.dirtyIds())
        }
    }

    @Test fun timelineArrivesAfterDecisionAndReopen() = runBlocking<Unit> {
        val name = "delete-pair-${newId()}.db"
        fun open() = Room.databaseBuilder(ctx, AppDb::class.java, name).build()
        var db = open()
        try {
            val store = seed(db)
            val repo = VaultRepo(db)
            ack(repo)
            val fork = store.fork(store.load(pid), axis, e, false, "独立本机稿")
            val rows = listOf(pid, "timeline-$pid").map {
                repo.rawItem(it)!!.remote(2).copy(deleted = true, clientUpdatedAt = 100)
            }
            repo.syncStore.applyPage(rows.take(1), 2)
            db.close()
            db = open()
            val after = VaultRepo(db)
            val preview = db.conflicts().observeOpen(uid).first().single()
            assertEquals(100L, preview.snapshot.serverDeletedAt)
            assertTrue(after.resolveConflict(preview.snapshot, false, preview.localRev))
            after.syncStore.applyPage(rows.drop(1), 3)
            assertTrue(after.restoreItem(pid))
            assertFalse(after.rawItem("timeline-$pid")!!.deleted)
            assertEquals(axis, after.loadTimeline(pid))
            val restored = ProjectLineStore(db, uid)
            assertEquals(fork, restored.packet(restored.load(pid)).book)
            val file = java.io.File.createTempFile("split", ".zip", ctx.cacheDir)
            try {
                db.writeUpgradeCopy(file)
                assertEquals(0, file.inputStream().use { rehearseUpgrade(ctx, it) }.problemCount)
            } finally { file.delete() }
        } finally { db.close(); ctx.deleteDatabase(name) }
    }

    @Test fun emptyRemoteHeadExplainsWhyFreshDeviceCannotRestore() = runBlocking<Unit> {
        inVault { db -> inVault { peer ->
            chunked(db)
            val repo = VaultRepo(db)
            ack(repo)
            repo.deleteProject(pid)
            val rows = repo.dirtyIds().map { id ->
                val row = repo.rawItem(id)!!
                row.remote(2).copy(payload = row.toSyncOp(null).payload)
            }
            val remote = VaultRepo(peer)
            remote.syncStore.applyPage(rows, 2)
            val trash = remote.observeTrash().first().single { it.id == pid }
            assertTrue(trash.missingTrack)
            assertFalse(remote.restoreItem(pid, trash.at))
            assertTrue(remote.rawItem(pid)!!.deleted)
            assertTrue(remote.dirtyIds().isEmpty())
        } }
    }

    @Test fun separateDeletionBatchesRequireSeparateDecisions() = runBlocking<Unit> {
        inVault { db ->
            val a = seed(db)
            val repo = VaultRepo(db)
            ack(repo)
            a.fork(a.load(pid), axis, e, false, "支线")
            val id = "timeline-$pid"
            val rows = listOf(pid, id).mapIndexed { i, key ->
                repo.rawItem(key)!!.remote(2).copy(deleted = true, clientUpdatedAt = 100L + i)
            }
            repo.syncStore.applyPage(rows, 2)
            assertTrue(repo.resolveConflict(db.conflicts().openFor(pid)!!, true))
            assertTrue(db.conflicts().hasOpen(id))
            assertTrue(repo.resolveConflict(db.conflicts().openFor(id)!!, true))
            assertEquals(axis, repo.loadTimeline(pid))
        }
    }

    @Test fun unrelatedTimelineTombstoneCannotPartiallyReviveProject() = runBlocking<Unit> {
        inVault { db ->
            chunked(db)
            val repo = VaultRepo(db)
            repo.deleteProject(pid)
            val axis = repo.rawItem("timeline-$pid")!!
            db.items().upsert(axis.copy(clientUpdatedAt = axis.clientUpdatedAt - 1))
            assertFalse(repo.restoreItem(pid))
            assertTrue(repo.rawItem(pid)!!.deleted)
            assertTrue(repo.rawItem(key)!!.deleted)
        }
    }

    @Test fun onlyCurrentPartsAreExportedAndRestoringRequeuesExactlyThoseParts() = runBlocking<Unit> {
        inVault { db ->
            val a = chunked(db)
            val repo = VaultRepo(db)
            repo.syncStore.prepareTarget("one", true)
            val original = repo.parts()
            val latest = a.write(a.load(pid), Outcome("续篇", false, false, false))
            val parts = repo.parts()
            val stale = original - parts.toSet()
            assertTrue(stale.isNotEmpty())
            assertTrue(repo.dirtyIds().none { it in stale })
            suspend fun export() = java.io.StringWriter().also { repo.exportAll(it) }.toString()
            val json = export()
            assertTrue(parts.all { it in json } && stale.none { it in json })
            ack(repo)
            repo.deleteProject(pid)
            assertFalse(export().contains("timeBlock"))
            assertTrue(repo.rawItem(key)!!.toSyncOp(null).payload.isEmpty())
            assertTrue(repo.syncStore.prepareTarget("two", true))
            assertTrue(repo.dirtyIds().isEmpty())
            assertTrue(repo.restoreItem(pid))
            assertEquals(latest, a.load(pid))
            assertEquals(parts.toSet(), repo.dirtyIds().filter { it.startsWith("tb-") }.toSet())
        }
    }

    @Test fun projectAndTimelineDeletesAreProtectedInEitherOrderAcrossPages() = runBlocking<Unit> {
        for (first in listOf(true, false)) for (split in listOf(true, false)) inVault { db ->
            val store = seed(db)
            val repo = VaultRepo(db)
            ack(repo)
            val fork = store.fork(store.load(pid), axis, e, false, "支线")
            val ids = listOf(pid, "timeline-$pid").let { if (first) it else it.reversed() }
            val rows = ids.map { repo.rawItem(it)!!.remote(2).copy(deleted = true, clientUpdatedAt = 150) }
            for ((i, page) in rows.chunked(if (split) 1 else 2).withIndex()) repo.syncStore.applyPage(page, i + 1L)
            assertTrue(repo.resolveConflict(db.conflicts().openFor(pid)!!, true))
            assertTrue(db.conflicts().listOpen().isEmpty())
            assertEquals(axis, (db.readMainline(uid, pid) as MainlineRead.Ready).axis)
            assertEquals(fork, store.packet(fork).book)
            assertTrue(repo.dirtyIds().containsAll(ids))
            val file = java.io.File.createTempFile("pair", ".zip", ctx.cacheDir)
            try {
                db.writeUpgradeCopy(file)
                assertEquals(0, file.inputStream().use { rehearseUpgrade(ctx, it) }.problemCount)
            } finally { file.delete() }
        }
    }

    @Test fun acceptingProjectDeletionKeepsThePairRecoverable() = runBlocking<Unit> {
        inVault { db ->
            val a = seed(db)
            val repo = VaultRepo(db)
            ack(repo)
            val fork = a.fork(a.load(pid), axis, e, false, "支线")
            val timeline = "timeline-$pid"
            val rows = listOf(timeline, pid).map { repo.rawItem(it)!!.remote(2).copy(deleted = true, clientUpdatedAt = 150) }
            repo.syncStore.applyPage(rows, 2)
            assertFalse(repo.resolveConflict(db.conflicts().openFor(timeline)!!, false))
            assertTrue(repo.resolveConflict(db.conflicts().openFor(pid)!!, false))
            assertTrue(db.conflicts().listOpen().isEmpty())
            assertTrue(repo.rawItem(timeline)!!.deleted)
            assertTrue(repo.restoreItem(pid))
            assertEquals(axis, repo.loadTimeline(pid))
            assertEquals(fork, a.packet(a.load(pid)).book)
        }
    }

    @Test fun remoteEmptyTombstoneCanRestoreTheLocalManifest() = runBlocking<Unit> {
        inVault { db ->
            val store = chunked(db)
            val before = store.load(pid)
            val repo = VaultRepo(db)
            ack(repo)
            val rows = listOf(pid, "timeline-$pid", key).map { id ->
                val row = repo.rawItem(id)!!.remote(2)
                row.copy(deleted = true, clientUpdatedAt = 50,
                    payload = if (id == key) JsonObject(emptyMap()) else row.payload)
            }
            repo.syncStore.applyPage(rows, 2)
            assertFalse(java.io.StringWriter().also { repo.exportAll(it) }.toString().contains("timeBlock"))
            assertTrue(repo.restoreItem(pid))
            assertEquals(before, store.load(pid))
        }
    }

    @Test fun lostDeletionAckRetainsPrivateManifestForTrash() = runBlocking<Unit> {
        inVault { db ->
            val a = chunked(db)
            val repo = VaultRepo(db)
            val before = a.load(pid)
            ack(repo)
            repo.deleteProject(pid)
            val local = repo.rawItem(key)!!
            val ack = local.remote(local.rev + 1).copy(payload = JsonObject(emptyMap()), clientUpdatedAt = 1)
            assertTrue(repo.syncStore.adoptIfSameContent(local, ack))
            assertEquals(local.payload, repo.rawItem(key)!!.payload)
            assertTrue(repo.restoreItem(pid))
            assertEquals(before, a.load(pid))
        }
    }

    @Test fun restoredKeepLocalUploadsBlocksBeforeHeadWithoutFurtherEdits() = runBlocking<Unit> {
        val file = java.io.File.createTempFile("zip", ".zip", ctx.cacheDir)
        try {
            val original = inVault { db ->
                val a = chunked(db)
                ack(VaultRepo(db))
                db.writeUpgradeCopy(file)
                a.load(pid)
            }
            val report = file.inputStream().use { rehearseUpgrade(ctx, it) }
            inVault { other ->
                file.inputStream().use { other.restoreLibrary(ctx, it, report) }
                val repo = VaultRepo(other)
                val revised = ProjectLines.initial(pid).write(Outcome("远端", false, false, false))
                val peerHead = repo.rawItem(key)!!.remote(2).copy(payload = trialJson.encodeToJsonElement(TimeTrack.pack(revised)).jsonObject)
                val sources = listOf(pid, "timeline-$pid").map { repo.rawItem(it)!!.remote(1) }
                repo.syncStore.applyPage(sources + peerHead, 2)
                assertTrue(repo.resolveConflict(other.conflicts().openFor(key)!!, true))
                val ids = other.items().dirtyIds(uid)
                assertEquals(key, ids.last())
                assertEquals(repo.parts().toSet(), ids.dropLast(1).toSet())
                inVault { db ->
                    val reader = VaultRepo(db)
                    reader.syncStore.applyPage(sources, 1)
                    for (id in ids) {
                        val row = repo.rawItem(id)!!
                        if (id == key) assertTrue(repo.syncStore.partsReady(row))
                        val wire = row.remote(row.rev + 1)
                        assertTrue(reader.syncStore.applyRemote(wire))
                        assertTrue(repo.syncStore.adoptIfSameContent(row, wire))
                    }
                    assertEquals(original.at(original.main.id), ProjectLineStore(db, uid).load(pid))
                }
            }
        } finally { file.delete() }
    }

    @Test fun missingPartsBlockResolutionUntilPullThenArchiveBoth() = runBlocking<Unit> {
        inVault { db -> inVault { peer ->
            val a = seed(db)
            val repo = VaultRepo(db)
            val enrolled = a.enroll(a.fork(a.load(pid), axis, e, false, "本机分支"))
            ack(repo)
            val book = a.write(enrolled, Outcome("出发", false, false, false))
            chunked(peer)
            val other = VaultRepo(peer)
            repo.syncStore.recordConflict(repo.rawItem(key)!!, other.rawItem(key)!!.remote(2))
            val conflict = db.conflicts().openFor(key)!!
            assertFalse(repo.resolveConflict(conflict, true))
            assertFalse(repo.resolveConflict(conflict, false))
            assertTrue(db.conflicts().hasOpen(key))
            assertTrue(a.history(book).none { it.side.isNotEmpty() })
            for (part in other.parts()) repo.syncStore.applyRemote(other.rawItem(part)!!.remote(1))
            assertTrue(repo.resolveConflict(conflict, true))
            assertEquals(setOf("local", "server"), a.history(book).map { it.side }.filter { it.isNotEmpty() }.toSet())
        } }
    }

    @Test fun undoRetainsRetirementAndUpgradesOldUnsentHeads() = runBlocking<Unit> {
        inVault { db ->
            val a = seed(db)
            val repo = VaultRepo(db)
            val start = a.enroll(a.load(pid))
            ack(repo)
            val fork = a.fork(start, axis, e, false, "支线")
            ack(repo)
            val undone = a.undo(fork, a.undoPreview(fork)!!)
            assertEquals(setOf(fork.selected), undone.studio.retired)
            assertTrue(repo.parts().isNotEmpty())
            val legacy = trialJson.encodeToString(TimeTrack.pack(undone))
            db.items().upsert(repo.rawItem(key)!!.copy(payload = legacy))
            val ids = repo.dirtyIds()
            assertTrue(ids.containsAll(repo.parts()))
            assertEquals(undone, a.load(pid))
        }
    }
}
