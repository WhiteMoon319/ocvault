package com.whitemoon319.ocvault.data.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** basePayload 必须是 baseRev 对应的完整原文。只有 v2 的非删除操作允许合并。 */
@Serializable
data class SyncOp(
    val id: String,
    val kind: String,
    val baseRev: Int,
    val deleted: Boolean = false,
    val payload: JsonObject,
    val clientUpdatedAt: Long,
    val merge: Boolean = false,
    val basePayload: JsonObject? = null,
    val deleteContext: DeleteContext? = null,
)

/** Parent revision confirmed before an individual removal or the next page of a cascade. */
@Serializable
data class DeleteContext(val projectId: String, val projectRev: Int, val scope: String, val deletedAt: Long? = null)

@Serializable
data class SyncPushRequest(
    val deviceId: String,
    val ops: List<SyncOp>,
    val protocol: Int = 1,
    val timeTrackFormat: Int = 0,
    val timeBlockFormat: Int = 0,
)

/** 服务端对单条 op 的裁决 */
@Serializable
data class SyncOpResult(
    val id: String = "",
    /** ok / conflict。未知值一律当失败处理，不假设服务端永远只有这两种 */
    val status: String = "",
    /** ok 时的服务端新版本号 */
    val rev: Int = 0,
    val serverSeq: Long = 0,
    val merged: Boolean = false,
    /** conflict 或 merged 时服务端的完整记录 */
    val server: SyncRecord? = null,
)

/**
 * 服务端上的一条记录。
 *
 * 既用于 pull 的变更项，也用于 conflict 里的 `server` 字段 —— 两者形状一致，
 * 服务端就是这么设计的，客户端没必要拆成两个类型。
 */
@Serializable
data class SyncRecord(
    val id: String = "",
    val kind: String = "",
    val rev: Int = 0,
    val serverSeq: Long = 0,
    val deleted: Boolean = false,
    val payload: JsonObject = JsonObject(emptyMap()),
    val clientUpdatedAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class SyncPushResponse(
    val results: List<SyncOpResult> = emptyList(),
    val deviceId: String = "",
    val serverTime: Long = 0,
)

@Serializable
data class SyncPullResponse(
    val changes: List<SyncRecord> = emptyList(),
    /**
     * 本次拉到的最大 serverSeq，下次 pull 传它。
     *
     * 按 serverSeq 升序取而不是按 updated_at —— 后者在同一秒内顺序随机，
     * 客户端按游标推进时会漏记录。
     */
    val serverSeq: Long = 0,
    val hasMore: Boolean = false,
)

@Serializable
data class SyncStatResponse(
    val kinds: List<String> = emptyList(),
    val records: Int = 0,
    val protocols: List<Int> = listOf(1),
    val maxPushOps: Int = 200,
    val serverSeq: Long = 0,
    // Optional protections within existing kinds. Older servers still support whole-day records.
    val features: List<String> = emptyList(),
)
