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

        /* 先把数组索引对齐 —— 见 normalizeArrays 的说明 */
        // A historical anchor may predate an entire list. Numeric keys in ordinary
        // maps are valid, so infer array shape only for known collection fields.
        val shaped = if (root is JsonObject) {
            val missing = listOf("sections", "phases", "types", "dialogueLinks", "eras", "events", "pendingEvents").filter { field ->
                field !in root && map.keys.any { it.startsWith("/$field/") }
            }
            val fields = root.toMutableMap()
            for (key in missing) fields[key] = JsonArray(emptyList())
            // Project ids are map keys (even when numeric); only the value is a list.
            val books = (root["relationTypeBooks"] as? JsonObject).orEmpty().toMutableMap()
            for (path in map.keys) {
                if (!path.startsWith("/relationTypeBooks/")) continue
                val parts = splitPath(path)
                if (parts.size >= 4 && parts[2].toIntOrNull() != null) {
                    books.putIfAbsent(parts[1], JsonArray(emptyList()))
                }
            }
            if (books.isNotEmpty()) fields["relationTypeBooks"] = JsonObject(books)
            JsonObject(fields)
        } else root
        val aligned = normalizeArrays(shaped, map)

        var cur: JsonElement = aligned.template

        /* 先删：模板里有、map 里没有的路径。深的先删，避免父节点提前消失 */
        val templatePaths = flat(aligned.template.toString()).keys
        (templatePaths - aligned.map.keys)
            .sortedByDescending { it.count { c -> c == '/' } }
            .forEach { cur = edit(cur, splitPath(it), null, delete = true) }

        /* 再填 */
        aligned.map.forEach { (p, vText) ->
            val el = runCatching { json.parseToJsonElement(vText) }.getOrNull() ?: return@forEach
            cur = edit(cur, splitPath(p), el, delete = false)
        }

        /*
         * 最后塌陷空容器。
         *
         * ── 这修的是「清空之后还是显示旧值」的第二种形态 ──────────────
         *
         * 删除阶段只删**叶子**路径（`/birth/eraId`、`/birth/year`…）。
         * 而 `birth` 是一个对象，它的叶子被删光之后，节点本身还在，变成 `{}`：
         *
         *     模板 {"birth":{"eraId":"e1","year":618}}  目标 {"birth":null}
         *     还原出来 {"birth":{}}   ← 反序列化成 Stamp(0,0,0)，不是 null
         *
         * 于是「把生日清掉」在回滚历史之后会变成「生日是公元 0 年」——
         * 界面上看就是删不掉。和数组尾部那个空壳是同一类问题：结构节点
         * 没有跟着叶子一起消失。
         *
         * 判据很窄：**模板里非空、还原后为空**才删。本来就空的对象不动。
         */
        // An explicit {} is a value, not a leftover path (duration: {} means ongoing).
        val explicitEmpty = aligned.map.filterValues { it == "{}" }.keys
        return collapse(root, cur, "", explicitEmpty).toString()
    }

    /*
     * 只认**对象**变空。
     *
     * 曾经这里同时把空数组算进来，于是 `{"fields":[a]}` → `{"fields":[]}`
     * 会被判成「模板非空、还原后为空」，连 `fields` 这个键一起删掉 ——
     * 还原出来是 `{}`，字段列表莫名其妙消失了。
     *
     * 两者语义不同：
     *   · 对象塌成 `{}` 是错的：`{"birth":{}}` 会反序列化成 Stamp(0,0,0)，
     *     于是「清掉生日」变成「生日是公元 0 年」；
     *   · 数组变成 `[]` 是对的：空列表就是「一个都没有」。
     */
    private fun isEmptyObject(el: JsonElement): Boolean = el is JsonObject && el.isEmpty()

    private fun isNonEmptyObject(el: JsonElement): Boolean = el is JsonObject && el.isNotEmpty()

    /** 模板里非空、还原后变空的容器节点，从结果里去掉（见 rebuild 末尾的说明） */
    private fun collapse(tpl: JsonElement, cur: JsonElement, path: String, explicitEmpty: Set<String>): JsonElement {
        if (tpl is JsonObject && cur is JsonObject) {
            val out = LinkedHashMap<String, JsonElement>(cur.size)
            cur.forEach { (k, v) ->
                val t = tpl[k]
                val child = "$path/$k"
                val next = if (t != null) collapse(t, v, child, explicitEmpty) else v
                if (t != null && isNonEmptyObject(t) && isEmptyObject(next) && child !in explicitEmpty) return@forEach
                out[k] = next
            }
            return JsonObject(out)
        }
        if (tpl is JsonArray && cur is JsonArray) {
            return JsonArray(
                cur.mapIndexed { i, v -> tpl.getOrNull(i)?.let { collapse(it, v, "$path/$i", explicitEmpty) } ?: v }
            )
        }
        return cur
    }

    /* ═════════════════════ 数组索引对齐 ═════════════════════ */

    private data class Aligned(val template: JsonElement, val map: Map<String, String>)

    /**
     * 把数组索引压成 0..n-1，并把模板里那个数组裁成同样长度。
     *
     * ── 这修的是一个真 bug ────────────────────────────────────
     *
     * 数组删掉中间一项后，扁平 map 的索引会整体前移；而 [rebuild] 的删除阶段是按
     * 「模板有、map 没有」的路径逐个删 key —— 删数组元素内部的 key **不会让数组变短**，
     * 于是尾部留下一个空壳：
     *
     *     模板 {"fields":[a,b,c]}  目标 {"fields":[a,c]}
     *     旧实现还原出来是 {"fields":[a,c,{}]}   ← 多一个空字段
     *
     * 这个空壳一旦被再保存一次就会写进 payload，成为永久脏数据。界面上表现为
     * 「回滚历史之后凭空多了一个空白字段」，而且删不掉（它是数组元素，不是字段值）。
     *
     * 所以在删之前先把索引重映射成连续的、把模板数组裁成同样长度。之后删除阶段
     * 只会处理对象里的 key，不再碰数组结构。
     *
     * 深的重映射先做：外层数组的索引一变，内层的路径前缀就跟着变了。
     */
    private fun normalizeArrays(template: JsonElement, map: Map<String, String>): Aligned {
        val arrays = mutableListOf<String>()
        collectArrays(template, "", arrays)
        if (arrays.isEmpty()) return Aligned(template, map)

        var tpl = template
        var m = map

        arrays.sortedByDescending { it.count { c -> c == '/' } }.forEach { p ->
            val prefix = "$p/"
            val idxs = m.keys.mapNotNull { k ->
                if (!k.startsWith(prefix)) return@mapNotNull null
                k.removePrefix(prefix).substringBefore('/').toIntOrNull()
            }.distinct().sorted()

            /* 空数组：不处理。它由 map 里那条 "[]" 标记维持 */
            if (idxs.isEmpty()) return@forEach

            val remap = idxs.withIndex().associate { (newI, oldI) -> oldI to newI }
            val identity = remap.all { (k, v) -> k == v }
            if (identity && currentArrayLen(tpl, splitPath(p)) == idxs.size) return@forEach

            val renamed = LinkedHashMap<String, String>(m.size)
            m.forEach { (k, v) ->
                if (!k.startsWith(prefix)) {
                    renamed[k] = v
                } else {
                    val rest = k.removePrefix(prefix)
                    val head = rest.substringBefore('/')
                    val tail = rest.removePrefix(head)
                    val newI = head.toIntOrNull()?.let { remap[it] }
                    if (newI == null) renamed[k] = v
                    else renamed["$prefix$newI$tail"] = v
                }
            }
            m = renamed
            tpl = resizeArray(tpl, splitPath(p), idxs.size)
        }
        return Aligned(tpl, m)
    }

    /** 模板里所有数组节点的路径（JSON Pointer 风格） */
    private fun collectArrays(el: JsonElement, path: String, out: MutableList<String>) {
        when (el) {
            is JsonObject -> el.forEach { (k, v) -> collectArrays(v, "$path/$k", out) }
            is JsonArray -> {
                if (path.isNotEmpty()) out += path
                el.forEachIndexed { i, v -> collectArrays(v, "$path/$i", out) }
            }
            else -> Unit
        }
    }

    private fun currentArrayLen(root: JsonElement, parts: List<String>): Int {
        var node: JsonElement = root
        for (p in parts) {
            node = when (node) {
                is JsonObject -> node[p] ?: return 0
                is JsonArray -> node.getOrNull(p.toIntOrNull() ?: return 0) ?: return 0
                else -> return 0
            }
        }
        return (node as? JsonArray)?.size ?: 0
    }

    /** 把路径 [parts] 上的数组裁/补成 [n] 个元素 */
    private fun resizeArray(node: JsonElement, parts: List<String>, n: Int): JsonElement {
        if (parts.isEmpty()) {
            if (node !is JsonArray) return node
            val list = node.toMutableList()
            while (list.size < n) list += JsonObject(emptyMap())
            return JsonArray(list.take(n))
        }
        val head = parts.first()
        val rest = parts.drop(1)
        return when (node) {
            is JsonObject -> {
                val map = node.toMutableMap()
                map[head]?.let { map[head] = resizeArray(it, rest, n) }
                JsonObject(map)
            }
            is JsonArray -> {
                val idx = head.toIntOrNull() ?: return node
                if (idx !in node.indices) return node
                val list = node.toMutableList()
                list[idx] = resizeArray(list[idx], rest, n)
                JsonArray(list)
            }
            else -> node
        }
    }

    private fun splitPath(path: String): List<String> =
        path.split('/').filter { it.isNotEmpty() }

    // A template can predate the very first revision, partition or inner group. Declare
    // only these schema paths. A numeric character ID in an overrides map is still a key.
    private val timelineList = Regex(
        "/dateRevisions|/dateRevisions/[0-9]+/references|" +
            "/(?:dayOrders|dateRevisions/[0-9]+/removedOrders)(?:/[0-9]+/groups(?:/[0-9]+)?)?"
    )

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
        path: String? = "",
    ): JsonElement {
        if (parts.isEmpty()) return if (delete) node else (value ?: node)

        val head = parts.first()
        val rest = parts.drop(1)

        // Array growth in resizeArray seeds {} placeholders even for groups of IDs.
        if (path != null && !delete && isEmptyObject(node) && timelineList.matches(path)) {
            return edit(JsonArray(emptyList()), parts, value, false, path)
        }
        val childPath = when {
            path == null || path.isEmpty() && head != "dayOrders" && head != "dateRevisions" -> null
            else -> "$path/$head"
        }
        return when (node) {
            is JsonObject -> {
                val map = node.toMutableMap()
                if (rest.isEmpty()) {
                    if (delete) map.remove(head) else value?.let { map[head] = it }
                } else {
                    val child = map[head] ?: JsonObject(emptyMap())
                    map[head] = edit(child, rest, value, delete, childPath)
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
                    list[idx] = edit(list[idx], rest, value, delete, childPath)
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
