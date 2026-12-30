package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.sync.toSyncOp
import com.whitemoon319.ocvault.data.time.ProjectLineStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ArchiveSafetyRoomTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val pid = "project_a"
    private val uid = VaultRepo.LOCAL_UID
    private val actor = Oc("person_a", pid, "Initial")
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 6, 2, 3)
    private val first = TimelineEvent("letter", day, "来信")
    private val axis = Timeline(pid, events = listOf(first))
    private fun fresh() = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
    private fun exercise(test: suspend VaultRepo.(AppDb) -> Unit) = runBlocking<Unit> {
        val db = fresh()
        try {
            val repo = VaultRepo(db)
            repo.saveProject(Project(pid, "港口"))
            repo.saveTimeline(axis)
            repo.test(db)
        } finally { db.close() }
    }
    private suspend fun roundTrip(db: AppDb, check: suspend VaultRepo.() -> Unit) {
        val target = fresh()
        val file = File.createTempFile("roundtrip", ".zip", context.cacheDir)
        try {
            db.writeUpgradeCopy(file)
            val report = file.inputStream().use { rehearseUpgrade(context, it) }
            assertEquals(0, report.problemCount)
            file.inputStream().use { target.restoreLibrary(context, it, report) }
            VaultRepo(target).check()
        } finally { target.close(); file.delete() }
    }
    private suspend fun VaultRepo.ack(id: String): SyncRecord {
        val row = requireNotNull(rawItem(id))
        val record = SyncRecord(id, row.kind, 1, 1L, false, Json.parseToJsonElement(row.payload).jsonObject,
            row.clientUpdatedAt, row.updatedAt)
        assertTrue(syncStore.adoptIfSameContent(row, record))
        return record
    }
    private fun SyncRecord.changed(field: String) = copy(rev = 2, serverSeq = 2L,
        payload = JsonObject(payload + (field to JsonPrimitive("Remote"))))

    @Test fun mergeOnlyTheEditedFields() = exercise {
        saveOc(actor)
        val cloud = ack(actor.id)
        val base = requireNotNull(getOc(actor.id))
        assertTrue(syncStore.applyRemote(cloud.changed("name")))
        assertNull(editOc(base, base.copy(name = "Local")))
        assertFalse(rawItem(actor.id)!!.dirty)
        val saved = requireNotNull(editOc(base, base.copy(subtitle = "Local")))
        assertEquals("Remote", saved.name)
        assertEquals("Local", saved.subtitle)
        val row = rawItem(actor.id)!!
        val sent = row.toSyncOp(syncStore.baseFor(row))
        assertEquals(2, sent.baseRev)
        assertEquals(JsonPrimitive("Remote"), sent.payload["name"])
        delete(actor.id)
        assertNull(editOc(saved, saved.copy(subtitle = "late")))
        assertNull(getOc(actor.id))
    }

    @Test fun staleAnswerCannotEditOrDeleteNewContent() = exercise {
        val old = AnswerLog(projectId = pid, questionText = "Q", answer = "Initial")
        assertTrue(recordAnswer(old))
        assertTrue(syncStore.applyRemote(ack(old.id).changed("answer")))
        assertFalse(editAnswer(old, "Local"))
        assertFalse(editAnswer(old, null))
        val latest = requireNotNull(currentAnswer(old.id))
        assertEquals("Remote", latest.answer)
        assertTrue(editAnswer(latest, "Revised"))
        assertFalse(editAnswer(latest, null))
        assertTrue(editAnswer(latest.copy(answer = "Revised"), null))
        assertFalse(editAnswer(latest, "late"))
    }

    @Test fun detachedTrashKeepsBothDraftsUntilResolved() = exercise { db ->
        val chapter = Article(id = "chapter_a", projectId = pid, title = "正文", body = "云端旧稿")
        saveArticle(chapter, false)
        val cloud = ack(chapter.id)
        saveArticle(chapter.copy(body = "本机最新稿"), false)
        delete(chapter.id)
        roundTrip(db) {
            assertTrue(syncStore.prepareTarget("http:fixture", false))
            assertTrue(dirtyIds().isEmpty())
            assertEquals(1, syncStore.applyPage(listOf(cloud), 1L).conflicts)
            val conflict = observeOpenConflicts().first().single().snapshot
            assertTrue(conflict.localDeleted && conflict.localPayload.contains("本机最新稿"))
            assertTrue(conflict.serverPayload.contains("云端旧稿"))
            assertNull(getArticle(chapter.id))
            assertFalse(rawItem(chapter.id)!!.dirty)
            assertEquals(0, syncStore.applyPage(listOf(cloud), 1L).conflicts)
        }
        roundTrip(db) {
            assertTrue(syncStore.applyRemote(cloud.copy(deleted = true, payload = JsonObject(emptyMap()))))
            val row = rawItem(chapter.id)!!
            assertTrue(row.deleted && !row.dirty && row.payload.contains("本机最新稿"))
        }
    }

    @Test fun offlineBranchesFollowTheParentPastExpiry() = exercise { db ->
        val store = ProjectLineStore(db, uid)
        val before = store.fork(store.load(pid), axis, first, false, "支线")
        deleteProject(pid)
        val old = nowMs() - 31L * 86400000
        db.openHelper.writableDatabase.execSQL("UPDATE oc_item SET updatedAt=?,clientUpdatedAt=? WHERE deleted=1", arrayOf(old,old))
        purgeOldTombstones()
        assertTrue(restoreItem(pid))
        assertEquals(before, store.load(pid))
        deleteProject(pid)
        db.items().removeLocal("$uid/project-lines/$pid", "#index")
        assertFalse(restoreItem(pid))
        assertTrue(rawItem(pid)!!.deleted)
    }

    @Test fun restoreRequiresLiveParentAndMatchingDeletion() = exercise { db ->
        saveOc(actor)
        val article = Article(projectId = pid, title = "稿")
        saveArticle(article, false)
        val answer = AnswerLog(projectId = pid, answer = "答")
        assertTrue(recordAnswer(answer))
        deleteProject(pid)
        val ids = listOf(actor.id, article.id, answer.id)
        for (id in ids) assertFalse(restoreItem(id))
        assertTrue(restoreItem(pid))
        for (id in ids) {
            val at = rawItem(id)!!.updatedAt
            assertFalse(restoreItem(id, at - 1))
            assertTrue(restoreItem(id, at))
        }
        roundTrip(db) { assertEquals(pid, getOc(actor.id)?.projectId) }
    }

    @Test fun linkedPeopleCannotLeaveUntilReferencesAreRevised() = exercise { db ->
        saveProject(Project("project_b", "彼岸"))
        saveOc(actor)
        saveOc(Oc("person_b", pid, "同伴"))
        val pair = listOf(getOc(actor.id)!!, getOc("person_b")!!)
        assertTrue(ocReferences(pair)!!.isEmpty())
        val linked = axis.copy(events = listOf(first.copy(actorIds = listOf(actor.id))))
        saveTimeline(linked)
        val relation = Relation("relation_a", pid, actor.id, "person_b", type = "朋友")
        assertTrue(createRelation(relation))
        assertEquals(2, ocReferences(pair)!!.size)
        assertFalse(changeCast(pair, "project_b"))
        assertFalse(changeCast(pair, null))
        delete(actor.id)
        saveOc(pair.first().copy(projectId = "project_b"))
        assertEquals(pair.first(), getOc(actor.id))
        roundTrip(db) {
            assertEquals(listOf(actor.id), loadTimeline(pid).events.single().actorIds)
            assertEquals(actor.id, getRelation(relation.id)?.fromId)
        }
        assertTrue(deleteRelation(getRelation(relation.id)!!))
        assertFalse(changeCast(pair, null))
        val links = EventLinks(emptyMap(), emptyMap())
        assertNotNull(saveWorkEvent(linked, linked.events.single(), first, null, links))
        assertTrue(changeCast(pair.take(1), "project_b"))
        assertTrue(changeCast(pair.drop(1), null))
        roundTrip(db) {
            assertEquals("project_b", getOc(actor.id)?.projectId)
            assertNull(getOc("person_b"))
            assertTrue(loadTimeline(pid).events.single().actorIds.isEmpty())
        }
    }

    private val reply = TimelineEvent("reply", day, "回信")
    private val order = DayOrder(day, listOf(listOf(first.id), listOf(reply.id)))
    private val ordered = axis.copy(events = listOf(first, reply), dayOrders = listOf(order))
    private val third = TimelineEvent("meeting", day, "相约")
    private val links = EventLinks(emptyMap(), emptyMap())

    @Test fun reviewBeforeChangingAnOrderedDay() = exercise { db ->
        val pending = PendingEvent("pending_a", "待定")
        saveTimeline(ordered.copy(pendingEvents = listOf(pending)))
        val current = loadTimeline(pid)
        assertNull(saveWorkEvent(current, null, third, null, links))
        assertNull(saveWorkEvent(current, reply, null, null, links))
        assertNull(saveWorkEvent(current, reply, reply.copy(stamp = day.copy(day = 5)), null, links))
        assertNull(editPending(PendingEdit(current, pending, pending, day)))
        assertEquals(current, loadTimeline(pid))
        val clear = requireNotNull(saveDayOrder(DayOrderChange(current, day, null)))
        val added = requireNotNull(saveWorkEvent(clear, null, third, null, links))
        val groups = order.groups + listOf(listOf(third.id))
        assertNotNull(saveDayOrder(DayOrderChange(added, day, groups)))
        roundTrip(db) { assertEquals(groups, DayIndex(loadTimeline(pid)).groups(day)) }
    }

    @Test fun eraMergeRequiresOrderReviewAndMovesGraphFilter() = exercise { db ->
        val other = Era("second_era", "港历", 1500)
        val oldDate = day.copy(eraId = other.id)
        val view = RelationView(projectId = pid, name = "往事", atStamp = oldDate)
        saveRelationView(view)
        saveTimeline(ordered.copy(eras = ordered.eras + other, events = ordered.events + third.copy(stamp = oldDate)))
        val current = loadTimeline(pid)
        val change = requireNotNull(EraChange.remove(current, other.id))
        assertEquals(listOf(day), change.affectedDays)
        assertNull(saveEra(change))
        assertEquals(oldDate, getRelationView(view.id)?.atStamp)
        val clear = requireNotNull(saveDayOrder(DayOrderChange(current, day, null)))
        val merged = requireNotNull(saveEra(requireNotNull(EraChange.remove(clear, other.id))))
        val groups = order.groups + listOf(listOf(third.id))
        assertNotNull(saveDayOrder(DayOrderChange(merged, day, groups)))
        roundTrip(db) {
            assertEquals(groups, DayIndex(loadTimeline(pid)).groups(day))
            assertEquals(day, getRelationView(view.id)?.atStamp)
        }
    }

    @Test fun rollbackPreservesCurrentOwnership() = exercise { db ->
        saveOc(actor)
        val firstVersion = versionStore.versionHistory(actor.id).first().seq
        val other = "project_b"
        saveProject(Project(other, "彼岸"))
        saveOc(actor.copy(projectId = other, name = "改名"))
        deleteProject(pid)
        assertTrue(versionStore.restoreVersion(actor.id, firstVersion, rawItem(actor.id)!!.payload))
        assertFalse(canOpen(pid, Kind.Oc.wire, actor.id))
        assertTrue(canOpen(other, Kind.Oc.wire, actor.id))
        roundTrip(db) {
            assertEquals(other, getOc(actor.id)?.projectId)
            assertEquals(actor.name, getOc(actor.id)?.name)
        }
    }

    @Test fun olderPartialDeletesAreReviewableWithoutUpload() = exercise { db ->
        val store = ProjectLineStore(db, uid)
        val book = store.enroll(store.fork(store.load(pid), axis, first, false, "支线"))
        for (id in dirtyIds()) ack(id)
        val ids = listOf("timeline-$pid", com.whitemoon319.ocvault.data.time.TimeTrack.key(pid))
        for (id in ids) db.items().upsert(rawItem(id)!!.copy(rev = 2, deleted = true, dirty = false, clientUpdatedAt = 1234L))
        syncStore.reviewPartialDeletions()
        syncStore.reviewPartialDeletions()
        assertEquals(book, store.load(pid))
        assertEquals(axis.events, loadTimeline(pid).events)
        assertTrue(dirtyIds().isEmpty())
        val open = observeOpenConflicts().first()
        assertEquals(2, open.size)
        for (c in open) {
            assertFalse(resolveConflict(c.snapshot, false, c.localRev))
            assertTrue(resolveConflict(c.snapshot, true, c.localRev))
        }
        assertTrue(dirtyIds().containsAll(ids))
        roundTrip(db) { assertEquals(axis.events, loadTimeline(pid).events) }
    }

    @Test fun independentlyWrittenCountsSurviveRetriesAndAnOlderBaseline() = exercise { db ->
        val prior = WritingLog(logId(pid, todayKey()), pid, todayKey(), 100)
        val initial = SyncRecord(prior.id, Kind.WritingLog.wire, 1, 1, false, Json.encodeToJsonElement(prior).jsonObject)
        assertTrue(syncStore.applyRemote(initial))
        saveArticle(Article(projectId = pid, body = "春夏秋冬"))
        for (body in listOf("甲乙丙丁", "一二三四五")) {
            val other = fresh()
            try {
                val peer = VaultRepo(other)
                peer.saveProject(Project(pid, "港口"))
                assertTrue(peer.syncStore.applyRemote(initial))
                peer.saveArticle(Article(projectId = pid, body = body))
                val log = peer.dirtyPage(peer.dirtyIds()).single { it.kind == Kind.WritingLog.wire }
                val row = SyncRecord(log.id, log.kind, 1, 2, false, log.toSyncOp(null).payload)
                assertTrue(syncStore.applyRemote(row))
                assertFalse(syncStore.applyRemote(row))
            } finally { other.close() }
            assertEquals(if (body.length == 4) 108 else 113, observeWritingLogs(pid).first().single().words)
        }
        roundTrip(db) { assertEquals(113, observeWritingLogs(pid).first().single().words) }
    }

    @Test fun newCountsAreIndependentOfTheDeletedDay() = exercise { db ->
        saveArticle(Article(projectId = pid, body = "甲乙丙"))
        val id = db.items().idsByKind(uid, Kind.WritingLog.wire).single()
        deleteProject(pid)
        assertTrue(restoreItem(pid))
        saveArticle(Article(projectId = pid, body = "春夏秋冬"))
        assertEquals(4, observeWritingLogs(pid).first().single().words)
        assertTrue(restoreItem(id))
        assertTrue(restoreItem(id))
        assertEquals(7, observeWritingLogs(pid).first().single().words)
    }

    @Test fun explicitFileEnrollmentVerifiesAndQueuesPartsBeforeManifest() = exercise { db ->
        val world = WorldEntry(id = "world_port", projectId = pid, title = "港口")
        saveWorld(world)
        val bytes = ByteArray(WorldFile.BLOCK + 13) { it.toByte() }
        val staged = File.createTempFile("sample", ".bin", context.cacheDir)
        val file = try {
            staged.outputStream().use { WorldFile.stage(pid, world.id, world.id, "地图.bin", bytes.inputStream(), it) }
                .also { assertTrue(worldFiles.add(it, staged)) }
        } finally { staged.delete() }
        val store = ProjectLineStore(db, uid)
        store.enroll(store.fork(store.load(pid), axis, first, false, "支线"))
        val restored = fresh()
        val peer = fresh()
        val zip = File.createTempFile("restored", ".zip", context.cacheDir)
        try {
            db.writeUpgradeCopy(zip)
            val report = zip.inputStream().use { rehearseUpgrade(context, it) }
            zip.inputStream().use { restored.restoreLibrary(context, it, report) }
            val repo = VaultRepo(restored)
            val target = VaultRepo(peer)
            val reader = ProjectLineStore(restored, uid)
            val plan = reader.enrollmentPreview(reader.load(pid))
            assertEquals(listOf(file), plan.files)
            assertTrue(repo.dirtyIds().isEmpty())
            reader.enroll(plan.packet.book, plan, includeFiles = true)
            val ids = repo.dirtyIds()
            for (i in 0 until file.count) assertTrue(ids.indexOf(file.partId(i)) in 0 until ids.indexOf(file.id))
            for ((index, id) in ids.withIndex()) {
                val row = repo.rawItem(id)!!
                assertTrue(target.syncStore.applyRemote(SyncRecord(id, row.kind, 1, index + 1L, false,
                    row.toSyncOp(null).payload, row.clientUpdatedAt, row.updatedAt)))
            }
            val output = java.io.ByteArrayOutputStream()
            assertTrue(target.worldFiles.read(file, output))
            assertArrayEquals(bytes, output.toByteArray())
            assertEquals(plan.packet.book.lines, ProjectLineStore(peer, uid).load(pid).lines)
        } finally { restored.close(); peer.close(); zip.delete() }
    }

    private fun keepRenamedProject(enrolled: Boolean) = exercise { db ->
        val store = ProjectLineStore(db, uid)
        val branch = store.fork(store.load(pid), axis, first, false, "支线")
        val book = if (enrolled) store.enroll(branch) else branch
        val records = dirtyIds().associateWith { ack(it) }
        deleteProject(pid)
        val history = syncStore.deletionGroup(rawItem("timeline-$pid")!!)
        assertEquals(pid, history.first().id)
        assertEquals(if (enrolled) 3 else 2, history.size)
        for (item in history.asReversed()) {
            val remote = records.getValue(item.id)
            syncStore.recordConflict(item, if (item.id == pid) remote.changed("name") else remote)
        }
        val conflict = observeOpenConflicts().first().single { it.snapshot.itemId == pid }
        assertTrue(resolveConflict(conflict.snapshot, false, conflict.localRev))
        assertTrue(observeOpenConflicts().first().isEmpty())
        assertEquals("Remote", listProjects().single().name)
        assertEquals(book, store.load(pid))
        assertEquals(axis.events, loadTimeline(pid).events)
        assertTrue(dirtyIds().isEmpty())
        roundTrip(db) { assertEquals(axis.events, loadTimeline(pid).events) }
    }

    @Test fun keepRenamedProjectWithPrivateBranch() = keepRenamedProject(false)
    @Test fun keepRenamedProjectWithSyncedBranch() = keepRenamedProject(true)
}
