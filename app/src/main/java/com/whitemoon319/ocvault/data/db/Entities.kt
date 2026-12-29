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
    @androidx.room.ColumnInfo(defaultValue = "0") val localDeleted: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val serverDeleted: Boolean = false,
    // Originating device timestamp links a project deletion to its timeline across pull pages.
    @androidx.room.ColumnInfo(defaultValue = "0") val serverDeletedAt: Long = 0,
)

/** 同步游标。单行表，ownerUid 是主键 */
@Entity(tableName = "oc_sync_state")
data class SyncStateEntity(
    @PrimaryKey val ownerUid: String,
    /** 已经拉到的最大 serverSeq，下次 pull 传它 */
    val target: String? = null,
    val since: Long = 0,
    val lastPullAt: Long = 0,
    val lastPushAt: Long = 0,
    val lastError: String = "",
)

/**
 * 某条记录的一次历史版本。
 *
 * ── 为什么用本地序号 seq，不用 rev ──────────────────────────
 *
 * 本地改十次、服务端 rev 还是 0（一次都没同步过），十次改动的 rev 全一样。
 * 拿 rev 当主键会互相覆盖，历史直接丢干净。seq 是本地单调递增的，
 * 和同步状态完全解耦。
 *
 * ── 锚点与增量 ────────────────────────────────────────────
 *
 * `anchor = true`：存完整扁平 map + 当时的完整 payload（当还原时的结构模板）
 * `anchor = false`：只存相对**上一版**的 diff（set / del）
 *
 * 第一次保存永远是锚点。还原第 N 版 = 从它之前最近的锚点开始，
 * 依次 apply 到第 N 版。链条长度受 [MAX_VERSIONS_PER_ITEM] 限制，不会很长。
 *
 * ── 为什么相对上一版而不是相对锚点 ──────────────────────────
 *
 * 相对锚点的话，每次改动都要跟「最初的样子」比，改过 20 轮之后 delta
 * 会退化成一整份快照 —— 等于没省。相对上一版每条都小，代价是还原要走链。
 * 链短（≤30）的时候走链比看大 delta 划算。
 */
@Entity(
    tableName = "oc_item_version",
    primaryKeys = ["ownerUid", "itemId", "seq"],
    indices = [Index(value = ["ownerUid", "itemId", "createdAt"])],
)
data class ItemVersionEntity(
    val ownerUid: String,
    val itemId: String,
    /** 本地单调递增序号，从 1 开始 */
    val seq: Int,
    /** 当时的服务端 rev，纯展示用，不参与任何判断 */
    val serverRev: Int = 0,
    /** true = 这条存的是完整扁平 map；false = 存的是相对上一版的增量 */
    val anchor: Boolean = false,
    /** anchor：完整扁平 map 的 JSON；增量：{"set":{…},"del":[…]} */
    val data: String,
    /** 仅 anchor 有值：当时的完整 payload，还原时当结构模板 */
    val template: String = "",
    val createdAt: Long = 0,
) {
    companion object {
        /**
         * 每条记录保留多少个历史版本。
         *
         * 30 是个折中：档案的改动通常集中在最近几天，往回翻三十版足够看出
         * 「我是怎么把这个人写歪的」。再多，占用和列表长度都开始烦人。
         */
        const val MAX_VERSIONS_PER_ITEM = 30
    }
}

/** 首次离线编辑时保存的服务端原文。独立存放，避免加倍占用 oc_item 查询窗口。 */
@Entity(tableName = "oc_sync_base", primaryKeys = ["ownerUid", "id"])
data class SyncBaseEntity(
    val ownerUid: String,
    val id: String,
    val rev: Int,
    val payload: String,
)
