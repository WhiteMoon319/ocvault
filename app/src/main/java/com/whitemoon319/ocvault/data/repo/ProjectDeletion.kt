package com.whitemoon319.ocvault.data.repo

import com.whitemoon319.ocvault.data.db.AppDb
import com.whitemoon319.ocvault.data.db.ItemDao
import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.db.SyncBaseEntity
import com.whitemoon319.ocvault.data.model.Kind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Local-only undo metadata, kept beside the sync base, never in the user's payload. This
// namespace cannot collide with a wire id. Target changes and ZIP imports discard sync bases.
private const val PREFIX = "#cascade/"

@Serializable
internal data class PendingCascade(val projectId: String, val batch: Long, val wasDirty: Boolean,
                                   val clientTime: Long, val updated: Long)

internal suspend fun ItemDao.trashChild(row: ItemEntity, pid: String, batch: Long) {
    check(!row.deleted)
    val undo = PendingCascade(pid, batch, row.dirty, row.clientUpdatedAt, row.updatedAt)
    saveBase(SyncBaseEntity(row.ownerUid, PREFIX + row.id, 0, Json.encodeToString(undo)))
    tombstone(row.ownerUid, row.id, batch)
}

internal suspend fun ItemDao.pendingCascade(row: ItemEntity): PendingCascade? =
    basePayload(row.ownerUid, PREFIX + row.id, 0)?.let { Json.decodeFromString<PendingCascade>(it) }
        ?.takeIf { row.deleted && row.clientUpdatedAt == it.batch }

internal suspend fun ItemDao.clearCascade(row: ItemEntity) = clearBase(row.ownerUid, PREFIX + row.id)

internal fun ItemEntity.childProject(): String? {
    if (kind == Kind.Project.wire || kind == Kind.Timeline.wire || kind == Kind.TimeTrack.wire) return null
    val obj = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
    return (obj["projectId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}

// Called inside the transaction accepting the live project or restoring it from Trash.
// Only cancel unacknowledged child deletions. A separate, earlier deletion stays in Trash.
internal suspend fun AppDb.cancelCascade(parent: ItemEntity, restoreChildren: Boolean) {
    val dao = items()
    val uid = parent.ownerUid
    val batch = parent.clientUpdatedAt
    for (id in dao.pendingDeletionIds(uid, batch)) {
        val row = dao.get(uid, id) ?: continue
        if (row.childProject() != parent.id || conflicts().hasOpen(id)) continue
        val undo = dao.pendingCascade(row)
        if (undo != null && (undo.batch != batch || undo.projectId != parent.id)) continue
        // Beta.1 used a separate timestamp for each child, within the same Room transaction.
        // A legacy row has no undo metadata. Preserve its payload and let normal sync recheck it.
        val next = if (restoreChildren) row.copy(deleted = false, dirty = undo?.wasDirty ?: true,
            updatedAt = undo?.updated ?: row.updatedAt, clientUpdatedAt = undo?.clientTime ?: row.clientUpdatedAt)
        else row.copy(dirty = false)
        dao.upsert(next)
        dao.clearCascade(row)
    }
}
