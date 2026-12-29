package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.db.ItemEntity
import com.whitemoon319.ocvault.data.model.Kind
import com.whitemoon319.ocvault.data.net.SyncOp
import com.whitemoon319.ocvault.data.net.SyncOpResult
import com.whitemoon319.ocvault.data.net.SyncRecord
import com.whitemoon319.ocvault.data.net.SyncStatResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject

internal fun SyncStatResponse.canPush(kind: String) = when (kind) {
    Kind.WorldFile.wire, Kind.WorldPart.wire -> Kind.WorldFile.wire in kinds && Kind.WorldPart.wire in kinds
    Kind.TimeBlock.wire -> kind in kinds && Kind.TimeTrack.wire in kinds
    Kind.Knowledge.wire, Kind.WorldNote.wire -> kind in kinds
    /* 视图是新 kind：旧服务白名单不认识它，先留在本机不推（deferred，不报错）；WebDAV 不限 */
    Kind.RelationView.wire, Kind.CountryReigns.wire, Kind.TimeTrack.wire -> kind in kinds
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
    // A tombstone must not publish the draft or require uploading its private blocks first.
    val local = if (deleted && kind == Kind.TimeTrack.wire) JsonObject(emptyMap())
        else Json.parseToJsonElement(payload).jsonObject
    val dialogue = kind == Kind.GroupRoom.wire || kind == Kind.GroupLine.wire ||
        kind == Kind.RoleplaySession.wire || kind == Kind.RoleplayTurn.wire
    // An era change can reverse a concurrent event interval. The server otherwise merges
    // independent top-level fields, so never opt a timeline into automatic merging.
    val wholeOnly = kind == Kind.TimeBlock.wire || kind == Kind.TimeTrack.wire || kind == Kind.Timeline.wire || kind == Kind.CountryReigns.wire ||
        kind == Kind.RelationView.wire || kind == Kind.Knowledge.wire
    val candidate = if (kind != Kind.WorldNote.wire && kind != Kind.WorldFile.wire && kind != Kind.WorldPart.wire &&
        !dialogue && !wholeOnly && rev > 0 && !deleted && baseJson != null) {
        runCatching { Json.parseToJsonElement(baseJson).jsonObject }.getOrNull()
    } else null
    // A type migration can span old single labels, phases, styles and view filters.
    // Never merge stale fragments back into those records.
    // Independent prose edits retain the existing protocol-v2 behaviour.
    val base = candidate?.takeUnless { original ->
        val groups = when (kind) {
            Kind.Relation.wire -> ConflictMerge.relationGroups
            Kind.Setting.wire -> ConflictMerge.typeSettingsGroups
            else -> emptyList()
        }
        groups.any { keys -> keys.any { original[it] != local[it] } }
    }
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

// OCService v2 returns the original view (merged=true) when two clients extract the
// same legacy layout. This is a duplicate first write, not permission to merge views.
internal fun SyncOp.isInitialViewAck(result: SyncOpResult): Boolean {
    val server = result.server ?: return false
    return result.merged && result.status == "ok" && result.id == id && result.rev == server.rev &&
        result.serverSeq > 0 && result.serverSeq == server.serverSeq && sameInitialView(server)
}

internal fun SyncOp.sameInitialView(server: SyncRecord): Boolean {
    if (kind != Kind.RelationView.wire || server.kind != kind || id != server.id ||
        baseRev != 0 || server.rev != 1 || deleted || server.deleted || payload["id"] != JsonPrimitive(id)) return false
    val project = payload["projectId"] as? JsonPrimitive ?: return false
    if (!project.isString || project.content.isBlank()) return false
    val clocks = setOf("createdAt", "updatedAt")
    for (key in clocks) if (key in server.payload) {
        val time = server.payload[key] as? JsonPrimitive ?: return false
        if (time.isString || time.longOrNull == null) return false
    }
    val left = payload - clocks
    val right = server.payload - clocks
    if (left == right) return true
    // JS serializes 0.0 as 0. Compare only coordinate pairs numerically, without
    // rounding changed coordinates or ignoring unknown fields elsewhere.
    if (left - "graphPos" != right - "graphPos") return false
    val a = left["graphPos"] as? JsonObject ?: return false
    val b = right["graphPos"] as? JsonObject ?: return false
    if (a.keys != b.keys) return false
    for (key in a.keys) {
        val x = a[key] as? JsonArray ?: return false
        val y = b[key] as? JsonArray ?: return false
        if (x.size != 2 || y.size != 2) return false
        for (i in 0..1) {
            val v = x[i].toString().toBigDecimalOrNull() ?: return false
            val w = y[i].toString().toBigDecimalOrNull() ?: return false
            if (v.compareTo(w) != 0) return false
        }
    }
    return true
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
        Kind.Setting.wire -> ConflictMerge.typeSettingsGroups
        Kind.Article.wire -> ConflictMerge.chapterGroups
        Kind.Timeline.wire -> ConflictMerge.timelineGroups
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
