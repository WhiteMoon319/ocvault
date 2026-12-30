package com.whitemoon319.ocvault.ui.article

import com.whitemoon319.ocvault.data.model.Article

/*
 * txt / docx —— 作者真正能交出去的两个格式。
 *
 * ── 为什么 Markdown 不够 ────────────────────────────────────
 *
 * md 是给「发布」用的（自己的博客、GitHub）。但小说作者的日常是：发给朋友
 * 看、贴进投稿系统、丢进微信群。三个场景里 Markdown 的 `#`、`**`、`>` 都
 * 只会碍事 —— 他要的是打开就是排好版的稿子。
 *
 * 所以这里补两个出口：纯文本（最通用）和 docx（能交稿）。
 */

/**
 * 按「作品 → 文章」排出导出顺序。
 *
 * 不传卷表进来：导出是一次性文件，作者关心的是内容齐全、顺序可读；
 * 卷的顺序在 App 里由 `Project.volumes` 管，这个文件按卷名排就够。
 */
internal fun orderedForExport(articles: List<Article>): List<Pair<String, List<Article>>> =
    articles
        .groupBy { it.book.trim() }
        .map { it.key to it.value }

/** 纯文本：标题加正文，别的都不要 */
internal fun textOf(a: Article): String = buildString {
    val t = a.title.trim()
    if (t.isNotEmpty()) append(t).append("\n\n")
    append(a.body.trim()).append("\n")
}

internal fun textOfAll(articles: List<Article>): String = buildString {
    orderedForExport(articles).forEach { (book, list) ->
        if (book.isNotEmpty()) append("\n").append(book).append("\n\n")
        list.forEach { a ->
            append(textOf(a))
            append("\n")
        }
    }
}

/* ───────────────────────── docx ───────────────────────── */

/**
 * 生成一个最小的 .docx。
 *
 * ── 为什么不引库 ────────────────────────────────────────────
 *
 * docx4j / POI 都是几 MB 的依赖，而这件事本身只是：打一个 zip，里面放
 * 四五个 XML。我们要的也只有「标题分级 + 首行缩进 + 正文」这一件事，
 * 不值得为它让 APK 胖一圈。
 *
 * ── 段落怎么分 ──────────────────────────────────────────────
 *
 * 正文是纯文本，作者用换行分段，所以按 `\n` 切开、一行一个 `<w:p>`。
 * 保留空段。分页符写成 Word 的分页元素，不能直接放入 XML 文本。
 */
internal fun docxOfAll(articles: List<Article>): ByteArray {
    val body = StringBuilder()

    fun run(text: String) {
        body.append("<w:r><w:t xml:space=\"preserve\">")
        body.append(xmlEsc(text))
        body.append("</w:t></w:r>")
    }

    fun para(text: String, style: String? = null, firstLineIndent: Boolean = false) {
        body.append("<w:p>")
        if (style != null || firstLineIndent) {
            body.append("<w:pPr>")
            if (style != null) body.append("<w:pStyle w:val=\"").append(style).append("\"/>")
            /* 480 twips ≈ 小四号下两个汉字的宽度 */
            if (firstLineIndent) body.append("<w:ind w:firstLine=\"480\"/>")
            body.append("</w:pPr>")
        }
        text.split('\u000C').forEachIndexed { index, part ->
            if (index > 0) body.append("<w:r><w:br w:type=\"page\"/></w:r>")
            run(part)
        }
        body.append("</w:p>")
    }

    orderedForExport(articles).forEach { (book, list) ->
        if (book.isNotEmpty()) para(book, style = "Heading1")
        list.forEach { a ->
            para(a.title.trim().ifBlank { "未命名" }, style = "Heading2")
            a.body.lineSequence().forEach { line -> para(line, firstLineIndent = true) }
        }
    }

    val document = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
        "<w:body>" + body +
        "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
        "<w:pgMar w:top=\"1440\" w:right=\"1800\" w:bottom=\"1440\" w:left=\"1800\"/>" +
        "</w:sectPr></w:body></w:document>"

    val out = java.io.ByteArrayOutputStream()
    java.util.zip.ZipOutputStream(out).use { zip ->
        fun entry(name: String, content: String) {
            zip.putNextEntry(java.util.zip.ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        entry("[Content_Types].xml", DOCX_CONTENT_TYPES)
        entry("_rels/.rels", DOCX_RELS)
        entry("word/_rels/document.xml.rels", DOCX_DOC_RELS)
        entry("word/document.xml", document)
        entry("word/styles.xml", DOCX_STYLES)
    }
    return out.toByteArray()
}

private fun xmlEsc(s: String): String = buildString(s.length) {
    var i = 0
    while (i < s.length) {
        val cp = Character.codePointAt(s, i)
        i += Character.charCount(cp)
        if (cp == 9 || cp == 10 || cp == 13 || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF)
            appendCodePoint(cp) else append('\uFFFD')
    }
}
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private val DOCX_CONTENT_TYPES =
    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
        "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
        "</Types>"

private val DOCX_RELS =
    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
        "</Relationships>"

private val DOCX_DOC_RELS =
    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
        "</Relationships>"

private val DOCX_STYLES =
    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
        "<w:docDefaults><w:rPrDefault><w:rPr><w:sz w:val=\"24\"/><w:szCs w:val=\"24\"/></w:rPr></w:rPrDefault></w:docDefaults>" +
        "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\">" +
        "<w:name w:val=\"Normal\"/></w:style>" +
        "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\">" +
        "<w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/>" +
        "<w:pPr><w:spacing w:before=\"240\" w:after=\"240\"/><w:outlineLvl w:val=\"0\"/></w:pPr>" +
        "<w:rPr><w:b/><w:sz w:val=\"36\"/></w:rPr></w:style>" +
        "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\">" +
        "<w:name w:val=\"heading 2\"/><w:basedOn w:val=\"Normal\"/>" +
        "<w:pPr><w:spacing w:before=\"200\" w:after=\"120\"/></w:pPr>" +
        "<w:rPr><w:b/><w:sz w:val=\"30\"/></w:rPr></w:style>" +
        "</w:styles>"

/**
 * 写任意字节到「下载/尺素寸心」。
 *
 * 和 Markdown 走同一套 MediaStore 流程，只是 body 换成 ByteArray ——
 * docx 是二进制，不能当字符串写。
 */
internal fun saveBytes(
    ctx: android.content.Context,
    name: String,
    mime: String,
    bytes: ByteArray,
): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
    val resolver = ctx.contentResolver
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
        put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/尺素寸心")
        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(
        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
    ) }.getOrNull() ?: return false
    val ok = runCatching {
        check(resolver.openOutputStream(uri)?.use { it.write(bytes); true } == true)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            values.clear()
            values.put("is_pending", 0)
            check(resolver.update(uri, values, null, null) > 0)
        }
    }.isSuccess
    if (!ok) runCatching { resolver.delete(uri, null, null) }
    return ok
}