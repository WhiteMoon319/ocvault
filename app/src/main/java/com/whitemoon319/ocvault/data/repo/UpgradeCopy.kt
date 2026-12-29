package com.whitemoon319.ocvault.data.repo

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.time.ProjectLineStore
import com.whitemoon319.ocvault.data.time.TimePacket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.*
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

// Explicit column order independent of physical order after migrations. No SQL, paths or table names from the file.
internal enum class CopyBlock(val table: String, columns: String, private val order: String) {
    Items("oc_item", "ownerUid,id,kind,rev,serverSeq,deleted,payload,clientUpdatedAt,updatedAt,dirty", "id,ownerUid"),
    Bodies("oc_body_version", "ownerUid,articleId,projectId,slot,createdAt,label,body", "articleId,projectId,slot"),
    Versions("oc_item_version", "ownerUid,itemId,seq,serverRev,anchor,data,template,createdAt", "itemId,seq"),
    // Keep the v1 wire layout. serverDeletedAt is only needed by the live resolver.
    // Open conflicts prevent restore and conflict rows never enter the restored library.
    Conflicts("oc_conflict", "id,itemId,kind,localPayload,serverPayload,serverRev,serverSeq,createdAt,resolved,localDeleted,serverDeleted", "id"),
    Bases("oc_sync_base", "ownerUid,id,rev,payload", "id"),
    Progress("oc_sync_state", "ownerUid,since,lastPullAt,lastPushAt", "ownerUid");

    val entry = "$table.rows"
    val width = columns.split(',').size
    val select = "SELECT $columns FROM $table ORDER BY $order"
    // The sync target can contain a private URL or account name. Never reconstruct a live connection.
    val insert = "INSERT INTO $table ($columns${if (table == "oc_sync_state") ",lastError" else ""}) VALUES (" +
        List(width) { "?" }.joinToString() + (if (table == "oc_sync_state") ",''" else "") + ")"
}

@Serializable private data class BlockInfo(val rows: Int, val size: Long, val sha256: String)
@Serializable private data class CopyIndex(val format: String, val created: Long, val blocks: Map<String, BlockInfo>)
internal class DamagedCopy(val blocks: List<CopyBlock>) : IOException()
private const val FORMAT = "ocvault-upgrade-1"
private const val INDEX = "index.json"
private const val LIMIT = 512L * 1024 * 1024
private const val ROW_LIMIT = 8 * 1024 * 1024
private const val MAX_ROWS = 500_000
internal val discardBytes = object : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

private fun CopyBlock.ownerAllowed(owner: String, kind: String, dirty: String): Boolean {
    if (this == CopyBlock.Conflicts || owner == VaultRepo.LOCAL_UID) return true
    return this == CopyBlock.Items && dirty == "0" && kind in setOf("timeIndex", "timeTrack", "timeUndo", "timeCursor", "timeChunk", "timeRevision", "timeSnapshot", "timeProtection", "timeDraft") &&
        owner.matches(Regex("${VaultRepo.LOCAL_UID}/project-lines/[A-Za-z0-9_-]{1,64}"))
}

private suspend fun CopyBlock.encode(db: SupportSQLiteDatabase, output: OutputStream, limit: Long): BlockInfo {
    val digest = MessageDigest.getInstance("SHA-256")
    val out = DataOutputStream(DigestOutputStream(output, digest))
    var rows = 0
    db.query(select).use { c ->
        while (c.moveToNext()) {
            currentCoroutineContext().ensureActive()
            check(++rows <= MAX_ROWS && ownerAllowed(c.getString(0), c.getString(2), if (this == CopyBlock.Items) c.getString(9) else ""))
            val start = out.size()
            repeat(width) { i ->
                val bytes = c.getString(i).encodeToByteArray()
                out.writeInt(bytes.size)
                out.write(bytes)
                check(out.size() - start <= ROW_LIMIT && out.size() <= limit)
            }
        }
    }
    out.flush()
    return BlockInfo(rows, out.size().toLong(), digest.digest().joinToString("") { "%02x".format(it) })
}

