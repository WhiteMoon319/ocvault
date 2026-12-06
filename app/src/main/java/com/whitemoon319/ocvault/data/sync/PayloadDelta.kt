package com.whitemoon319.ocvault.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 一次增量的内容。
 *
 * [set] 是 `路径 → JSON 字面量`（`"\"祁昭\""` 而不是 `祁昭`，保留类型）。
 * [del] 是被删掉的路径。
 */
data class VersionPatch(
    val set: Map<String, String> = emptyMap(),
    val del: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = set.isEmpty() && del.isEmpty()
}

/**
 * payload 的扁平化 / 增量 / 还原。
 *
 * ── 为什么扁平化 ────────────────────────────────────────────
 *
 * 增量存储要比较两份 JSON。直接比树需要递归对齐、处理数组增删，
 * 代码量大且容易出错；摊平成 `路径 → 叶子值` 之后，比较退化成两个
 * `Map` 的差集，一行就能写对。
 *
 * 路径用 JSON Pointer 风格：`/name`、`/fields/0/value`、`/tags/1`。
 *
 * ── 数组增删怎么办 ──────────────────────────────────────────
 *
 * 摊平后删掉数组第 N 项，后面所有项的索引都会前移，会产出一大批
 * 「假 diff」。这里不去优化它 —— 还原时 [edit] 会自动补齐数组长度，
 * 假 diff 的结果依然是正确的，只是 delta 大了点。字段重排是低频操作，
 * 为它写一套按身份键对齐的算法不划算。
 *
 * ── 还原为什么需要「模板」──────────────────────────────────
 *
 * 扁平 map 只记叶子，不记结构（哪些是数组、哪些是对象）。所以还原时
 * 拿锚点那一版的完整 JSON 当模板，把叶子往里填。
 */
object PayloadDelta {

    private val json = Json { ignoreUnknownKeys = true }

    /* ═════════════════════ 扁平化 ═════════════════════ */

    fun flat(payload: String): Map<String, String> {
        val root = runCatching { json.parseToJsonElement(payload) }.getOrNull()
            ?: return emptyMap()
        val out = mutableMapOf<String, String>()
        walk(root, "", out)
        return out
    }

    private fun walk(el: JsonElement, path: String, out: MutableMap<String, String>) {
        when (el) {
            is JsonObject -> {
                if (el.isEmpty()) {
                    if (path.isNotEmpty()) out[path] = "{}"
                    return
                }
                el.forEach { (k, v) -> walk(v, "$path/$k", out) }
            }

            is JsonArray -> {
                if (el.isEmpty()) {
                    if (path.isNotEmpty()) out[path] = "[]"
                    return
                }
                el.forEachIndexed { i, v -> walk(v, "$path/$i", out) }
            }

            is JsonPrimitive -> {
                if (path.isNotEmpty()) out[path] = el.toString()
            }
        }
    }

    /* ═════════════════════ 差异 ═════════════════════ */

    /** 从 [base] 到 [next] 需要做什么 */
    fun diff(base: Map<String, String>, next: Map<String, String>): VersionPatch {
        val set = mutableMapOf<String, String>()
        val del = mutableListOf<String>()

        next.forEach { (p, v) ->
            if (base[p] != v) set[p] = v
        }
        base.keys.forEach { p ->
            if (!next.containsKey(p)) del += p
        }
        return VersionPatch(set = set, del = del)
    }

    /** 在 [base] 上应用一次增量 */
    fun apply(base: Map<String, String>, patch: VersionPatch): Map<String, String> {
        val out = base.toMutableMap()
        patch.del.forEach { out.remove(it) }
        patch.set.forEach { (p, v) -> out[p] = v }
        return out
    }

    /* ═════════════════════ 还原 ═════════════════════ */

    /**
     * 把扁平 map 填回模板，还原成 payload 字符串。
     *
     * [template] 是锚点那一版的完整 JSON —— 它提供结构，[map] 提供内容。
     */
    fun rebuild(template: String, map: Map<String, String>): String {
        val root = runCatching { json.parseToJsonElement(template) }.getOrNull()
            ?: JsonObject(emptyMap())

        var cur: JsonElement = root

        /* 先删：模板里有、map 里没有的路径。深的先删，避免父节点提前消失 */
        val templatePaths = flat(template).keys
        (templatePaths - map.keys)
            .sortedByDescending { it.count { c -> c == '/' } }
            .forEach { cur = edit(cur, splitPath(it), null, delete = true) }

        /* 再填 */
        map.forEach { (p, vText) ->
            val el = runCatching { json.parseToJsonElement(vText) }.getOrNull() ?: return@forEach
            cur = edit(cur, splitPath(p), el, delete = false)
        }

        return cur.toString()
    }

    private fun splitPath(path: String): List<String> =
        path.split('/').filter { it.isNotEmpty() }

    /**
     * 沿路径编辑一个节点，返回新节点。
     *
     * 数组索引超出长度时自动用空对象补齐 —— 这是假 diff 也能还原出正确结果
     * 的原因：元素前移导致的高索引写入会先把数组撑到位再填值。
     */
    private fun edit(
        node: JsonElement,
        parts: List<String>,
        value: JsonElement?,
        delete: Boolean,
    ): JsonElement {
        if (parts.isEmpty()) return if (delete) node else (value ?: node)

        val head = parts.first()
        val rest = parts.drop(1)

        return when (node) {
            is JsonObject -> {
                val map = node.toMutableMap()
                if (rest.isEmpty()) {
                    if (delete) map.remove(head) else value?.let { map[head] = it }
                } else {
                    val child = map[head] ?: JsonObject(emptyMap())
                    map[head] = edit(child, rest, value, delete)
                }
                JsonObject(map)
            }

            is JsonArray -> {
                val idx = head.toIntOrNull() ?: return node
                val list = node.toMutableList()
                while (list.size <= idx) list += JsonObject(emptyMap())
                if (rest.isEmpty()) {
                    if (delete) {
                        if (idx < list.size) list.removeAt(idx)
                    } else {
                        value?.let { list[idx] = it }
                    }
                } else {
                    list[idx] = edit(list[idx], rest, value, delete)
                }
                JsonArray(list)
            }

            else -> node
        }
    }

    /* ═════════════════════ 序列化 ═════════════════════ */

    /** 锚点：存完整扁平 map（外加模板 payload 由调用方另存） */
    fun encodeAnchor(map: Map<String, String>): String =
        JsonObject(map.mapValues { (_, v) -> literal(v) }).toString()

    fun decodeAnchor(s: String): Map<String, String> {
        val o = runCatching { json.parseToJsonElement(s) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        return o.mapValues { (_, v) -> v.toString() }
    }

    fun encodePatch(patch: VersionPatch): String = buildJsonObject {
        put("set", JsonObject(patch.set.mapValues { (_, v) -> literal(v) }))
        put("del", JsonArray(patch.del.map { JsonPrimitive(it) }))
    }.toString()

    fun decodePatch(s: String): VersionPatch {
        val o = runCatching { json.parseToJsonElement(s) as? JsonObject }.getOrNull()
            ?: return VersionPatch()
        val set = (o["set"] as? JsonObject)
            ?.mapValues { (_, v) -> v.toString() }
            ?: emptyMap()
        val del = (o["del"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            ?: emptyList()
        return VersionPatch(set = set, del = del)
    }

    /** 字面量字符串 → JsonElement。解析不了就当普通字符串，不让坏数据拖垮整条链 */
    private fun literal(text: String): JsonElement =
        runCatching { json.parseToJsonElement(text) }.getOrElse { JsonPrimitive(text) }
}