package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.net.SyncRecord

/**
 * 远端记录落到本地时「谁赢」。
 *
 * ── 为什么单独抽出来 ────────────────────────────────────────
 *
 * 这段判断原来散在 `applyRemote` 的四个 `if` 里，每一个都是某次
 * 「删了又冒出来」之后补上去的。散着写有三个问题：
 *
 * 1. 新状态出现时，没人说得清该加在哪一层；
 * 2. 「推进 serverSeq 但不改内容」这个动作被复制了三遍；
 * 3. 想知道某个组合会怎么走，只能对着代码推演，没法验证。
 *
 * 抽成纯函数之后：不用数据库就能测，加分支只改一处，
 * `applyRemote` 只剩「按决定写库」。
 */
sealed interface MergeDecision {

    /** 本地没有这条，插入远端版本 */
    data object Insert : MergeDecision

    /**
     * 保留本地内容，只把 serverSeq 推到远端那个值（游标位置要对，内容不对）。
     *
     * 三种情况共用同一个动作，但原因不同 —— [reason] 只用于日志和测试断言，
     * 不影响行为。
     */
    data class KeepLocal(val reason: String) : MergeDecision

    /** 远端更新，覆盖本地 */
    data object TakeRemote : MergeDecision
}

object MergePolicy {
    // 未上传的本地删除由 dirty 保护。已确认的删除可由更高版本的恢复覆盖。
    fun acknowledge(sent: ItemEntity, current: ItemEntity, rev: Int, seq: Long): ItemEntity =
        if (current.rev != sent.rev || current.id != sent.id) current
        else current.copy(rev = rev, serverSeq = seq, dirty = current != sent)

    fun decide(local: ItemEntity?, remote: SyncRecord): MergeDecision = when {
        local == null -> MergeDecision.Insert

        local.dirty -> MergeDecision.KeepLocal("本地有未推送的改动")


        remote.rev <= local.rev -> MergeDecision.KeepLocal("远端 rev 不比本地新")

        else -> MergeDecision.TakeRemote
    }
}