/** A consistent cut of all six tables. Compress locally before writing to the user's document provider. */
internal suspend fun AppDb.writeUpgradeCopy(destination: File) = withTransaction {
    val db = openHelper.readableDatabase
    ZipOutputStream(destination.outputStream().buffered()).use { zip ->
        zip.setLevel(1)
        var left = LIMIT
        val blocks = CopyBlock.entries.associate { block ->
            zip.putNextEntry(ZipEntry(block.entry))
            val info = block.encode(db, zip, left)
            left -= info.size
            zip.closeEntry()
            block.entry to info
        }
        zip.putNextEntry(ZipEntry(INDEX))
        zip.write(Json.encodeToString(CopyIndex(FORMAT, System.currentTimeMillis(), blocks)).encodeToByteArray())
        zip.closeEntry()
    }
}

private fun ZipFile.index(): CopyIndex {
    val names = entries().asSequence().take(CopyBlock.entries.size + 2).map { it.name }.toList()
    val expected = CopyBlock.entries.map { it.entry } + INDEX
    require(names.size <= expected.size && names.distinct() == names && expected.containsAll(names))
    val entry = requireNotNull(getEntry(INDEX))
    require(entry.size in 1..8192)
    val bytes = ByteArray(entry.size.toInt())
    DataInputStream(getInputStream(entry)).use { it.readFully(bytes); require(it.read() == -1) }
    val index = Json.decodeFromString<CopyIndex>(bytes.decodeToString(throwOnInvalidSequence = true))
    require(index.format == FORMAT && index.created > 0 && index.blocks.keys.all { it in expected && it != INDEX })
    val missing = CopyBlock.entries.filter { block ->
        val info = index.blocks[block.entry]
        info == null || info.rows !in 0..MAX_ROWS || info.size !in 0..LIMIT ||
            info.size != getEntry(block.entry)?.size || !info.sha256.matches(Regex("[0-9a-f]{64}"))
    }
    if (missing.isNotEmpty()) throw DamagedCopy(missing)
    require(index.blocks.values.sumOf { it.size } <= LIMIT)
    return index
}

private suspend fun CopyBlock.decode(zip: ZipFile, info: BlockInfo, db: SupportSQLiteDatabase, detached: Boolean = false) {
    val hash = MessageDigest.getInstance("SHA-256")
    val input = java.security.DigestInputStream(zip.getInputStream(zip.getEntry(entry)), hash)
    DataInputStream(input.buffered()).use { data ->
        var left = info.size
        repeat(info.rows) {
            currentCoroutineContext().ensureActive()
            val start = left
            val args = Array<Any>(width) {
                val size = data.readInt()
                left -= size.toLong() + 4
                require(size >= 0 && left >= 0 && start - left <= ROW_LIMIT)
                ByteArray(size).also(data::readFully).decodeToString(throwOnInvalidSequence = true)
            }
            require(ownerAllowed(args[0].toString(), args[2].toString(), args.getOrNull(9).toString()))
            if (detached) {
                // Keep the installation's settings, including its first-launch activity record.
                if (this == CopyBlock.Items && args[0] == VaultRepo.LOCAL_UID) {
                    if (args[1] == VaultRepo.SETTINGS_ID) {
                        require(args[2] == "setting")
                        return@repeat
                    }
                    require(args[2] != "setting")
                    args[3] = "0" // no revision, sequence or pending write on a different server
                    args[4] = "0"
                    args[9] = "0"
                }
                if (this == CopyBlock.Versions && args[1] == VaultRepo.SETTINGS_ID) return@repeat
            }
            db.execSQL(insert, args)
        }
        require(left == 0L && data.read() == -1)
    }
    require(hash.digest().joinToString("") { "%02x".format(it) } == info.sha256)
}

/** Only accepts the selected document and a cache directory. No handle to the live vault or sync engine. */
internal suspend fun rehearseUpgrade(context: Context, input: InputStream): CopyReport =
    readUpgrade(context, input) { _, report, _ -> report }

