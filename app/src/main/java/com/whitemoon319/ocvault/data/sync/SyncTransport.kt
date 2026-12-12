package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.net.SyncStatResponse
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncPullResponse
import com.whitemoon319.ocvault.data.net.SyncPushResponse

/**
 * 同步后端的抽象。
 *
 * ── 为什么要把这件事抽出来 ──────────────────────────────────
 *
 * [SyncEngine] 原来直接调 `OcApi.syncPush/syncPull`，于是「同步逻辑」和
 * 「HTTP 协议」长在了一起。而 WebDAV 不是这套协议：它没有 `serverSeq`、
 * 没有服务端裁决，只有文件和它们的 ETag。
 *
 * 抽出这层之后，引擎关心的是「推一批、拉一页」，至于底下是自建服务还是
 * WebDAV，由实现决定。合并策略、冲突落库、墓碑处理全部留在引擎里 ——
 * 那才是真正需要两套后端表现一致的部分。
 *
 * 返回的 DTO 沿用 [com.whitemoon319.ocvault.data.net.SyncDtos]，因为引擎
 * 与 repo 都按这套形状工作。WebDAV 实现负责把「文件 + ETag」翻译成它。
 */
interface SyncTransport {
    suspend fun capabilities() = SyncStatResponse()
    fun confirmPull() {}


    /**
     * 推一批操作。
     *
     * 实现必须保证：**rev 对不上时不能覆盖**。HTTP 后端靠服务端比对，
     * WebDAV 靠 `If-Match`。这条是整个同步的正确性底线 —— 违反它，
     * 两台设备同时改同一条记录，先写的那份会无声消失。
     */
    suspend fun push(deviceId: String, ops: List<SyncOp>): SyncPushResponse

    /**
     * 拉一页变更。
     *
     * [since] 是上次拉到的位置。WebDAV 实现不真的依赖它做过滤（用 ETag
     * 判断变化更可靠），但签名保留，因为引擎的循环是按它推进的。
     */
    suspend fun pull(since: Long, limit: Int): SyncPullResponse
}