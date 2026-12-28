package com.whitemoon319.ocvault.data.time

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.repo.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimelineAlphaRoomTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val uid = VaultRepo.LOCAL_UID
    private val pid = "harbor_four"
    private val lin = Oc("lin", pid, "林照夜")
    private val watch = TimelineEvent("past", Stamp(year = 620), "十年前", actorIds = listOf(lin.id))
    private val quay = TimelineEvent("quay", Stamp(year = 630, month = 8, day = 8), "抵港", actorIds = listOf(lin.id),
        overrides = mapOf(lin.id to mapOf("role" to "守灯人")))
    private val flood = TimelineEvent("flood", Stamp(year = 630, month = 8, day = 9), "沉港", actorIds = listOf(lin.id),
        overrides = mapOf("port" to mapOf("title" to "沉没的雾港"), lin.id to mapOf("role" to "幸存者")))
    private val axis = Timeline(pid, events = listOf(watch, quay, flood))
    private fun fresh() = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).build()
    private suspend fun start(db: AppDb): ProjectLineStore {
        val repo = VaultRepo(db)
        repo.saveProject(Project(id = pid, name = "雾港"))
        repo.saveOc(lin)
        repo.saveOc(Oc("shen", pid, "沈渡"))
        repo.saveWorld(WorldEntry("port", pid, title = "雾港"))
        repo.saveTimeline(axis)
        return ProjectLineStore(db, uid)
    }
    private val draft = RoundDraft(flood, flood, true, mapOf(lin.id to "初九沉港"), true, "灯亮")
    private suspend fun ProjectLineStore.preview(b: ProjectLines) = b.previewRound(axis, facts(b, axis), draft)
    private suspend fun ProjectLineStore.at(b: ProjectLines, e: TimelineEvent) =
        b.resolveAt(axis, b.anchorAt(axis, e, false)!!, facts(b, axis))

    @Test fun fourHarborViewsKeepOneWitnessAndOneWorldPerHistoryAfterReopen() = runBlocking<Unit> {
        val file = "harbor-${newId()}.db"
        fun open() = Room.databaseBuilder(ctx, AppDb::class.java, file).build()
        var db = open()
        try {
            var store = start(db)
            val initial = store.load(pid)
            val first = store.at(initial, flood)
            assertEquals("沉没的雾港", first.facts.worlds.single().title)
            assertEquals("幸存者", first.facts.people.single { it.id == lin.id }.role)
            val before = store.at(initial, watch)
            assertEquals("雾港", before.facts.worlds.single().title)
            assertEquals(listOf(watch), before.events)
            assertTrue(before.facts.notes.isEmpty())
            val leaving = store.fork(initial, axis, flood, true, "离港线")
            val sailed = store.event(leaving, null, flood.copy(id = "leave", title = "离港", overrides = emptyMap()))
            val atSea = store.at(sailed, sailed.active.added.single())
            assertEquals("守灯人", atSea.facts.people.single { it.id == lin.id }.role)
            assertEquals("雾港", atSea.facts.worlds.single().title)
            assertTrue(atSea.facts.notes.isEmpty())
            val home = store.select(sailed, initial.selected)
            val plan = store.preview(home)
            assertEquals(2, plan.retained)
            assertEquals(home, store.load(pid))
            val round = store.commitRound(plan)
            val rescue = store.event(round, null, flood.copy(id = "save", title = "救港", overrides = emptyMap()))
            db.close(); db = open(); store = ProjectLineStore(db, uid)
            val restored = store.load(pid)
            assertEquals(rescue, restored)
            assertEquals(draft.memories, restored.active.round!!.memories)
            assertFalse("shen" in restored.active.round!!.memories)
            val second = store.at(restored, restored.active.added.single())
            assertEquals("雾港", second.facts.worlds.single().title)
            assertEquals("守灯人", second.facts.people.single { it.id == lin.id }.role)
            assertTrue(second.facts.notes.isEmpty())
            assertEquals(first, store.at(store.select(restored, initial.selected), flood))
        } finally { db.close(); ctx.deleteDatabase(file) }
    }

    @Test fun staleResetAfterBackgroundEditSwitchOrRetryCannotOverwriteAFork() = runBlocking<Unit> {
        val db = fresh()
        try {
            val store = start(db)
            val original = store.load(pid)
            val stale = store.preview(original)
            VaultRepo(db).saveOc(lin.copy(name = "新名"))
            assertTrue(runCatching { store.commitRound(stale) }.exceptionOrNull() is TrialConflict)
            val branch = store.fork(original, axis, flood, false, "复验")
            val plan = store.preview(branch)
            val main = store.select(branch, original.selected)
            assertTrue(runCatching { store.commitRound(plan) }.exceptionOrNull() is TrialConflict)
            assertEquals(main, store.load(pid))
            val back = store.select(main, branch.selected)
            val fresh = store.preview(back)
            val next = store.commitRound(fresh)
            assertTrue(runCatching { store.commitRound(fresh) }.exceptionOrNull() is TrialConflict)
            val late = back.join(axis, Focus(back.selected, flood), Focus(original.selected, flood), true, "迟到")
            assertTrue(runCatching { store.applyChange(back, axis, late) }.exceptionOrNull() is TrialConflict)
            assertEquals(next, store.load(pid))
            assertEquals(branch.selected, next.active.round!!.parent)
            assertEquals(3, next.lines.size)
        } finally { db.close() }
    }

    @Test fun largeLineAndIndexRoundTripSplitUnicodeRowsAndRefuseMissingOrDamagedParts() = runBlocking<Unit> {
        val db = fresh()
        try {
            val store = start(db)
            val b = store.fork(store.load(pid), axis, flood, false, "长卷")
            val text = "雾港🌊".repeat(2000)
            val versions = (1..42).fold(b) { book, n -> book.write(Outcome("$n$text", false, false, false)) }
            val next = store.applyChange(b, axis, versions)
            val added = (1..44).map { n -> StoryCause("cause$n", Focus(next.selected, flood.copy(id = "archived$n")),
                Focus(next.main.id, watch), "$n$text") }
            val big = store.applyChange(next, axis, next.copy(studio = next.studio.copy(causes = added)))
            val scope = "$uid/project-lines/$pid"
            val dao = db.items()
            val chunks = dao.exportIds(scope).filter { it.startsWith("#part:") && !it.startsWith("#part:#snapshot:") }
            assertTrue(chunks.any { it.startsWith("#part:#index:") })
            assertTrue(chunks.any { it.startsWith("#part:${big.active.id}:") })
            assertEquals(big, TimeArchive.decode(TimeArchive.encode(store.packet(big))).book)
            val zip = java.io.File.createTempFile("large", ".zip", ctx.cacheDir)
            try {
                db.writeUpgradeCopy(zip)
                val report = zip.inputStream().use { rehearseUpgrade(ctx, it) }
                assertEquals(0, report.problemCount)
                assertEquals(big, zip.inputStream().use { recoverProject(ctx, it, report, pid) }.book)
            } finally { zip.delete() }
            val part = dao.get(scope, chunks.first())!!
            dao.removeLocal(scope, part.id)
            assertTrue(runCatching { store.load(pid) }.isFailure)
            dao.upsert(part.copy(payload = part.payload.reversed()))
            assertTrue(runCatching { store.load(pid) }.isFailure)
            dao.upsert(part)
            val main = store.select(big, big.main.id)
            assertEquals(big.at(big.main.id), store.load(pid))
            val synced = store.enroll(main)
            assertEquals(main, synced)
            assertTrue(dao.exportIds(scope).filter { it.startsWith("#part:") }.all { it.startsWith("#part:#snapshot:") })
            assertEquals(next,store.undoPreview(synced))
            assertEquals(synced, store.load(pid))
        } finally { db.close() }
    }

    @Test fun reviewedLibraryRestoresOnlyIntoAnEmptyTargetAndNeverImportsSyncProgress() = runBlocking<Unit> {
        val source = fresh()
        val target = fresh()
        val file = java.io.File.createTempFile("restore", ".zip", ctx.cacheDir)
        try {
            val store = start(source)
            val b = store.enroll(store.fork(store.load(pid), axis, flood, true, "归港"))
            val writer = VaultRepo(source)
            writer.saveProject(Project(id = "neighbor", name = "邻港"))
            writer.saveSettings(Settings(currentProjectId = pid))
            source.writeUpgradeCopy(file)
            val shown = file.inputStream().use { rehearseUpgrade(ctx, it) }
            assertEquals(0, shown.problemCount)
            val reader = VaultRepo(target)
            val settings = reader.touchActiveDay()
            suspend fun restore() = file.inputStream().use { target.restoreLibrary(ctx, it, shown) }
            val original = file.readBytes()
            writer.saveOc(lin.copy(name = "已变化"))
            source.writeUpgradeCopy(file)
            assertTrue(runCatching { restore() }.isFailure)
            assertTrue(reader.listProjects().isEmpty())
            file.writeBytes(original)
            restore()
            assertEquals(settings, reader.loadSettings())
            assertEquals(setOf(pid, "neighbor"), reader.listProjects().map { it.id }.toSet())
            assertEquals(b, ProjectLineStore(target, uid).load(pid))
            assertEquals(axis, reader.loadTimeline(pid))
            assertTrue(reader.dirtyIds().all { it == VaultRepo.SETTINGS_ID })
            assertNull(target.syncState().get(uid))
            val head = reader.rawItem(TimeTrack.key(pid))!!
            assertEquals(0, head.rev)
            assertTrue(runCatching { restore() }.isFailure)
            assertEquals(head, reader.rawItem(TimeTrack.key(pid)))
        } finally { file.delete(); source.close(); target.close() }
    }
}