/** Document providers may return different bytes after preview. Recheck all blocks in a new database
 * and detach just the selected packet. No target, server revisions or pending uploads are inherited. */
internal suspend fun recoverProject(context: Context, input: InputStream, shown: CopyReport, pid: String): TimePacket {
    require(shown.problemCount == 0 && shown.conflicts == 0 && shown.recoverable.any { it.id == pid })
    return readUpgrade(context, input) { trial, actual, _ ->
        require(actual == shown)
        val store = ProjectLineStore(trial, VaultRepo.LOCAL_UID)
        store.packet(store.load(pid))
    }
}

private suspend fun <T> readUpgrade(context: Context, input: InputStream, read: suspend (AppDb, CopyReport, File) -> T): T =
    withContext(Dispatchers.IO) {
    val folder = File(context.cacheDir, "rehearsal-${UUID.randomUUID()}")
    check(folder.mkdir())
    val archive = File(folder, "selected.zip")
    fun open() = Room.databaseBuilder(context.applicationContext, AppDb::class.java,
        File(folder, "trial.db").absolutePath).build()
    try {
        archive.outputStream().use { out ->
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                require(n > 0 && total <= LIMIT + 2 * 1024 * 1024)
                out.write(buffer, 0, n)
            }
        }
        val index = ZipFile(archive).use { zip ->
            val index = zip.index()
            val trial = open()
            try {
                trial.withTransaction {
                    for (block in CopyBlock.entries) try {
                        block.decode(zip, index.blocks.getValue(block.entry), trial.openHelper.writableDatabase)
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        throw DamagedCopy(listOf(block))
                    }
                }
            } finally { trial.close() }
            index
        }
        // Verify the bytes Room actually committed, including dirty flags, history and conflict sides.
        val trial = open()
        try {
            val bad = CopyBlock.entries.filter { block ->
                block.encode(trial.openHelper.readableDatabase, discardBytes, LIMIT) != index.blocks.getValue(block.entry)
            }
            if (bad.isNotEmpty()) throw DamagedCopy(bad)
            val report = trial.inspectCopy(index.created, CopyBlock.entries.associateWith { index.blocks.getValue(it.entry).rows })
            read(trial, report.copy(blockHashes = CopyBlock.entries.map { index.blocks.getValue(it.entry).sha256 }), archive)
        } finally { trial.close() }
    } finally { folder.deleteRecursively() }
}


/** Populate a fresh library only. Never replace the active database, even after a successful preview. */
internal suspend fun AppDb.restoreLibrary(context: Context, input: InputStream, shown: CopyReport) {
    require(shown.projects > 0 && shown.conflicts == 0 && shown.problemCount == 0)
    readUpgrade(context, input) { _, actual, file ->
        require(actual == shown)
        ZipFile(file).use { zip ->
            val index = zip.index()
            withTransaction {
                val live = openHelper.writableDatabase
                for (block in CopyBlock.entries) {
                    val filter = when (block) {
                        CopyBlock.Items -> " WHERE NOT (ownerUid = ? AND id = 'settings' AND kind = 'setting' AND deleted = 0)"
                        CopyBlock.Versions -> " WHERE NOT (ownerUid = ? AND itemId = 'settings')"
                        else -> ""
                    }
                    val args = if (filter.isEmpty()) emptyArray() else arrayOf(VaultRepo.LOCAL_UID)
                    live.query("SELECT 1 FROM ${block.table}$filter LIMIT 1", args).use { check(!it.moveToFirst()) }
                }
                for (block in listOf(CopyBlock.Items, CopyBlock.Bodies, CopyBlock.Versions)) {
                    block.decode(zip, index.blocks.getValue(block.entry), live, detached = true)
                }
                val result = inspectCopy(actual.created, actual.counts)
                check(result.problemCount == 0 && result.projects == actual.projects && result.people == actual.people &&
                    result.orders == actual.orders && result.revisions == actual.revisions && result.samples == actual.samples &&
                    result.sessions == actual.sessions && result.attachments == actual.attachments && result.recoverable == actual.recoverable)
            }
        }
    }
}
