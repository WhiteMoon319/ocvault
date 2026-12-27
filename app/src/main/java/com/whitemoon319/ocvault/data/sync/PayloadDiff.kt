package com.whitemoon319.ocvault.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 行级 diff 的三种行。
 *
 * 命名沿用 GitHub / unified diff 的语义：
 *
 * - [Removed] = `-` 行（红），**本地有、服务端没有**，或本地那一版的值
 * - [Added]   = `+` 行（绿），**服务端有、本地没有**，或服务端那一版的值
 * - [Same]    = 无前缀行（灰），两边一样，只作上下文
 *
 * 一个字段被改写会产出两行：先 Removed 再 Added。这和 GitHub 看到的一模一样，
 * 不要为了「省一行」把两边塞进同一个格子 —— 那样就退回成对照表了。
 */
enum class DiffKind { Same, Removed, Added }

/** diff 里的一行。label 是字段名，value 是值 */
data class DiffRow(
    val kind: DiffKind,
    val label: String,
    val value: String,
)

/**
 * payload 差异计算（unified diff 风格）。
 *
 * ── 为什么是行级而不是两列对照 ────────────────────────────────
 *
 * 两列对照（「本地：怕火 / 服务端：怕水」）看起来整齐，但它回答不了
 * 「哪边是改过的」。行级 diff 用 `-` / `+` 直接把「原来的」和「现在的」
 * 摆成上下两行，阅读路径和读代码、读 PR 完全一致 —— 用户不需要学。
 *
 * ── 为什么只比一层，不递归 ──────────────────────────────────
 *
 * 递归会产出 `fields[3].value 从 A 变成 B` 这种路径式输出，对作者等于没说。
 * 档案的语义单位是「字段名」（弱点 / 年龄 / 背景故事），所以 `fields`
 * 数组专门按字段名对齐逐条比，其余顶层键直接比。
 *
 * ── 哪些键不比 ────────────────────────────────────────────
 *
 * id 是身份（不同就不会是同一个 item 的冲突）；createdAt / updatedAt
 * 是记账字段，改了不改变内容，摆出来只会干扰判断。
 */
object PayloadDiff {

    private val json = Json { ignoreUnknownKeys = true }

    private val SKIP = setOf("id", "createdAt", "updatedAt")

    /**
     * 键名的中文标签。没收录的直接给原名，不去猜。
     *
     * 路径式的 key（`fields/0/value`）取最后一段 —— 逐字段合并那边要显示它。
     */
    fun labelOf(key: String): String {
        /*
         * 先取最后一段再查表。
         *
         * 路径是 `/role` 这种带前导斜杠的形式（见 PayloadDelta.walk），
         * 拿完整路径去查 LABELS 一定查不到，退化成显示英文键名。
         */
        val leaf = key.substringAfterLast('/')
        return LABELS[leaf] ?: leaf
    }

    /** 键名 → 中文。没收录的键直接显示原名，不去猜 */
    private val LABELS = mapOf(
        "name" to "名字",
        "subtitle" to "定位",
        "role" to "身份",
        "colorArgb" to "主题色",
        "avatar" to "头像",
        "projectId" to "所属企划",
        "fact" to "角色认知",
        "tags" to "标签",
        "summary" to "简介",
        "title" to "标题",
        "sections" to "设定分区",
        "content" to "概述",
        "text" to "内容",
        "body" to "正文",
        "questionText" to "题面",
        "answerText" to "回答",
        "date" to "日期",
        "fromId" to "起点",
        "phases" to "关系双方、类型、阶段、起止与对白出处",
        "dialogueLinks" to "对白出处",
        "favorite" to "收藏",
        "eras" to "纪元、事件与待定区",
        "pendingEvents" to "待定事件",
        "dayOrders" to "同日顺序",
        "dateRevisions" to "改期记录",
        "scenes" to "场景与讲述顺序",
        "fromAddress" to "起点对终点的称谓",
        "toAddress" to "终点对起点的称谓",
        "startEventId" to "起于事件",
        "endEventId" to "终于事件",
        "toId" to "终点",
        "direction" to "方向",
        "relationTypeBooks" to "关系类型、样式与默认图筛选",
        "relationGraphViews" to "关系图视图",
        "relationGraphViewSets" to "命名关系图视图",
        "typeFilter" to "类型筛选",
        "worldId" to "世界筛选",
        "atStamp" to "时刻筛选",
        "graphPos" to "节点位置",
        "type" to "类型",
        "fromView" to "他怎么看对方",
        "toView" to "对方怎么看他",
        "note" to "备注",
        "category" to "分类",
        "entryText" to "条目",
    )

