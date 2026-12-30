package com.whitemoon319.ocvault.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class TurnRevision(val id: String, val rev: Int, val updatedAt: Long, val clientUpdatedAt: Long)

@Dao
interface ItemDao {
    @Upsert
    suspend fun saveBase(base: SyncBaseEntity)

    @Query("SELECT payload FROM oc_sync_base WHERE ownerUid=:uid AND id=:id AND rev=:rev")
    suspend fun basePayload(uid: String, id: String, rev: Int): String?

    @Query("DELETE FROM oc_sync_base WHERE ownerUid=:uid AND id=:id")
    suspend fun clearBase(uid: String, id: String)

    @Query("DELETE FROM oc_sync_base WHERE ownerUid=:uid")
    suspend fun clearBases(uid: String)


    @Query("UPDATE oc_item SET rev = 0, serverSeq = 0, dirty = CASE WHEN deleted = 0 AND kind != 'timeBlock' AND (rev > 0 OR dirty = 1) THEN 1 ELSE 0 END WHERE ownerUid = :uid")
    suspend fun rebaseForNewTarget(uid: String)

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND kind = 'timeBlock' AND dirty = 1")
    suspend fun queuedBlocks(uid: String): List<String>

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND kind = 'timeTrack' AND dirty = 1 AND deleted = 0")
    suspend fun pendingTrackIds(uid: String): List<String>

    @Query("UPDATE oc_item SET dirty = :queue WHERE ownerUid = :uid AND id IN (:ids) AND kind = 'timeBlock' AND deleted = 0 AND (rev = 0 OR :queue = 0) AND dirty != :queue")
    suspend fun setBlockQueue(uid: String, ids: List<String>, queue: Boolean)

    @Query("SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND kind = 'timeBlock' AND deleted = 0")
    fun observeBlockCount(uid: String): Flow<Int>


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

    /**
     * 回收站：已打墓碑的记录。
     *
     * 与 [observeKind] 恰好相反 —— 那个把 `deleted = 0` 焊在 SQL 里，这里只要墓碑。
     * 两句话分开写，是因为它们服务于两个相反的界面：列表页「看到的」和
     * 回收站「删掉的」。共用一个查询再在内存里过滤，迟早有人忘了过滤。
     */
    @Query(
        "SELECT * FROM oc_item WHERE ownerUid = :uid AND deleted = 1 AND kind != 'worldPart' " +
            "ORDER BY updatedAt DESC"
    )
    fun observeDeleted(uid: String): Flow<List<ItemEntity>>

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND deleted = 1 AND kind = :kind")
    fun deletedIds(uid: String, kind: String): Flow<List<String>>

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND deleted = 1 AND kind = :kind AND clientUpdatedAt = :batch")
    suspend fun deletedInBatch(uid: String, kind: String, batch: Long): List<ItemEntity>

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id = :id LIMIT 1")
    fun observeItem(uid: String, id: String): Flow<ItemEntity?>

    @Query("DELETE FROM oc_item WHERE ownerUid = :uid AND id = :id")
    suspend fun removeLocal(uid: String, id: String)

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id = :id LIMIT 1")
    suspend fun get(uid: String, id: String): ItemEntity?

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id IN (:ids)")
    suspend fun getByIds(uid: String, ids: List<String>): List<ItemEntity>

    /** 一次性读某类全部（不订阅）。给「今天答过哪些题」这种非响应式场景用 */
    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0")
    suspend fun listKind(uid: String, kind: String): List<ItemEntity>

    // 老版 SQLite 不依赖 JSON1。这里只粗筛，转义或缺少归属字段时留给 Kotlin 核验。
    @Query("""
        SELECT * FROM oc_item
        WHERE ownerUid = :uid AND deleted = 0 AND kind IN (:kinds)
          AND (instr(payload, :projectId) > 0 OR instr(payload, '"projectId"') = 0
               OR instr(payload, char(92) || 'u') > 0)
        ORDER BY kind, id
    """)
    suspend fun archiveCandidates(uid: String, projectId: String, kinds: List<String>): List<ItemEntity>

    @Query("""
        SELECT * FROM oc_item WHERE ownerUid = :uid AND deleted = 1 AND kind = :kind
          AND id IN (SELECT itemId FROM oc_conflict WHERE resolved = 0)
    """)
    suspend fun conflictedTombstones(uid: String, kind: String): List<ItemEntity>

