package com.whitemoon319.ocvault.ui.text

/*
 * 从正文里认章节标题。
 *
 * ── 为什么是「认」而不是「存」 ──────────────────────────────
 *
 * 正文是纯文本，没有「这一行是标题」的元信息。做目录有两条路：让作者手动
 * 标一遍（多一步操作，绝大多数人不会标），或者按约定猜。
 *
 * 猜的代价是可能漏、可能多，但它的好处是**写了就有**：作者本来就在每章
 * 开头写「第三章」，那已经够了。
 */

data class OutlineItem(
    /** 这一行在正文里的起始偏移，用来把光标跳过去 */
    val offset: Int,
    val text: String,
)

/**
 * Markdown 的 `# 标题`：写博客的人习惯这个
 *
 * `　` 是全角空格 —— Java 的 `\s` 不含它，而中文排版的首行缩进恰恰就是
 * 两个全角空格。不显式算上，「　　第一章」这种最常见的写法会全部漏掉。
 */
private val MARKDOWN_HEADING = Regex("^[\\s　]*#{1,6}\\s+\\S")

/*
 * 中文小说的章回。
 *
 * 只认行首 —— 「他翻到第三章」这种句子里的不算。数字支持阿拉伯和中文两种，
 * 「两」也带上：有人写「第二回」也有人写「第两回」（少见但存在）。
 */
private val CN_CHAPTER = Regex("^[\\s　]*第[0-9一二三四五六七八九十百千零〇两]+[章节回卷篇章]")

/** 目录最多列这么多条：再多也翻不过来，还会把弹窗撑爆 */
private const val MAX_ITEMS = 300

fun outlineOf(body: String): List<OutlineItem> {
    val out = ArrayList<OutlineItem>()
    var offset = 0
    for (line in body.lineSequence()) {
        if (out.size >= MAX_ITEMS) break
        val trimmed = line.trim()
        if (trimmed.isNotEmpty() &&
            (MARKDOWN_HEADING.containsMatchIn(line) || CN_CHAPTER.containsMatchIn(line))
        ) {
            out.add(OutlineItem(offset, trimmed.trimStart('#', ' ').trim()))
        }
        /*
         * lineSequence 把换行去掉了，这里 +1 还原。
         * CRLF 会差一位 —— 只影响光标落在哪一列，不影响跳到哪一行，不值得为它
         * 多扫一遍正文。
         */
        offset += line.length
        if (body.startsWith("\r\n", offset)) offset += 2 else offset++
    }
    return out
}