    /**
     * 完整 diff。[localPayload] 是本地那份（对应 `-` 行），
     * [serverPayload] 是服务端那份（对应 `+` 行）。
     */
    fun diff(localPayload: String, serverPayload: String): List<DiffRow> {
        val a = parse(localPayload)
        val b = parse(serverPayload)

        /*
         * 解析不了就不能返回空列表。
         *
         * 空列表在界面上等于「两版一模一样」—— 用户会以为选哪个都行，随手点一个，
         * 而实际上有一份数据是坏的。宁可给一行明话。
         */
        if (a == null || b == null) {
            return listOf(
                DiffRow(
                    DiffKind.Removed,
                    "数据读不出来",
                    if (a == null) "本地这一份无法解析" else "服务端那一份无法解析",
                )
            )
        }
        val out = mutableListOf<DiffRow>()

        /* 顶层字段。fields 跳过，下面单独处理 */
        val keys = ((a.keys + b.keys) - SKIP - "fields" - "sections").sorted()
        keys.forEach { k ->
            val label = LABELS[k] ?: k
            val ha = a.containsKey(k)
            val hb = b.containsKey(k)
            val va = render(k, a[k])
            val vb = render(k, b[k])
            when {
                !hb -> out += DiffRow(DiffKind.Removed, label, va)
                !ha -> out += DiffRow(DiffKind.Added, label, vb)
                va != vb -> {
                    out += DiffRow(DiffKind.Removed, label, va)
                    out += DiffRow(DiffKind.Added, label, vb)
                }
                else -> out += DiffRow(DiffKind.Same, label, va)
            }
        }

        /* Oc.fields：按字段名对齐，一条一条比 */
        val fa = a["fields"] as? JsonArray
        val fb = b["fields"] as? JsonArray
        if (fa != null || fb != null) out += diffFields(fa, fb)
        val left = a["sections"] as? JsonArray
        val right = b["sections"] as? JsonArray
        if (left != null || right != null) out += diffFields(left, right, sections = true)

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
    private fun render(key: String, el: JsonElement?): String {
        if (key == "data" && el is JsonPrimitive && el.isString) return "附件 · " + el.content.length
        if (key == "image" && el is JsonPrimitive && el.isString) return "图片 · " + el.content.length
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

    private fun diffFields(a: JsonArray?, b: JsonArray?, sections: Boolean = false): List<DiffRow> {
        /** 保持原顺序，而不是排序 —— 字段顺序是作者自己排的，有语义 */
        fun ordered(arr: JsonArray?): List<Pair<String, String>> {
            val list = mutableListOf<Pair<String, String>>()
            arr?.forEachIndexed { index, el ->
                val o = el as? JsonObject ?: return@forEachIndexed
                val n = (o[if (sections) "title" else "name"] as? JsonPrimitive)?.contentOrNull ?: return@forEachIndexed
                val v = (o[if (sections) "body" else "value"] as? JsonPrimitive)?.contentOrNull ?: ""
                list += (if (sections) "分区 ${index + 1} · $n" else n) to v
            }
            return list
        }

        val la = ordered(a)
        val lb = ordered(b)
        val ma = la.toMap()
        val mb = lb.toMap()
        val names = (la.map { it.first } + lb.map { it.first }).distinct()

        val out = mutableListOf<DiffRow>()
        names.forEach { n ->
            val x = ma[n]
            val y = mb[n]
            when {
                y == null -> out += DiffRow(DiffKind.Removed, n, x.orEmpty())
                x == null -> out += DiffRow(DiffKind.Added, n, y)
                x != y -> {
                    out += DiffRow(DiffKind.Removed, n, x)
                    out += DiffRow(DiffKind.Added, n, y)
                }
                else -> out += DiffRow(DiffKind.Same, n, x)
            }
        }
        return out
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

    /** 只算「真的改了」的行数，用来决定要不要折叠上下文 */
    fun changedCount(rows: List<DiffRow>): Int = rows.count { it.kind != DiffKind.Same }
}
