package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.net.SyncRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [MergePolicy] 的回归测试。
 *
 * 这套规则是「删了又冒出来」的唯一防线，而它最容易错的地方不是单个条件，
 * 是**顺序**：墓碑那条如果排在 rev 比较之后，一条「本地已删、远端 rev 更高」
 * 的记录就会被当成「远端更新」覆盖回来。
 *
 * 所以最后两个用例专门钉顺序。
 */
class MergePolicyTest {

    private fun local(
        rev: Int = 0,
        deleted: Boolean = false,
        dirty: Boolean = false,
        seq: Long = 0,
    ) = ItemEntity(
        ownerUid = "u",
        id = "x",
        kind = "oc",
        rev = rev,
        serverSeq = seq,
        deleted = deleted,
        payload = "{}",
        dirty = dirty,
    )

    private fun remote(
        rev: Int = 0,
        deleted: Boolean = false,
        seq: Long = 0,
    ) = SyncRecord(
        id = "x",
        kind = "oc",
        rev = rev,
        serverSeq = seq,
        deleted = deleted,
    )

    @Test
    fun local_missing_inserts() {
        assertEquals(MergeDecision.Insert, MergePolicy.decide(null, remote(rev = 1)))
    }

    @Test
    fun local_dirty_keeps_local() {
        val d = MergePolicy.decide(local(rev = 1, dirty = true), remote(rev = 9))
        assertTrue(d is MergeDecision.KeepLocal)
        assertEquals("本地有未推送的改动", (d as MergeDecision.KeepLocal).reason)
    }

    @Test
    fun synced_delete_accepts_newer_restore() {
        assertEquals(MergeDecision.TakeRemote,
            MergePolicy.decide(local(rev = 1, deleted = true), remote(rev = 5)))
    }

    @Test
    fun upload_ack_preserves_concurrent_edits_and_deletes() {
        val sent = local(rev = 1, dirty = true)
        for (current in listOf(sent.copy(payload = "new"), sent.copy(deleted = true))) {
            assertEquals(current.copy(rev = 2, serverSeq = 3), MergePolicy.acknowledge(sent, current, 2, 3))
        }
        assertEquals(sent.copy(rev = 2, serverSeq = 3, dirty = false), MergePolicy.acknowledge(sent, sent, 2, 3))
    }

    @Test
    fun remote_rev_not_newer_keeps_local() {
        val d = MergePolicy.decide(local(rev = 5), remote(rev = 5))
        assertEquals("远端 rev 不比本地新", (d as MergeDecision.KeepLocal).reason)
    }

    @Test
    fun newer_remote_wins() {
        assertEquals(MergeDecision.TakeRemote, MergePolicy.decide(local(rev = 1), remote(rev = 2)))
    }

    /* ── 顺序 ────────────────────────────────────────────── */

    @Test
    fun stale_restore_cannot_revive_deleted_item() {
        assertTrue(MergePolicy.decide(local(rev = 5, deleted = true), remote(rev = 4)) is MergeDecision.KeepLocal)
    }

    @Test
    fun dirty_priority_beats_tombstone_and_rev() {
        /* 本地既 dirty 又是墓碑：先说「有未推送的改动」，那是更上层的原因 */
        val d = MergePolicy.decide(
            local(rev = 1, deleted = true, dirty = true),
            remote(rev = 9, deleted = false),
        )
        assertEquals("本地有未推送的改动", (d as MergeDecision.KeepLocal).reason)
    }

    @Test
    fun remote_tombstone_overwrites_live_local() {
        /* 反向不成立：远端删了、本地还活着且干净 → 接受删除 */
        assertEquals(
            MergeDecision.TakeRemote,
            MergePolicy.decide(local(rev = 1, deleted = false), remote(rev = 2, deleted = true)),
        )
    }
}