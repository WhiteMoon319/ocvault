package com.whitemoon319.ocvault.ui.text

/**
 * 句子级文本 diff。
 *
 * ── 为什么不用模型给的改动列表 ──────────────────────────────
 *
 * 第一版让模型自己输出 `notes: [{from, to, why}]`。问题在于那是**模型的自述**：
 *
 * - 它摘 `from` 时经常把上下文裁掉几个字，用户拿去原文里搜，一个字符都对不上；
 * - 它可能改了八处只列三处（输出预算有限时它自己会挑着写）；
 * - 同一个输入，这次说五处下次说三处，没有任何一致性可言。
 *
 * 一份找不准的 diff 比没有 diff 更糟：它给了「我确认过了」的错觉。
 *
 * 而客户端手上本来就有原文和改后全文。diff 是自己的字符串，本地算就是
 * 确定性的 —— 同样两份文本永远算出同一份结果，而且能给出**「其余 N 句一字未动」
 * 这种可验证的结论**。这才是用户真正想看的那句话。
 *
 * ── 为什么按句而不是按字 ────────────────────────────────────
 *
 * 4000 字逐字 LCS 是 1600 万格，光表就 64MB，为一次校对算这个不值得。
 * 按句切完通常两三百句（421² ≈ 17 万格），毫秒级，而校对改的本来就是
 * 句子层面的东西。
 */

enum class DiffKind { SAME, CHANGE }

/**
 * 一段对齐结果。
 *
 * [SAME] 时 [before] 和 [after] 内容相同；[CHANGE] 时 [before] 是原文片段、
 * [after] 是替换后的片段，两边都可以为空（纯删除 / 纯插入）。
 */
data class DiffHunk(
    val kind: DiffKind,
    val before: List<String>,
    val after: List<String>,
)

data class DiffResult(
    val hunks: List<DiffHunk>,
    /** 改动了几处（连续的删除+插入算一处） */
    val changed: Int,
    /** 一个字没动的句子数 */
    val sameSentences: Int,
) {
    val isIdentical: Boolean get() = changed == 0

    /** 改动列表，UI 直接拿去渲染 */
    val changes: List<DiffHunk> get() = hunks.filter { it.kind == DiffKind.CHANGE }
}

/**
 * 切句。
 *
 * 在句末标点**之后**断开（lookbehind），标点跟着前一句走 —— 否则「。」会
 * 单独成一句，diff 里全是噪音。
 *
 * 换行也当句末：文章的段落边界比句号更重要，跨段对齐会让改动看起来比实际大。
 */
private val SENTENCE_END = Regex("(?<=[。！？；…”」』）!?;\\n])")

/**
 * 切句，并把纯换行的碎片并回前一句。
 *
 * 不合并的话 `"甲。\n乙。"` 会切成 `["甲。", "\n", "乙。"]` —— 那个单独的 `"\n"`
 * 在 diff 里就是一个「被删掉的句子」，每个段落边界都白报一处改动。
 */
internal fun splitSentences(text: String): List<String> {
    val raw = SENTENCE_END.split(text).filter { it.isNotEmpty() }
    val out = ArrayList<String>(raw.size)
    for (s in raw) {
        val newlineOnly = s.all { it == '\n' || it == '\r' }
        if (newlineOnly && out.isNotEmpty()) {
            out[out.size - 1] = out[out.size - 1] + s
        } else {
            out.add(s)
        }
    }
    return out
}

/**
 * 两份文本对齐。
 *
 * 规模保护：[MAX_CELLS] 以上直接整篇当一处改动。宁可给出粗糙但诚实的结论，
 * 也不要为了好看的 diff 把关机时间拖成一秒 —— 一段 4000 字的长文按句切碎到
 * 上千句时，用户其实也不会逐句看。
 */
fun diffText(before: String, after: String): DiffResult {
    if (before == after) {
        val s = splitSentences(before)
        return DiffResult(listOf(DiffHunk(DiffKind.SAME, s, s)), 0, s.size)
    }

    val a = splitSentences(before)
    val b = splitSentences(after)
    val n = a.size
    val m = b.size

    if (n.toLong() * m.toLong() > MAX_CELLS) {
        return DiffResult(listOf(DiffHunk(DiffKind.CHANGE, a, b)), 1, 0)
    }

    /* 从后往前填 LCS 表：dp[i][j] = a[i..] 和 b[j..] 的最长公共子序列长度 */
    val dp = Array(n + 1) { IntArray(m + 1) }
    for (i in n - 1 downTo 0) {
        for (j in m - 1 downTo 0) {
            dp[i][j] = if (a[i] == b[j]) {
                dp[i + 1][j + 1] + 1
            } else {
                maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
    }

    val hunks = ArrayList<DiffHunk>()
    val same = ArrayList<String>()
    var del = ArrayList<String>()
    var ins = ArrayList<String>()

    fun flushSame() {
        if (same.isEmpty()) return
        hunks += DiffHunk(DiffKind.SAME, ArrayList(same), ArrayList(same))
        same.clear()
    }

    fun flushChange() {
        if (del.isEmpty() && ins.isEmpty()) return
        hunks += DiffHunk(DiffKind.CHANGE, ArrayList(del), ArrayList(ins))
        del = ArrayList()
        ins = ArrayList()
    }

    var i = 0
    var j = 0
    while (i < n && j < m) {
        when {
            a[i] == b[j] -> {
                /* 相同段开始：先把攒着的改动落盘，顺序才对 */
                flushChange()
                same += a[i]
                i++
                j++
            }
            /* 等长时优先走「删」分支，只是为了让结果稳定，没有语义 */
            dp[i + 1][j] >= dp[i][j + 1] -> {
                flushSame()
                del += a[i]
                i++
            }
            else -> {
                flushSame()
                ins += b[j]
                j++
            }
        }
    }
    while (i < n) {
        flushSame()
        del += a[i]
        i++
    }
    while (j < m) {
        flushSame()
        ins += b[j]
        j++
    }
    flushChange()
    flushSame()

    var changed = 0
    var sameCount = 0
    for (h in hunks) {
        if (h.kind == DiffKind.CHANGE) changed++ else sameCount += h.before.size
    }
    return DiffResult(hunks, changed, sameCount)
}

/**
 * LCS 表的格子上限。
 *
 * 200 万格 = 约 8MB 的 Int 数组，在手机上要几百毫秒。超过就退化成
 * 「整篇一次改动」，见 [diffText] 里的说明。
 */
private const val MAX_CELLS = 2_000_000L
