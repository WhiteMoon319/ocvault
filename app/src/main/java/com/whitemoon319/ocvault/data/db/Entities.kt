package com.whitemoon319.ocvault.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 所有业务数据都存这一张表，payload 是领域对象的 JSON。
 *
 * ── 为什么不是一张表一个实体 ────────────────────────────────────
 *
 * 同步的粒度是「整条记录」，不是「某个字段」。如果 OC 拆成 oc / oc_field 两张表，
 * 推送时就得自己拼回一条完整记录，冲突判断也要跨表 —— 而服务端收的本来就是
 * 一个 payload 对象。一张宽表让「本地怎么写」和「远端怎么存」同构，
 * 同步层不用做任何翻译。
 *
 * 代价是不能用 SQL 查「年龄大于 20 的 OC」。但这是个档案应用，
 * 全量几百条，在内存里过滤比在 SQL 里拼 JSON 函数便宜。
 *
 * ── 三个同步字段的意思 ──────────────────────────────────────────
 *
 * rev        服务端分配的版本号，本地新建时为 0，推送成功后更新
 * serverSeq  服务端全局单调序号，pull 的游标就是它
 * dirty      本地改过还没推上去。离线期间一直是 true
 */
@Entity(
    tableName = "oc_item",
    primaryKeys = ["ownerUid", "id"],
    indices = [
        Index(value = ["ownerUid", "kind", "deleted"]),
        Index(value = ["ownerUid", "dirty"]),
        Index(value = ["ownerUid", "serverSeq"]),
    ],
)
data class ItemEntity(
    val ownerUid: String,
    val id: String,
    val kind: String,
    val rev: Int = 0,
    val serverSeq: Long = 0,
    val deleted: Boolean = false,
    val payload: String = "{}",
    val clientUpdatedAt: Long = 0,
    val updatedAt: Long = 0,
    val dirty: Boolean = true,
)

/**
 * 冲突。服务端说「你要改的那条已经不是 rev=N 了」，本地就把两份都留着，
 * 让作者自己选 —— 绝不静默覆盖。
 *
 * 本地版本不存字段级的 diff，只存整份 payload：字段级合并会产出「半个人」
 * （A 设备改弱点、B 设备改年龄，合并后两个都生效，但 A 是在旧年龄上写的弱点）。
 */
@Entity(tableName = "oc_conflict")
data class ConflictEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val kind: String,
    val localPayload: String,
    val serverPayload: String,
    val serverRev: Int,
    val serverSeq: Long,
    val createdAt: Long,
    val resolved: Boolean = false,
)

/** 同步游标。单行表，ownerUid 是主键 */
@Entity(tableName = "oc_sync_state")
data class SyncStateEntity(
    @PrimaryKey val ownerUid: String,
    /** 已经拉到的最大 serverSeq，下次 pull 传它 */
    val since: Long = 0,
    val lastPullAt: Long = 0,
    val lastPushAt: Long = 0,
    val lastError: String = "",
)
