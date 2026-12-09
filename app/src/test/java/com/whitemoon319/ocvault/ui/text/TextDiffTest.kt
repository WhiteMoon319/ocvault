package com.whitemoon319.ocvault.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [diffText] 的回归测试。
 *
 * 这块决定用户在校对面板上看到什么：改了几处、哪些句子一字未动。
 * 算错一位，用户就会对着一段「不存在的改动」犹豫要不要采用 —— 而且是静默的。
 *
 * 所以用例都是「输入 → 期望的分块」，比较切分结果本身，不是计数。
 */
class TextDiffTest {

    private fun changeBefore(h: DiffHunk) = h.before.joinToString("")
    private fun changeAfter(h: DiffHunk) = h.after.joinToString("")

    @Test
    fun identical_is_not_changed() {
        val t = "他走进门。屋里没人。"
        val d = diffText(t, t)
        assertTrue(d.isIdentical)
        assertEquals(0, d.changed)
        assertEquals(2, d.sameSentences)
        assertTrue(d.changes.isEmpty())
    }

    @Test
    fun one_sentence_changed() {
        val before = "他走进门。桌上放着一柄劍。屋里很暗。"
        val after = "他走进门。桌上放着一柄剑。屋里很暗。"
        val d = diffText(before, after)
        assertEquals(1, d.changed)
        assertEquals(2, d.sameSentences)
        val c = d.changes.single()
        assertEquals("桌上放着一柄劍。", changeBefore(c))
        assertEquals("桌上放着一柄剑。", changeAfter(c))
    }

    @Test
    fun deletion_leaves_empty_after() {
        val d = diffText("甲。乙。丙。", "甲。丙。")
        assertEquals(1, d.changed)
        val c = d.changes.single()
        assertEquals("乙。", changeBefore(c))
        assertEquals("", changeAfter(c))
        assertEquals(2, d.sameSentences)
    }

    @Test
    fun insertion_leaves_empty_before() {
        val d = diffText("甲。丙。", "甲。乙。丙。")
        assertEquals(1, d.changed)
        val c = d.changes.single()
        assertEquals("", changeBefore(c))
        assertEquals("乙。", changeAfter(c))
        assertEquals(2, d.sameSentences)
    }

    @Test
    fun two_separate_changes_are_not_merged() {
        val d = diffText("甲。乙。丙。丁。", "甲改。乙。丙。丁改。")
        assertEquals(2, d.changed)
        assertEquals(2, d.sameSentences)
        val c = d.changes
        assertEquals("甲。", changeBefore(c[0]))
        assertEquals("甲改。", changeAfter(c[0]))
        assertEquals("丁。", changeBefore(c[1]))
        assertEquals("丁改。", changeAfter(c[1]))
    }

    /** 整篇重写：不要求对齐得多好，只要求收敛成一处、别崩 */
    @Test
    fun total_rewrite_collapses_to_one_hunk() {
        val d = diffText("甲。乙。丙。", "东。南。西。")
        assertEquals(1, d.changed)
        assertEquals("甲。乙。丙。", changeBefore(d.changes.single()))
        assertEquals("东。南。西。", changeAfter(d.changes.single()))
    }

    @Test
    fun deletion_at_end() {
        val d = diffText("甲。乙。", "甲。")
        assertEquals(1, d.changed)
        assertEquals("乙。", changeBefore(d.changes.single()))
        assertEquals(1, d.sameSentences)
    }

    @Test
    fun empty_both_sides() {
        val d = diffText("", "")
        assertTrue(d.isIdentical)
        assertEquals(0, d.changed)
    }

    @Test
    fun one_side_empty() {
        val d = diffText("甲。乙。", "")
        assertEquals(1, d.changed)
        assertEquals("甲。乙。", changeBefore(d.changes.single()))
        assertEquals("", changeAfter(d.changes.single()))
    }

    @Test
    fun newlines_break_sentences_but_stay_attached() {
        /* 段落边界要切开，但换行本身跟着前一句走 —— 不能单独成一句 */
        assertEquals(listOf("甲。\n", "乙。"), splitSentences("甲。\n乙。"))
        assertEquals(listOf("甲。\n\n", "乙。"), splitSentences("甲。\n\n乙。"))
    }
}