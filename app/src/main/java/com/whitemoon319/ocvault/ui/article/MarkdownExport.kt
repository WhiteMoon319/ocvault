package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Oc

/*
 * 文章的 Markdown 导出：单篇（markdownOf）、整部（markdownOfAll）、
 * 写进「下载/尺素寸心」（saveMarkdown）、文件名清洗（safeName）。
 *
 * ── 为什么放在一处 ──────────────────────────────────────────
 *
 * 这四件事原本在 ArticleScreen 和 ArticleEditScreen 里各有一份（约 90 行完全一样）。
 * 那是加导出功能时图省事复制过去的：改一处修 bug，另一处会静默留在旧行为上，
 * 而且两份的差异只会在「某一个入口导出的文件不对」时才被发现。
 *
 * 现在列表页和编辑页都调这里，行为只有一个来源。
 */

/* ───────────────────────── 导出 ───────────────────────── */

/**
 * 写成 .md 放进「下载/尺素寸心」。
 *
 * 走 MediaStore 的 `RELATIVE_PATH` + `IS_PENDING`，和关系图导出 PNG 同一套路，
 * 不需要任何存储权限。代价是 Android 10 以下没这两个字段 —— 那里返回 false，
 * 上层提示一句。为两代老系统给所有新系统用户加一个授权框，不划算。
 */
internal fun saveMarkdown(ctx: android.content.Context, name: String, text: String): Boolean =
    saveBytes(ctx, name, "text/markdown", text.toByteArray(Charsets.UTF_8))

internal fun safeName(s: String, fallback: String): String {
    val t = s.replace(Regex("[\\\\/:*?\"<>|\r\n\t]"), "_").trim().take(40)
    return t.ifBlank { fallback }
}

internal fun markdownOf(a: Article, ocs: List<Oc>): String {
    val sb = StringBuilder()
    sb.append("# ").append(a.title.ifBlank { "未命名" }).append("\n\n")
    sb.append(a.body.trim()).append("\n\n")
    sb.append("---\n\n")
    val names = a.linkedOcIds.mapNotNull { id -> ocs.firstOrNull { it.id == id }?.name }
        .filter { it.isNotBlank() }
    sb.append("分类：").append(a.category.ifBlank { "—" })
        .append(" · ").append(a.wordCount).append(" 字")
    if (names.isNotEmpty()) sb.append(" · 涉及：").append(names.joinToString("、"))
    sb.append("\n")
    return sb.toString()
}

/**
 * 整部导出：按「作品」分一级标题，每篇二级。这是 novelWriter 的
 * Build Manuscript —— 把散着的文件拼成一份可以发给别人看的东西。
 */
internal fun markdownOfAll(articles: List<Article>): String {
    val sb = StringBuilder()
    sb.append("# 尺素寸心 · 文章合集\n\n")
    val groups = orderedForExport(articles)
    groups.forEach { (book, list) ->
        sb.append("\n# ").append(book.ifBlank { "未归类" }).append("\n")
        list.forEach { a ->
            sb.append("\n## ").append(a.title.ifBlank { "未命名" }).append("\n\n")
            sb.append(a.body.trim()).append("\n")
        }
    }
    return sb.toString()
}

/** 把一个元素从 from 挪到 to，其余保持相对顺序 */
internal fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to) return this
    val out = toMutableList()
    out.add(to, out.removeAt(from))
    return out
}
