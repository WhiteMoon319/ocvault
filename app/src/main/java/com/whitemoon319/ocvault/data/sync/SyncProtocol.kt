package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal fun SyncStatResponse.canPush(kind: String) = when (kind) {
    Kind.WorldFile.wire, Kind.WorldPart.wire -> Kind.WorldFile.wire in kinds && Kind.WorldPart.wire in kinds
    Kind.Knowledge.wire, Kind.WorldNote.wire -> kind in kinds
    /* 视图是新 kind：旧服务白名单不认识它，先留在本机不推（deferred，不报错）；WebDAV 不限 */
    Kind.RelationView.wire, Kind.CountryReigns.wire -> kind in kinds
    Kind.GroupRoom.wire, Kind.GroupLine.wire -> Kind.GroupRoom.wire in kinds && Kind.GroupLine.wire in kinds
    Kind.RoleplaySession.wire, Kind.RoleplayTurn.wire ->
        Kind.RoleplaySession.wire in kinds && Kind.RoleplayTurn.wire in kinds
    else -> true
}

internal fun SyncStatResponse.pushProtocol(): Int = when {
    2 in protocols -> 2
    1 in protocols -> 1
    else -> throw IllegalArgumentException("同步协议不兼容，请更新应用")
}

internal fun ItemEntity.toSyncOp(baseJson: String?): SyncOp {
    val local = Json.parseToJsonElement(payload).jsonObject
    val dialogue = kind == Kind.GroupRoom.wire || kind == Kind.GroupLine.wire ||
        kind == Kind.RoleplaySession.wire || kind == Kind.RoleplayTurn.wire
    /* 关系图视图按整条冲突处理，不参与 v2 字段合并（服务端也已排除） */
    val wholeOnly = kind == Kind.CountryReigns.wire || kind == Kind.RelationView.wire || kind == Kind.Knowledge.wire
    val base = if (kind != Kind.WorldNote.wire && kind != Kind.WorldFile.wire && kind != Kind.WorldPart.wire &&
        !dialogue && !wholeOnly && rev > 0 && !deleted && baseJson != null) {
        runCatching { Json.parseToJsonElement(baseJson).jsonObject }.getOrNull()
    } else null
    // 两端都会自动刷新 updatedAt。让这个派生字段保持基准值，修改时间由外层传递。
    val wire = if (base != null && "updatedAt" in local) {
        JsonObject((local - "updatedAt") + base.filterKeys { it == "updatedAt" })
    } else local
    val op = SyncOp(id, kind, rev, deleted, wire, clientUpdatedAt, base != null, base)
    // 单条带基准超出 8 MiB 时保留完整正文，退回整条冲突判定。
    return if (base != null && op.encodedBytes() > 8 * 1024 * 1024 - 512) {
        SyncOp(id, kind, rev, deleted, local, clientUpdatedAt)
    } else op
}

/** 合并期间的新编辑只重放相对发出快照的差异。双方继续改同一字段时转人工冲突。 */
internal fun mergedItem(sent: ItemEntity, current: ItemEntity, result: SyncOpResult): ItemEntity? {
    val server = requireNotNull(result.server) { "合并响应缺少服务端记录" }
    require(result.merged && result.status == "ok" && !sent.deleted && !server.deleted &&
        server.id == sent.id && server.kind == sent.kind && server.rev == result.rev &&
        server.serverSeq == result.serverSeq && server.rev > sent.rev && server.serverSeq > 0
    ) { "合并结果与提交记录不匹配" }
    val accepted = sent.copy(
        payload = server.payload.toString(), rev = server.rev, serverSeq = server.serverSeq,
        clientUpdatedAt = server.clientUpdatedAt, updatedAt = server.updatedAt, dirty = false,
    )
    if (sent == current) return accepted
    if (current.deleted || current.kind != sent.kind) return null
    val before = Json.parseToJsonElement(sent.payload).jsonObject
    val after = Json.parseToJsonElement(current.payload).jsonObject
    val groups = when (sent.kind) {
        Kind.Relation.wire -> ConflictMerge.relationGroups
        Kind.Article.wire -> ConflictMerge.chapterGroups
        else -> emptyList()
    }
    for (group in groups) {
        fun differs(a: JsonObject, b: JsonObject) = group.any { a[it] != b[it] }
        if (differs(before, after) && differs(before, server.payload) && differs(after, server.payload)) return null
    }
    val next = server.payload.toMutableMap()
    for (key in before.keys + after.keys) {
        if (before[key] == after[key]) continue
        if (key != "updatedAt" && next[key] != before[key] && next[key] != after[key]) return null
        val value = after[key]
        if (value == null) next.remove(key) else next[key] = value
    }
    return current.copy(payload = JsonObject(next).toString(), rev = server.rev,
        serverSeq = server.serverSeq, dirty = true)
}

internal fun SyncOp.encodedBytes(): Int =
    Json.encodeToString(SyncOp.serializer(), this).toByteArray(Charsets.UTF_8).size

// Pending is a local generation checkpoint. Neither sync backend should publish it.
internal fun ItemEntity.isGroupCheckpoint() = kind == Kind.GroupLine.wire && !deleted &&
    (Json.parseToJsonElement(payload).jsonObject["state"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "Pending"
