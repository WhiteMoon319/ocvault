package com.whitemoon319.ocvault.data.sync

import com.whitemoon319.ocvault.data.model.Kind
import kotlinx.serialization.json.Json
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
 * 所以这里只让**顶层标量字段**逐项选（name / subtitle / role / 简介……），
 * 数组（fields / tags / linkedOcIds）整体二选一。宁可少给一点自由，
 * 也不要在用户不知情的情况下把字段错位合并。
 */
object ConflictMerge {
    // 认知正文、来源摘要和时间区间必须整体选择。
    fun allowsFieldMerge(kind: String): Boolean =
        kind != Kind.Knowledge.wire && kind != Kind.RoleplaySession.wire && kind != Kind.RoleplayTurn.wire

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

    /**
     * 列出可逐项选择的差异。
     *
     * 两边一样的路径不返回 —— 那些没有选择的意义。
     */
    fun choices(local: String, server: String): List<FieldChoice> {
        val lf = PayloadDelta.flat(local)
        val sf = PayloadDelta.flat(server)

        return (lf.keys + sf.keys)
            .distinct()
            .filter { !hasArrayIndex(it) }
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

        for (k in useLocal) {
            if (hasArrayIndex(k)) continue
            val v = lf[k]
            if (v != null) {
                merged[k] = v
            } else {
                /* 本地没有这个路径：选择「用本地」等于删掉它 */
                merged.remove(k)
            }
        }
        return PayloadDelta.rebuild(server, merged)
    }
}
