package com.whitemoon319.ocvault.data.repo

import androidx.room.withTransaction
import com.whitemoon319.ocvault.data.db.*
import com.whitemoon319.ocvault.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream

internal class WorldFiles(
    private val db: AppDb, private val uid: String, private val json: Json,
    private val validOwner: suspend (WorldFile, Boolean) -> Boolean,
    private val insert: suspend (String, Kind, String) -> Boolean,
) {
    private val items = db.items()
    private val conflicts = db.conflicts()
    fun decode(row: ItemEntity) = runCatching { json.decodeFromString<WorldFile>(row.payload) }.getOrNull()
        ?.takeIf { row.kind == Kind.WorldFile.wire && it.id == row.id && it.valid() }
    private fun part(row: ItemEntity) = runCatching { json.decodeFromString<WorldPart>(row.payload) }.getOrNull()
        ?.takeIf { row.kind == Kind.WorldPart.wire && it.id == row.id && it.version == 1 }
    val files = items.observeKind(uid, Kind.WorldFile.wire).map { rows -> rows.mapNotNull(::decode) }.flowOn(Dispatchers.Default)

    val availableParts = items.observeAvailableParts(uid).map { it.toHashSet() }.distinctUntilChanged().flowOn(Dispatchers.Default)

    internal suspend fun existingCopy(trash: TrashItem): String? {
        val row = items.get(uid, trash.id)?.takeIf { it.deleted && it.updatedAt == trash.at } ?: return null
        return duplicate(decode(row) ?: return null)?.name
    }

    private suspend fun duplicate(file: WorldFile) = items.listKind(uid, Kind.WorldFile.wire)
        .mapNotNull(::decode).firstOrNull {
            it.projectId == file.projectId && it.rootId == file.rootId && it.ownerId == file.ownerId && it.digest == file.digest
        }

    suspend fun add(file: WorldFile, staged: File): Boolean = db.withTransaction {
        if (!file.valid() || !validOwner(file, false) || items.get(uid, file.id) != null || duplicate(file) != null)
            return@withTransaction false
        staged.inputStream().use { input ->
            file.split(input) {
                check(items.get(uid, it.id) == null && insert(it.id, Kind.WorldPart, json.encodeToString(it)))
            }
        }
        check(insert(file.id, Kind.WorldFile, json.encodeToString(file)))
        true
    }

    private suspend fun live(file: WorldFile, recovering: Boolean = false): Boolean {
        val row = items.get(uid, file.id) ?: return false
        return !row.deleted && !conflicts.hasOpen(file.id) && decode(row) == file && validOwner(file, recovering)
    }

    suspend fun read(file: WorldFile, output: OutputStream, recovering: Boolean = false): Boolean = db.withTransaction {
        live(file, recovering) && file.verify(output) { id ->
            items.get(uid, id)?.takeUnless { it.deleted || conflicts.hasOpen(id) }?.let(::part)
        }
    }

    suspend fun remove(file: WorldFile): Boolean = db.withTransaction {
        if (!live(file)) return@withTransaction false
        val time = nowMs()
        // Refuse partial deletion while a device is still pulling the file.
        if (!file.verify(discard) { id ->
                items.get(uid, id)?.takeUnless { it.deleted || conflicts.hasOpen(id) }?.let(::part)
            }) return@withTransaction false
        for (i in 0 until file.count) items.tombstone(uid, file.partId(i), time)
        items.tombstone(uid, file.id, time)
        true
    }

    suspend fun restore(trash: TrashItem): Boolean = db.withTransaction {
        val row = items.get(uid, trash.id) ?: return@withTransaction false
        val file = decode(row) ?: return@withTransaction false
        if (!row.deleted || row.updatedAt != trash.at || conflicts.hasOpen(file.id) || !validOwner(file, false) || duplicate(file) != null)
            return@withTransaction false
        if (!file.verify(discard) { id ->
                items.get(uid, id)?.takeIf { it.deleted && !conflicts.hasOpen(id) }?.let(::part)
            }) return@withTransaction false
        val time = nowMs()
        for (i in 0..file.count) {
            val old = if (i == file.count) row else requireNotNull(items.get(uid, file.partId(i)))
            items.upsert(old.copy(deleted = false, dirty = true, clientUpdatedAt = time, updatedAt = time))
        }
        true
    }

    suspend fun deleteProject(pid: String) {
        val time = nowMs()
        for (kind in listOf(Kind.WorldFile, Kind.WorldPart)) {
            for (id in items.idsByKind(uid, kind.wire)) {
                val row = items.get(uid, id) ?: continue
                if ((if (kind == Kind.WorldFile) decode(row)?.projectId else part(row)?.projectId) == pid)
                    items.tombstone(uid, id, time)
            }
        }
    }

    private val discard = object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }
}
