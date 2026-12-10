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

    /**
     * 判断优先级（顺序就是优先级，不能调）：
     *
     * 1. **本地没有** → 直接插入。没有任何冲突可言。
     * 2. **本地 dirty** → 保留本地。它有一次还没送出去的修改，
     *    现在覆盖等于把这次修改吃掉。
     * 3. **本地墓碑、远端还活着** → 保留墓碑。删除是用户明确表达的意图；
     *    远端那条活记录只能说明「它还没收到这个意图」，不能说明用户反悔。
     * 4. **远端 rev 不比本地新** → 保留本地。重复推送、乱序到达都会撞上这条。
     * 5. 其余 → 取远端。
     *
     * ── 第 3 条为什么排在第 4 条前面 ────────────────────────────
     *
     * 如果先比 rev，一条「本地已删、远端 rev 更高」的记录会被判定成
     * 「远端更新」而覆盖回来 —— 这正是「删了又冒出来」最隐蔽的一条路：
     * 删除推送被判冲突、服务端并不知道，之后 pull 把旧版本拉回来覆盖。
     */
    fun decide(local: ItemEntity?, remote: SyncRecord): MergeDecision = when {
        local == null -> MergeDecision.Insert

        local.dirty -> MergeDecision.KeepLocal("本地有未推送的改动")

        local.deleted && !remote.deleted -> MergeDecision.KeepLocal("本地墓碑优先")

        remote.rev <= local.rev -> MergeDecision.KeepLocal("远端 rev 不比本地新")

        else -> MergeDecision.TakeRemote
    }
}