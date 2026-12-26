package com.whitemoon319.ocvault.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Query
import androidx.room.Upsert

/** Local writing history. Tombstones keep their drafts until physical purge. */
@Entity(
    tableName = "oc_body_version",
    primaryKeys = ["ownerUid", "articleId", "projectId", "slot"],
    foreignKeys = [ForeignKey(entity = ItemEntity::class, parentColumns = ["ownerUid", "id"],
        childColumns = ["ownerUid", "articleId"], onDelete = ForeignKey.CASCADE)],
)
data class BodyVersion(
    val ownerUid: String, val articleId: String, val projectId: String, val slot: String,
    val createdAt: Long, val label: String, val body: String,
)

data class BodyHeading(val slot: String, val createdAt: Long, val label: String)

@Dao
interface BodyVersionDao {
    @Upsert
    suspend fun put(entry: BodyVersion)

    @Query("SELECT slot, createdAt, label FROM oc_body_version WHERE ownerUid=:uid AND articleId=:id " +
        "AND projectId=:pid ORDER BY createdAt DESC, slot DESC")
    suspend fun list(uid: String, id: String, pid: String): List<BodyHeading>

    @Query("SELECT * FROM oc_body_version WHERE ownerUid=:uid AND articleId=:id AND projectId=:pid AND slot=:slot")
    suspend fun read(uid: String, id: String, pid: String, slot: String): BodyVersion?

    @Query("DELETE FROM oc_body_version WHERE ownerUid=:uid AND articleId=:id AND projectId=:pid AND slot=:slot")
    suspend fun remove(uid: String, id: String, pid: String, slot: String)

    @Query("DELETE FROM oc_body_version WHERE ownerUid=:uid AND articleId=:id AND projectId=:pid AND slot IN " +
        "(SELECT slot FROM oc_body_version WHERE ownerUid=:uid AND articleId=:id AND projectId=:pid " +
        "AND slot GLOB 'day:*' ORDER BY createdAt DESC, slot DESC LIMIT -1 OFFSET :keep)")
    suspend fun trimDays(uid: String, id: String, pid: String, keep: Int)
}