    @Query("""
        SELECT id, rev, updatedAt, clientUpdatedAt FROM oc_item
        WHERE ownerUid = :uid AND deleted = 0 AND kind = :kind
          AND (instr(payload, :projectId) > 0 OR instr(payload, char(92) || 'u') > 0)
        ORDER BY id
    """)
    suspend fun turnRevisions(uid: String, projectId: String, kind: String): List<TurnRevision>

    // A coarse prefilter only. The parsed favorite flag, parent and audience are authoritative.
    @Query("""
        SELECT id FROM oc_item
        WHERE ownerUid = :uid AND deleted = 0 AND kind IN ('groupLine', 'roleplayTurn')
          AND ((instr(payload, :pid) > 0 AND instr(payload, '"favorite"') > 0 AND instr(payload, 'true') > 0)
               OR instr(payload, char(92) || 'u') > 0)
    """)
    suspend fun favoriteCandidates(uid: String, pid: String): List<String>

    /**
     * 整档导出用：所有未删的记录。
     *
     * 刻意**不**包含墓碑（deleted = 1）：导出是给「带走我的东西」用的，
     * 已经删掉的内容不该跟着走 —— 那既泄露又让文件变大。
     */
    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND deleted = 0 ORDER BY kind, id")
    suspend fun exportIds(uid: String): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM oc_item WHERE ownerUid = :uid)")
    suspend fun hasRows(uid: String): Boolean

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0")
    suspend fun idsByKind(uid: String, kind: String): List<String>

    @Query("""SELECT id FROM oc_item WHERE ownerUid = :uid AND kind = 'worldPart' AND deleted = 0
        AND NOT EXISTS (SELECT 1 FROM oc_conflict WHERE itemId = oc_item.id AND resolved = 0)""")
    fun observeAvailableParts(uid: String): Flow<List<String>>

    /** 整条覆盖。rev 由仓库层算好再写，DAO 不猜 */
    @Upsert
    suspend fun upsert(entity: ItemEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ItemEntity>)

    /**
     * 删除 = 打墓碑 + 标记待推送。**rev 不动**。
     *
     * ── 曾经 rev + 1，那是个 bug ────────────────────────────
     *
     * 原来的注释说「rev 也要 +1，否则另一台设备拿旧 rev 推上来，服务端
     * 会认为版本没变直接覆盖」。查了服务端源码（oc-service/src/sync.mjs）
     * 之后发现这个担心是多余的，而 +1 反而制造了一个新问题：
     *
     *   if (!Number.isFinite(baseRev) || baseRev !== exist.rev) → conflict
     *
     * 服务端只接受「baseRev 恰好等于当前 rev」的更新。本地把 rev 加一之后，
     * 下一次推送带的 baseRev 就永远比服务端大 1 —— **每一次删除都会判成
     * 冲突**。而冲突列表里选「留服务端」就等于把刚删掉的东西恢复回来，
     * 于是「删了又冒出来」看起来像个神秘 bug。
     *
     * 而它想防的那件事，服务端本来就会防：删除被接受后服务端 rev 变成
     * R+1，另一台设备拿旧 rev R 推上来，baseRev R ≠ R+1，照样判冲突。
     *
     * 所以本地 rev 保持「我最后一次知道的、服务端那个值」，把判断交给
     * 服务端。新建记录 rev 是 0、服务端没有对应行时会走「新建」分支
     * （那条路不看 baseRev），也不受影响。
     */
    @Query(
        "UPDATE oc_item SET deleted = 1, dirty = 1, " +
            "updatedAt = :ts, clientUpdatedAt = :ts WHERE ownerUid = :uid AND id = :id"
    )
    suspend fun tombstone(uid: String, id: String, ts: Long)

    // A large project can have hundreds of file parts. Never load the whole timeline and
    // multi-line snapshot for every child just to check their acknowledgement flags.
    @Query("""SELECT EXISTS(SELECT 1 FROM oc_item WHERE ownerUid = :uid AND id IN (:ids)
        AND (deleted = 0 OR dirty = 1 OR clientUpdatedAt != :batch OR EXISTS
          (SELECT 1 FROM oc_conflict WHERE itemId = oc_item.id AND resolved = 0)))""")
    suspend fun unsettledHistory(uid: String, ids: List<String>, batch: Long): Boolean

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND dirty = 1 AND deleted = 1 AND clientUpdatedAt >= :batch")
    suspend fun pendingDeletionIds(uid: String, batch: Long): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM oc_item WHERE ownerUid = :uid AND deleted = 1 AND clientUpdatedAt = :batch)")
    suspend fun hasDeletionAt(uid: String, batch: Long): Boolean

    @Query("UPDATE oc_item SET deleted = :deleted, updatedAt = :ts WHERE ownerUid = :scope AND dirty = 0 AND deleted != :deleted")
    suspend fun setLocalDeleted(scope: String, deleted: Boolean, ts: Long)

    @Query("SELECT DISTINCT ownerUid FROM oc_item WHERE substr(ownerUid,1,length(:prefix)) = :prefix AND deleted = 0 AND id = '#index'")
    suspend fun localLineOwners(prefix: String): List<String>

    // Run after the parent purge. Dirty and conflicted projects still own their private history.
    @Query("""DELETE FROM oc_item WHERE substr(ownerUid,1,length(:prefix)) = :prefix
        AND deleted = 1 AND dirty = 0 AND updatedAt < :cutoff
        AND NOT EXISTS (SELECT 1 FROM oc_item AS parent WHERE parent.ownerUid = :uid
            AND parent.id = substr(oc_item.ownerUid, length(:prefix) + 1))""")
    suspend fun purgeLocalLines(uid: String, prefix: String, cutoff: Long): Int

    /** 物理删除只给「清空本地库」用，常规删除一律走墓碑 */
    @Query("DELETE FROM oc_item WHERE ownerUid = :uid")
    suspend fun wipe(uid: String)

    /**
     * 清理过期的本地墓碑。
     *
     * ⚠ `dirty = 0` 是必须的：还没推上去的删除（dirty=1）如果在这里被删掉，
     * 服务端就永远收不到「这条删了」，换台设备一看它还在。
     *
     * 只清「已经同步过的」墓碑：那次删除服务端已经知道，本地这条只剩占地方。
     */
    @Query(
        "DELETE FROM oc_item WHERE ownerUid = :uid AND deleted = 1 " +
            "AND dirty = 0 AND updatedAt < :cutoff " +
            "AND NOT EXISTS (SELECT 1 FROM oc_conflict WHERE itemId = oc_item.id AND resolved = 0) " +
            "AND (kind NOT IN ('timeline','timeTrack') OR NOT EXISTS (SELECT 1 FROM oc_item AS parent " +
            "WHERE parent.ownerUid = :uid AND parent.kind = 'project' AND parent.deleted = 1 " +
            "AND parent.clientUpdatedAt = oc_item.clientUpdatedAt AND (parent.dirty = 1 OR parent.updatedAt >= :cutoff " +
            "OR EXISTS (SELECT 1 FROM oc_conflict WHERE itemId = parent.id AND resolved = 0))))"
    )
    suspend fun purgeTombstones(uid: String, cutoff: Long): Int

    /**
     * 还有多少条没挂企划的（孤儿）。
     *
     * 启动时要做「把旧数据挂到默认企划」，而那次归并需要把每条都解码一遍。
     * 升级后第一次做完之后，这个数就永远是 0 —— 但每次冷启动还是会把
     * 几百条记录 parse 一遍，纯浪费。
     *
     * 这个查询只扫 TEXT、不做 JSON 解析，便宜两个数量级。判据是
     * `"projectId":""` 这个字面量：`encodeDefaults = true`，所以空 projectId
     * 一定被序列化出来，不会因为省略默认值而漏掉。
     */
    @Query(
        "SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND kind = :kind " +
            "AND deleted = 0 AND payload LIKE '%\"projectId\":\"\"%'"
    )
    suspend fun countOrphans(uid: String, kind: String): Int

    @Query("SELECT id FROM oc_item WHERE ownerUid = :uid AND dirty = 1 AND NOT EXISTS (SELECT 1 FROM oc_conflict WHERE itemId=oc_item.id AND resolved=0) ORDER BY CASE WHEN kind='project' AND deleted=1 THEN -1 WHEN kind='timeTrack' THEN 2 WHEN kind='worldFile' THEN 1 ELSE 0 END, updatedAt ASC")
    suspend fun dirtyIds(uid: String): List<String>

    @Query("SELECT * FROM oc_item WHERE ownerUid = :uid AND id IN (:ids) AND dirty = 1 AND NOT EXISTS (SELECT 1 FROM oc_conflict WHERE itemId=oc_item.id AND resolved=0) ORDER BY CASE WHEN kind='project' AND deleted=1 THEN -1 WHEN kind='timeTrack' THEN 2 WHEN kind='worldFile' THEN 1 ELSE 0 END, updatedAt ASC")
    suspend fun dirtyPage(uid: String, ids: List<String>): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND dirty = 1")
    fun observeDirtyCount(uid: String): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM oc_item WHERE ownerUid = :uid AND kind = :kind AND deleted = 0"
    )
    suspend fun countOf(uid: String, kind: String): Int
}

