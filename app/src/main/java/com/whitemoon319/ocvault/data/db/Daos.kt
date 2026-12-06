package com.whitemoon319.ocvault.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ItemDao {

    /**
     * 列表页只有一个查询入口。
     *
     * `deleted = 0` 写在这里而不是每个调用点各写一遍：墓碑是内部实现，
     * 任何一处在 UI 上漏过滤，用户就会看到「已经删掉的人」。
     */
    @Query(
        "SELECT * FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0 " +
            "ORDER BY updatedAt DESC"
    )
    fun observeKind(uid: String, kind: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id = :id LIMIT 1")
    suspend fun get(uid: String, id: String): ItemEntity?

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id IN (:ids)")
    suspend fun getByIds(uid: String, ids: List<String>): List<ItemEntity>

    /** 一次性读某类全部（不订阅）。给「今天答过哪些题」这种非响应式场景用 */
    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0")
    suspend fun listKind(uid: String, kind: String): List<ItemEntity>

    /** 整条覆盖。rev 由仓库层算好再写，DAO 不猜 */
    @Upsert
    suspend fun upsert(entity: ItemEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ItemEntity>)

    /**
     * 删除 = 打墓碑 + rev 自增 + 标记待推送。
     *
     * rev 也要 +1：否则另一台设备拿旧 rev 推上来，服务端会认为「版本没变，
     * 直接覆盖」—— 把墓碑又写回成活着的记录。
     */
    @Query(
        "UPDATE oc_item SET deleted = 1, dirty = 1, rev = rev + 1, " +
            "updatedAt = :ts, clientUpdatedAt = :ts WHERE ownerUid = :uid AND id = :id"
    )
    suspend fun tombstone(uid: String, id: String, ts: Long)

    /** 物理删除只给「清空本地库」用，常规删除一律走墓碑 */
    @Query("DELETE FROM oc_item WHERE ownerUid = :uid")
    suspend fun wipe(uid: String)

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND dirty = 1 ORDER BY updatedAt ASC")
    suspend fun dirtyOf(uid: String): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND dirty = 1")
    fun observeDirtyCount(uid: String): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0"
    )
    suspend fun countOf(uid: String, kind: String): Int
}

@Dao
interface ConflictDao {

    /** 未处理的冲突。UI 上给一个角标，点进去逐条选 */
    @Query("SELECT * FROM oc_conflict WHERE resolved = 0 ORDER BY createdAt DESC")
    fun observeOpen(): Flow<List<ConflictEntity>>

    @Query("SELECT COUNT(*) FROM oc_conflict WHERE resolved = 0")
    fun observeOpenCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(conflict: ConflictEntity)

    @Query("UPDATE oc_conflict SET resolved = 1 WHERE id = :id")
    suspend fun markResolved(id: String)

    @Query("DELETE FROM oc_conflict WHERE resolved = 1")
    suspend fun clearResolved()
}

@Dao
interface SyncStateDao {

    @Query("SELECT * FROM oc_sync_state WHERE ownerUid = :uid LIMIT 1")
    fun observe(uid: String): Flow<SyncStateEntity?>

    @Query("SELECT * FROM oc_sync_state WHERE ownerUid = :uid LIMIT 1")
    suspend fun get(uid: String): SyncStateEntity?

    @Upsert
    suspend fun upsert(state: SyncStateEntity)
}