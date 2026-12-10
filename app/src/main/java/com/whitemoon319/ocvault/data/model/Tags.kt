package com.whitemoon319.ocvault.data.model

/*
 * 正文里的 #标签。
 *
 * ── 为什么不当场写进 Article.tags ──────────────────────────
 *
 * 写进去就删不掉了：用户在正文里删掉「#唐」,标签还在库里,而且下次保存
 * 分不清哪些是手动加的、哪些是从正文扫出来的 —— 除非再加一个字段记
 * 「哪些是手动的」。
 *
 * 所以这里走「派生」：正文是唯一真相，`Article.tags` 只存手动加的。
 * 显示 / 筛选 / 搜索时取并集。删字即删标签，不需要额外的同步逻辑。
 *
 * 代价是正文里的标签不能在对话框里删（只能回正文改），UI 上要标出来。
 */

/**
 * 正文里的标签。
 *
 * 规则（每一条都是为了把 `#` 的其它用途挡掉）：
 *
 * - **前面不能紧跟字母/数字**：`abc#tag`、`RGB#fff` 不是标签
 * - **前面不能是 `#`**：Markdown 的 `## 小标题` 不是标签
 * - **前面不能是 `/`**：`http://x.com/#frag` 不是标签
 * - **前面不能是 `&`**：`&#39;` 是 HTML 实体
 * - **`#` 后面紧跟非空白**：Markdown 的 `# 标题` 有空格，不算
 * - 最多 20 个字符，遇到空白和中文标点就停
 *
 * 用 ASCII 的 `\w`（而不是 Unicode）：中文前面跟 `#` 是正常用法
 * （「他说#唐」），不该被排除。
 */
private val INLINE_TAG = Regex("(?<![\\w#/&])#([^\\s#,，。、；：！？\"'“”‘’（）()\\[\\]【】]{1,20})")

fun inlineTagsOf(body: String): List<String> =
    INLINE_TAG.findAll(body)
        .map { it.groupValues[1].trim() }
        /* 纯数字是编号（#1 / #2），不是标签 */
        .filter { it.isNotEmpty() && it.any { c -> !c.isDigit() } }
        .distinct()
        .toList()

/**
 * 全部标签 = 手动加的 + 正文里写的。
 *
 * 顺序上手动在前：那是作者显式点在对话框里的，比顺手敲的更应该靠前。
 */
val Article.allTags: List<String>
    get() = (tags + inlineTagsOf(body)).distinct()