/** Live comparison state only, never persisted or sent over the wire. */
data class ConflictPreview(@androidx.room.Embedded val snapshot: ConflictEntity, val localRev: Int)

@Dao
interface ConflictDao {
    @Query("SELECT EXISTS(SELECT 1 FROM oc_conflict WHERE itemId = :id AND resolved = 0)")
    suspend fun hasOpen(id: String): Boolean

    @Query("SELECT * FROM oc_conflict WHERE itemId = :id AND resolved = 0 ORDER BY serverRev DESC LIMIT 1")
    suspend fun openFor(id: String): ConflictEntity?


    // Keep the original snapshot for sync, but show the author the live local side.
    // Observing both tables also invalidates pending field selections after an edit.
    @Query("""
        SELECT c.id, c.itemId, c.kind, COALESCE(i.payload, c.localPayload) AS localPayload,
               COALESCE(i.deleted, c.localDeleted) AS localDeleted, c.serverPayload,
               c.serverDeleted, c.serverDeletedAt, c.serverRev, c.serverSeq, c.createdAt, c.resolved,
               COALESCE(i.rev, -1) AS localRev
        FROM oc_conflict c LEFT JOIN oc_item i
          ON i.ownerUid = :uid AND i.id = c.itemId AND i.kind = c.kind
        WHERE c.resolved = 0 ORDER BY c.createdAt DESC
    """)
    fun observeOpen(uid: String): Flow<List<ConflictPreview>>

