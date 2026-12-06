package com.whitemoon319.ocvault.data.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * ═══════════════════════════ 同步（M3） ═══════════════════════════
 *
 * 服务端约定（实测，2026-12-06）：
 *
 *   GET  /oc/sync/stat              → { records, serverSeq }
 *   GET  /oc/sync/pull?since=&limit= → { changes[], serverSeq, hasMore }
 *   POST /oc/sync/push              → { results[], deviceId, serverTime }
 *
 * 粒度是**整条记录**，不是字段。字段级合并会产出「半个人」——
 * A 设备改弱点、B 设备改年龄，合并后两个都生效，但 A 是在旧年龄上写的弱点。
 *
 * [Payload] 全程用 JsonObject 原样透传，客户端不做任何翻译：服务端存的就是
 * 客户端发的那串 JSON，中间多一层映射就多一处可能出错的地方。
 */

/**
 * 一条推送操作。
 *
 * [baseRev] 是「我是基于服务端第几版改的」。服务端拿它和自己当前的 rev 比：
 * 相等才允许覆盖，不等就判冲突并回传它那一份。
 *
 * **必须显式给出。** 缺了或传 0 一律被判冲突 —— 这是服务端刻意的保守：
 * 宁可多让人选一次，也不想在信息不全时覆盖别人的劳动。
 */
@Serializable
data class SyncOp(
    val id: String,
    val kind: String,
    val baseRev: Int,
    val deleted: Boolean = false,
    val payload: JsonObject,
    val clientUpdatedAt: Long,
)

@Serializable
data class SyncPushRequest(
    val deviceId: String,
    val ops: List<SyncOp>,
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
    /** 仅 status=conflict 时有值：服务端当前那一份 */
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
    val records: Int = 0,
    val serverSeq: Long = 0,
)
