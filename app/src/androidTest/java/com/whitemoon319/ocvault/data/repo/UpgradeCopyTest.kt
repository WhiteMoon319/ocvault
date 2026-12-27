package com.whitemoon319.ocvault.data.repo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.*
import java.util.zip.*

@RunWith(AndroidJUnit4::class)
class UpgradeCopyTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val uid = VaultRepo.LOCAL_UID
    private val pid = "tides1234"
    private val day = Stamp(Timeline.DEFAULT_ERA_ID, 630, 8, 10)
    private fun trial(block: suspend (AppDb, File) -> Unit) = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AppDb::class.java).build()
        val dest = File.createTempFile("fixture", ".zip", context.cacheDir)
        fun temp() = context.cacheDir.list().orEmpty().filter { it.startsWith("rehearsal-") }.toSet()
        val before = temp()
        try {
            val repo = VaultRepo(db)
            repo.saveProject(Project(id = pid, name = "潮汐来信"))
            repo.saveTimeline(Timeline(pid, events = listOf(TimelineEvent("meet", day, "会盟", listOf("a")),
                TimelineEvent("letter", day, "密信")), dayOrders = listOf(DayOrder(day, listOf(listOf("meet"), listOf("letter"))))))
            suspend fun row(id: String, kind: Kind, raw: String) = db.items().upsert(ItemEntity(uid, id, kind.wire, payload = raw))
            row("a", Kind.Oc, Json.encodeToString(Oc(id = "a", projectId = pid, name = "甲")))
            val frozen = RoleplaySession("s", pid, "a", SliceAnchor(day, eventId = "meet"), Timeline.DEFAULT_ERA,
                Persona("甲", 21, emptyList(), "private"), 1L)
            row("s", Kind.RoleplaySession, Json.encodeToString(frozen))
            repo.saveArticle(Article("chapter", pid, "旧稿", body = "未上传", eventId = "meet"), false)
            db.bodyVersions().put(BodyVersion(uid, "chapter", pid, "day", 1, "旧稿", "本机原稿"))
            db.syncState().upsert(SyncStateEntity(uid, "dav:private-address", 42, 7, 8, "private-error"))
            db.items().saveBase(SyncBaseEntity(uid, "chapter", 1, "{}"))
            row("q", Kind.Question, "{}")
            db.conflicts().insert(ConflictEntity("c", "q", Kind.Question.wire, "{}", "{}", 2, 3, 4))
            val stored = db.items().get(uid, "chapter")
            val state = db.syncState().get(uid)
            db.writeUpgradeCopy(dest)
            block(db, dest)
            assertEquals(stored, db.items().get(uid, "chapter"))
            assertEquals(state, db.syncState().get(uid))
            assertTrue(db.conflicts().hasOpen("q"))
            assertEquals("本机原稿", db.bodyVersions().read(uid, "chapter", pid, "day")!!.body)
            assertEquals(before, temp())
        } finally { db.close(); dest.delete() }
    }

    @Test fun reopenAndReadSlicesWithoutTargetOrError() = trial { db, file ->
        val r = file.inputStream().use { rehearseUpgrade(context, it) }
        assertEquals(emptyList<String>(), r.problems)
        assertEquals(1, r.projects); assertEquals(1, r.orders); assertEquals(1, r.sessions)
        assertEquals(1, r.conflicts); assertEquals(42L, r.since); assertEquals(db.items().dirtyIds(uid).size, r.dirty)
        assertEquals(1, r.counts[CopyBlock.Bases]); assertEquals(2, db.bodyVersions().list(uid, "chapter", pid).size)
        assertEquals(db.bodyVersions().list(uid, "chapter", pid).size, r.counts[CopyBlock.Bodies])
        assertEquals("会盟", r.samples.single().event); assertEquals(1, r.samples.single().experiences)
        ZipFile(file).use { zip ->
            val text = zip.getInputStream(zip.getEntry(CopyBlock.Progress.entry)).readBytes().decodeToString()
            assertFalse(text.contains("private"))
        }
    }

    private fun edit(file: File, change: (String, ByteArray) -> ByteArray?): InputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { target -> ZipFile(file).use { zip ->
            for (entry in zip.entries()) {
                val bytes = change(entry.name, zip.getInputStream(entry).use { it.readBytes() }) ?: continue
                target.putNextEntry(ZipEntry(entry.name)); target.write(bytes); target.closeEntry()
            }
        } }
        return out.toByteArray().inputStream()
    }

    @Test fun listsAllMissingTablesAndRejectsPlainSnapshot() = trial { _, file ->
        val missing = listOf(CopyBlock.Bodies, CopyBlock.Bases)
        val broken = edit(file) { key, bytes -> bytes.takeUnless { missing.any { it.entry == key } } }
        val error = runCatching { rehearseUpgrade(context, broken) }.exceptionOrNull()
        assertEquals(missing, (error as DamagedCopy).blocks)
        assertTrue(runCatching { rehearseUpgrade(context, "{}".byteInputStream()) }.isFailure)
    }

    @Test fun damagedOrTruncatedInputCannotReachTheLiveVault() = trial { _, file ->
        val broken = edit(file) { key, bytes -> bytes.also { if (key == CopyBlock.Bodies.entry) it[it.lastIndex] = 65 } }
        val error = runCatching { rehearseUpgrade(context, broken) }.exceptionOrNull()
        assertEquals(listOf(CopyBlock.Bodies), (error as DamagedCopy).blocks)
        assertTrue(runCatching { rehearseUpgrade(context, file.readBytes().copyOf(120).inputStream()) }.isFailure)
    }

    @Test fun namesMissingAttachmentPartsAndVerifiesRecoveredBytes() = trial { db, dest ->
        val body = ByteArray(WorldFile.BLOCK + 17) { it.toByte() }
        val file = WorldFile("source123", pid, "world123", "owner123", "chart.bin", body.size, WorldFile.hash(body), false)
        db.items().upsert(ItemEntity(uid, file.id, Kind.WorldFile.wire, payload = Json.encodeToString(file)))
        db.writeUpgradeCopy(dest)
        assertEquals(listOf(file.partId(0), file.partId(1)), dest.inputStream().use { rehearseUpgrade(context, it) }.problems)
        file.split(body.inputStream()) { db.items().upsert(ItemEntity(uid, it.id, Kind.WorldPart.wire, payload = Json.encodeToString(it))) }
        db.writeUpgradeCopy(dest)
        val result = dest.inputStream().use { rehearseUpgrade(context, it) }
        assertEquals(1, result.attachments); assertTrue(result.problems.isEmpty())
    }
}