    @Query("SELECT COUNT(*) FROM oc_conflict WHERE resolved = 0")
    fun observeOpenCount(): Flow<Int>

    /** 一次性取未处理的冲突。同步开始时用来清理「内容其实一样」的历史假冲突 */
    @Query("SELECT * FROM oc_conflict WHERE resolved = 0")
    suspend fun listOpen(): List<ConflictEntity>

    @Query("SELECT itemId FROM oc_conflict WHERE resolved = 0")
    suspend fun openIds(): List<String>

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

/**
 * 版本历史。
 *
 * 只有按 seq 升序读、按 seq 倒序取最后一条这两种访问方式 —— 历史不需要
 * 随机查询，需要的是「从头走链」。所以没有 observe，全是 suspend。
 * 历史不会在后台自己变化，做成 Flow 反而多一层调度开销。
 */
@Dao
interface VersionDao {

    /** 全量升序。还原任意版本都从这份里走链，所以一次读全比多次查快 */
    @Query("SELECT * FROM oc_item_version WHERE ownerUid = :uid AND itemId = :itemId ORDER BY seq ASC")
    suspend fun list(uid: String, itemId: String): List<ItemVersionEntity>

    /** 最新一条，用来算下一个 seq 和上一版的扁平 map */
    @Query("SELECT * FROM oc_item_version WHERE ownerUid = :uid AND itemId = :itemId ORDER BY seq DESC LIMIT 1")
    suspend fun last(uid: String, itemId: String): ItemVersionEntity?

    @Upsert
    suspend fun upsert(v: ItemVersionEntity)

    @Query("DELETE FROM oc_item_version WHERE ownerUid = :uid AND itemId = :itemId AND seq <= :seq")
    suspend fun dropThrough(uid: String, itemId: String, seq: Int)

    /**
     * 超出保留上限的那些 seq（由旧到新）。
     *
     * 返回的是「该删的」，不是「该留的」—— 判断逻辑留在 Kotlin 层，
     * SQL 只负责排序和截断，避免把 [ItemVersionEntity.MAX_VERSIONS_PER_ITEM]
     * 这个常量抄进字符串里（改一个数要改两处）。
     */
    @Query(
        "SELECT seq FROM oc_item_version WHERE ownerUid = :uid AND itemId = :itemId " +
            "ORDER BY seq ASC LIMIT -1 OFFSET :keep"
    )
    suspend fun obsoleteSeqs(uid: String, itemId: String, keep: Int): List<Int>
}
