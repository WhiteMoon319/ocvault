package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.model.Kind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 冲突的逐字段合并。
 *
 * ── 为什么需要它 ────────────────────────────────────────────
 *
 * 真实冲突经常是两台设备各改不同的字段：A 改了身份、B 改了简介。
 * 二选一等于逼作者扔掉一半劳动 —— [ConflictDialog] 的注释里早就写了
 * 这句话，但当时的解法是「都留」（另存一份副本），那是绕开冲突而不是
 * 解决冲突。
 *
 * 逐字段合并让作者一个一个挑，最后得到一份两边都对的结果。
 *
 * ── 只处理不含数组索引的路径 ────────────────────────────────
 *
 * `PayloadDelta.flat` 给出的是路径式 key（`fields/0/value`）。
 * 按索引合并**会错位**：A 在 fields 开头插了一个字段，B 的 `fields/1`
 * 就对到了 A 的 `fields/2`。
 *
 * `PayloadDelta.normalizeArrays` 不解决这个 —— 它只把索引重编号成连续的，
 * 服务于「同一台设备的版本回滚」，那个场景下索引是稳定的。
 *
 * 普通字段按路径选取。作品表、章节归属和卷序、事件和时刻、关联角色分别整组选择。
 * 未提供分组的数组仍沿用服务端内容，不能按索引拼接。
 */
object ConflictMerge {
    // 认知正文、来源摘要和时间区间必须整体选择。
    fun allowsFieldMerge(kind: String): Boolean =
        kind != Kind.TimeBlock.wire && kind != Kind.TimeTrack.wire && kind != Kind.WorldFile.wire && kind != Kind.WorldPart.wire &&
            kind != Kind.WorldNote.wire && kind != Kind.Knowledge.wire && kind != Kind.RoleplaySession.wire && kind != Kind.RoleplayTurn.wire &&
            kind != Kind.GroupRoom.wire && kind != Kind.GroupLine.wire &&
            /* 关系图视图是同一张图的布局/筛选偏好：整条取一边，不逐字段拼 */
            kind != Kind.RelationView.wire && kind != Kind.CountryReigns.wire

    // 单例与按企划、日期寻址的记录不能通过随机 ID 读取。
    fun allowsCopy(kind: String): Boolean = kind in setOf(
        Kind.Oc.wire, Kind.Project.wire, Kind.Relation.wire, Kind.World.wire,
        Kind.Answer.wire, Kind.Article.wire, Kind.Question.wire, Kind.Knowledge.wire,
    )

    /**
     * 一处可以独立选择的差异。
     *
     * [key] 是 `PayloadDelta.flat` 的路径，也是 [merge] 的入参。
     */
    data class FieldChoice(
        val key: String,
        val label: String,
        val localValue: String,
        val serverValue: String,
    )

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 把 flat 里的值还原成「给人看的字符串」。
     *
     * `PayloadDelta.flat` 存的是 `JsonPrimitive.toString()` —— 字符串值带双引号，
     * 直接显示会变成 `"皇子"`。那是给 diff 机器比较用的格式，不是给人读的。
     *
     * `{}` / `[]` 是空对象和空数组的标记（见 walk），原样返回，别去解析。
     */
    private fun render(v: String): String {
        if (v == "{}" || v == "[]") return v
        val prim = runCatching { json.parseToJsonElement(v) as? JsonPrimitive }.getOrNull()
        return prim?.contentOrNull ?: v
    }

    /** 路径里有没有数组索引段 */
    private fun hasArrayIndex(path: String): Boolean =
        path.split('/').any { it.toIntOrNull() != null }

    // Treat related fields as a unit, including absent fields on pre-bookshelf clients.
    internal val relationGroups = listOf(
        listOf("phases", "since", "startEventId", "until", "endEventId", "type", "types", "dialogueLinks", "fromId", "toId"),
    )
    internal val typeSettingsGroups = listOf(listOf(
        "relationTypeBooks", "relTypes", "relationTypeStyles", "relationGraphViews", "relationGraphViewSets",
    ))
    internal val timelineGroups = listOf(listOf("eras", "events", "pendingEvents", "dayOrders", "dateRevisions"))
    internal val chapterGroups = listOf(listOf("workId", "book", "order"), listOf("eventId", "stamp"), listOf("scenes"))
    private val writingGroups = relationGroups + typeSettingsGroups + timelineGroups + chapterGroups + listOf(
        listOf("works"),
        listOf("volumes"),
        listOf("linkedOcIds"),
        listOf("sections"),
    )

    private fun objectOrNull(payload: String) =
        runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()

    private fun groups(left: JsonObject, right: JsonObject) =
        // Both clients may omit null workId/eventId on independent or date-only drafts.
        writingGroups.filter { keys -> keys.any { it in left || it in right } }

    private fun JsonObject.group(keys: List<String>) = JsonObject(filterKeys { it in keys })

    /**
     * 列出可逐项选择的差异。
     *
     * 两边一样的路径不返回 —— 那些没有选择的意义。
     */
    fun choices(local: String, server: String): List<FieldChoice> {
        val lf = PayloadDelta.flat(local)
        val sf = PayloadDelta.flat(server)

        val left = objectOrNull(local) ?: return emptyList()
        val right = objectOrNull(server) ?: return emptyList()
        val groups = groups(left, right)
        val grouped = groups.flatten().toSet()
        val whole = groups.mapNotNull { keys ->
            val l = left.group(keys)
            val r = right.group(keys)
            val key = "/" + keys.first()
            if (l == r) null else FieldChoice(key, PayloadDiff.labelOf(key), l.toString(), r.toString())
        }
        return whole + (lf.keys + sf.keys)
            .distinct()
            .filter { !hasArrayIndex(it) && it.drop(1).substringBefore("/") !in grouped }
            .mapNotNull { k ->
                val l = lf[k].orEmpty()
                val s = sf[k].orEmpty()
                if (l == s) null else FieldChoice(k, PayloadDiff.labelOf(k), render(l), render(s))
            }
            .sortedBy { it.key }
    }

    /**
     * 按选择合并。
     *
     * [useLocal] 里的路径取本地值，其余一律取服务端值 —— 服务端是「已经
     * 写进去的那份」，以它为底比以本地为底更安全（本地那份可能从没成功过）。
     *
     * 数组索引路径即使传进来也会被忽略：那是 [choices] 不会产出的东西，
     * 真出现了说明调用方自己拼了 key，不能让它错位写入。
     */
    fun merge(local: String, server: String, useLocal: Set<String>): String {
        val lf = PayloadDelta.flat(local)
        val merged = PayloadDelta.flat(server).toMutableMap()

        val left = objectOrNull(local) ?: return server
        val right = objectOrNull(server) ?: return server
        val groups = groups(left, right)
        val grouped = groups.flatten().toSet()
        for (k in useLocal) {
            if (hasArrayIndex(k) || k.drop(1).substringBefore("/") in grouped) continue
            val v = lf[k]
            if (v != null) {
                merged[k] = v
            } else {
                /* 本地没有这个路径：选择「用本地」等于删掉它 */
                merged.remove(k)
            }
        }
        val result = PayloadDelta.rebuild(server, merged)
        if (groups.isEmpty()) return result
        val fields = (json.parseToJsonElement(result) as JsonObject).toMutableMap()
        for (keys in groups) {
            val source = if ("/" + keys.first() in useLocal) left else right
            fields.keys.removeAll(keys.toSet())
            fields.putAll(source.group(keys))
        }
        return JsonObject(fields).toString()
    }
}
