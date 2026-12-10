package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [inlineTagsOf] 的回归测试。
 *
 * 这个函数只有一个风险：**误伤**。正文里的 `#` 有四五种正当用途，规则松一点
 * 就会把 Markdown 标题、颜色值、URL 锚点、HTML 实体全认成标签。
 *
 * 所以反例比正例多 —— 正例只有「写得像标签的」，反例是「看着像但其实不是」。
 */
class InlineTagsTest {

    @Test
    fun plain_tag() {
        assertEquals(listOf("唐"), inlineTagsOf("这篇讲的是 #唐 的事"))
    }

    @Test
    fun tag_at_line_start() {
        assertEquals(listOf("权谋"), inlineTagsOf("#权谋\n正文在这里"))
    }

    @Test
    fun tag_right_after_chinese() {
        /* 中文后面直接跟 # 是正常用法，不该被「前面不能是字母」那条误伤 */
        assertEquals(listOf("唐"), inlineTagsOf("他说#唐"))
    }

    @Test
    fun markdown_heading_is_not_a_tag() {
        /* 有空格 = Markdown 标题 */
        assertTrue(inlineTagsOf("# 卷一").isEmpty())
        assertTrue(inlineTagsOf("## 小标题").isEmpty())
        assertTrue(inlineTagsOf("### 三级").isEmpty())
    }

    @Test
    fun hex_color_is_not_a_tag() {
        /* 前面紧跟字母：不算 */
        assertTrue(inlineTagsOf("RGB#fff 不是标签").isEmpty())
        /*
         * 「#FF5733」这种**会**被认成标签。这是有意的取舍：
         * 小说正文里几乎不会出现十六进制颜色，为它加一条「六位十六进制不算」
         * 的规则，会把「#abc123」这种正常标签也一起挡掉 —— 得不偿失。
         */
        assertEquals(listOf("FF5733"), inlineTagsOf("颜色是 #FF5733"))
    }

    @Test
    fun url_fragment_is_not_a_tag() {
        assertTrue(inlineTagsOf("见 http://example.com/page/#section").isEmpty())
    }

    @Test
    fun html_entity_is_not_a_tag() {
        assertTrue(inlineTagsOf("`&#39;` 是单引号实体").isEmpty())
    }

    @Test
    fun pure_number_is_not_a_tag() {
        /* #1 #2 是编号 */
        assertTrue(inlineTagsOf("第 #1 条").isEmpty())
        assertTrue(inlineTagsOf("#2024 年度").isEmpty())
    }

    @Test
    fun tag_stops_at_punctuation() {
        assertEquals(listOf("唐"), inlineTagsOf("这是 #唐，还有别的"))
        assertEquals(listOf("唐"), inlineTagsOf("#唐。"))
    }

    @Test
    fun several_tags_deduped() {
        val tags = inlineTagsOf("#唐 #权谋 又说了一次 #唐")
        assertEquals(listOf("唐", "权谋"), tags)
    }

    @Test
    fun all_tags_merges_manual_and_inline() {
        val a = Article(tags = listOf("手动"), body = "正文里有 #正文标签")
        assertEquals(listOf("手动", "正文标签"), a.allTags)
    }

    @Test
    fun all_tags_dedupes_between_sources() {
        val a = Article(tags = listOf("唐"), body = "#唐")
        assertEquals(listOf("唐"), a.allTags)
    }
}