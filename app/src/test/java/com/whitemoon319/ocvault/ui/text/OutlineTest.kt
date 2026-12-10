package com.whitemoon319.ocvault.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [outlineOf] 的回归测试。
 *
 * 这个函数唯一会出错的方式是 offset 差一位 —— 而它差一位的后果是「点了目录，
 * 光标跳到上一行末尾」，用户会以为目录是坏的。
 *
 * 所以用例都断言 offset，不只是标题文本。
 */
class OutlineTest {

    @Test
    fun chinese_chapter_at_line_start() {
        val body = "第一章 起\n他在门口站了很久。\n第二章 落\n天亮了。"
        val items = outlineOf(body)
        assertEquals(2, items.size)
        assertEquals("第一章 起", items[0].text)
        assertEquals(0, items[0].offset)
        /* 「第一章 起\n」6 个字符 + 「他在门口站了很久。\n」10 个 = 16 */
        assertEquals("第二章 落", items[1].text)
        assertEquals(16, items[1].offset)
    }

    @Test
    fun markdown_heading_keeps_hash_off() {
        val items = outlineOf("# 卷一\n正文\n## 小标题\n正文")
        assertEquals(2, items.size)
        assertEquals("卷一", items[0].text)
        assertEquals("小标题", items[1].text)
    }

    @Test
    fun sentence_in_the_middle_is_not_a_heading() {
        /* 「他翻到第三章」出现在句中，不算目录项 */
        val items = outlineOf("他翻到第三章，愣住了。")
        assertTrue(items.isEmpty())
    }

    @Test
    fun indented_heading_still_counts() {
        val items = outlineOf("　　第三章 夜\n正文")
        assertEquals(1, items.size)
        assertEquals("第三章 夜", items[0].text)
    }

    @Test
    fun arabic_numerals_work() {
        val items = outlineOf("第12章 事\n正文")
        assertEquals(1, items.size)
        assertEquals("第12章 事", items[0].text)
    }

    @Test
    fun empty_body_has_no_outline() {
        assertTrue(outlineOf("").isEmpty())
        assertTrue(outlineOf("\n\n\n").isEmpty())
    }

    @Test
    fun offset_points_at_the_heading_line() {
        val body = "前言\n\n第一章 起\n正文"
        val item = outlineOf(body).single()
        /* 「前言\n」3 + 「\n」1 = 4 */
        assertEquals(4, item.offset)
        assertEquals("第一章 起", body.substring(item.offset).lineSequence().first())
    }
}