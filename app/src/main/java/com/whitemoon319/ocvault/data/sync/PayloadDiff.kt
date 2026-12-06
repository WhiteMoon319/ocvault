package com.whitemoon319.ocvault.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 一行差异。
 *
 * 三列而不是两列：字段名、本地值、服务端值。用户看冲突时脑子里在做的事
 * 就是「这两份哪儿不一样」，直接把这个答案摆出来，比让他自己读两段 JSON 强。
 */
data class DiffLine(
    val label: String,
    val local: String,
    val server: String,
)

/**
 * payload 差异计算。
 *
 * ── 为什么只比一层，不递归 ──────────────────────────────────
 *
 * 递归 diff 会产出「fields[3].value 从 A 变成 B」这种路径式输出，对作者来说
 * 等于没解释。档案的语义单位是「字段名」（弱点 / 年龄 / 背景），所以
 * `fields` 数组专门按字段名对齐逐条比，其余顶层键直接比。
 *
 * 再深的嵌套（比如 tags 数组里换了一项）就整段显示 —— 这种情况极少，
 * 而且「标签从 [a,b] 变成 [a,c]」本来也够清楚。
 *
 * ── 哪些键不比 ────────────────────────────────────────────
 *
 * id 是身份，两份必然相同（不同就不会是同一个 item 的冲突）。
 * createdAt / updatedAt 是记账字段，改了不改变内容，列出来只会干扰判断。
 */
object PayloadDiff {

    private val json = Json { ignoreUnknownKeys = true }

    private val SKIP = setOf("id", "createdAt", "updatedAt")

    /** 键名 → 中文。没收录的键直接显示原名，不去猜 */
    private val LABELS = mapOf(
        "name" to "名字",
        "subtitle" to "定位",
        "role" to "身份",
        "colorArgb" to "主题色",
        "avatar" to "头像",
        "projectId" to "所属企划",
        "tags" to "标签",
        "summary" to "简介",
        "title" to "标题",
        "text" to "内容",
        "body" to "正文",
        "questionText" to "题面",
        "answerText" to "回答",
        "date" to "日期",
        "fromId" to "起点",
        "toId" to "终点",
        "type" to "类型",
        "fromView" to "他怎么看对方",
        "toView" to "对方怎么看他",
        "note" to "备注",
        "category" to "分类",
        "entryText" to "条目",
    )

    fun diff(localPayload: String, serverPayload: String): List<DiffLine> {
        val a = parse(localPayload) ?: return emptyList()
        val b = parse(serverPayload) ?: return emptyList()
        val out = mutableListOf<DiffLine>()

        /* 顶层字段。fields 跳过，下面单独处理 */
        val keys = ((a.keys + b.keys) - SKIP - "fields").toList().sorted()
        keys.forEach { k ->
            val va = render(k, a[k])
            val vb = render(k, b[k])
            if (va != vb) out += DiffLine(LABELS[k] ?: k, va, vb)
        }

        /* Oc.fields：按字段名对齐，一条一条比 */
        val fa = a["fields"] as? JsonArray
        val fb = b["fields"] as? JsonArray
        if (fa != null || fb != null) out += diffFields(fa, fb)

        return out
    }

    private fun parse(s: String): JsonObject? =
        runCatching { json.parseToJsonElement(s) as? JsonObject }.getOrNull()

    /**
     * 值 → 可读文本。
     *
     * 字符串取原文；数组/对象转 JSON 再截断 —— 长文本在 diff 行里显示
     * 三行就够判断了，再多会把「到底改了什么」淹掉。
     *
     * [key] 只用于一处特判：主题色在 JSON 里是 ARGB 整数，直接摆一串
     * 十进制数字（4282132824）没人看得懂，转成 #AARRGGBB。
     */
    private fun render(key: String, el: kotlinx.serialization.json.JsonElement?): String {
        if (el == null) return "（没有）"
        if (el is JsonPrimitive) {
            if (el.isString) return el.content.ifBlank { "（空）" }
            val c = el.contentOrNull ?: return el.toString()
            if (key == "colorArgb") {
                val n = c.toLongOrNull()
                if (n != null) return "#" + java.lang.String.format("%08X", n)
            }
            return c
        }
        val s = el.toString()
        return if (s.length > 120) s.take(120) + "…" else s
    }

    private fun diffFields(a: JsonArray?, b: JsonArray?): List<DiffLine> {
        fun toMap(arr: JsonArray?): Map<String, String> = buildMap {
            arr?.forEach { el ->
                val o = el as? JsonObject ?: return@forEach
                val n = (o["name"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                val v = (o["value"] as? JsonPrimitive)?.contentOrNull ?: ""
                put(n, v)
            }
        }
        val ma = toMap(a)
        val mb = toMap(b)
        return (ma.keys + mb.keys).mapNotNull { n ->
            val x = ma[n]
            val y = mb[n]
            if (x == y) {
                null
            } else {
                DiffLine(
                    label = n,
                    local = x ?: "（没有这一项）",
                    server = y ?: "（没有这一项）",
                )
            }
        }
    }

    /**
     * 从 payload 里取一个可读标题，用于列表里认人。
     *
     * 依次试 name / title / text / questionText —— 不同 kind 的主字段不一样，
     * 但「叫得上名字」这个需求是一样的。
     */
    fun displayName(payload: String): String {
        val o = parse(payload) ?: return "（无法解析）"
        for (k in listOf("name", "title", "text", "questionText")) {
            val v = (o[k] as? JsonPrimitive)?.contentOrNull
            if (!v.isNullOrBlank()) return v
        }
        return "未命名"
    }
}