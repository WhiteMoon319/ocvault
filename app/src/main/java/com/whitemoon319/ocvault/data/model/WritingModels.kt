package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/**
 * 一篇文章。
 *
 * ── 为什么正文是一个字段而不是一堆块 ──────────────────────────
 * 块编辑器（Notion 那种）能做得更花，但它把「保存」变成了「同步一堆块的顺序」，
 * 而我们已经有版本、冲突、墓碑这一整套按条目的机制。一条记录一篇正文，
 * 这些现成的东西全都白送。
 *
 * 代价是单篇不能太大：Compose 的 TextField 处理几万字会掉帧，所以界面上
 * 超过 15000 字会提示拆章（只提示，不硬截 —— 那是用户的稿子）。
 */
@Serializable
data class Article(
    val id: String = newId(),
    val projectId: String = "",
    val title: String = "",
    val body: String = "",
    /** 自由分类：正文 / 设定 / 大纲 / 随笔。不做枚举，用户自己起名字 */
    val category: String = "正文",
    /**
     * 标签。多值、自由文本。
     *
     * ── 和 [category] / [book] 的分工 ──────────────────────────
     *
     * book 是「这篇属于哪一卷」——结构，一篇只能在一个地方。
     * category 是「这是什么类型」——单值，但也是结构性的（正文 / 设定 / 大纲）。
     * tags 是「这篇里有谁、什么主题」——多值、跨卷、跨分类。
     *
     * 一篇「玄武门」可以同时是 #唐 #权谋 #兄弟相残，它只属于一卷。
     * 用 book 或 category 表达这个关系，只能硬塞。
     */
    val tags: List<String> = emptyList(),
    /** 卷名。旧稿的自由分组保持原样，归属由 workId 单独指定。 */
    val book: String = "",
    /** 同一作品、卷内的顺序，越小越前 */
    val order: Int = 0,
    val linkedOcIds: List<String> = emptyList(),
    val linkedWorldIds: List<String> = emptyList(),
    /** 旧稿只有时刻。新稿选择具体事件后，时间以事件的当前日期为准。 */
    val stamp: Stamp? = null,
    val eventId: String? = null,
    val workId: String? = null,
    val chapterOutline: String = "",
    val updatedAt: Long = nowMs(),
    val scenes: List<ChapterScene> = emptyList(),
) {
    /** 字数：只数非空白字符，中英文都按「一个字」算 —— 这是作者关心的那个数 */
    val wordCount: Int get() = body.count { !it.isWhitespace() }
}

/**
 * 一天写了多少字。
 *
 * ── 为什么按天存一条，而不是在文章上记 ──────────────────────
 *
 * 「今天写了多少」问的是**当天全部文章的正增长之和**，跨文章。记在文章上
 * 就没法回答这个问题，除非每次统计都扫一遍全部文章并和昨天的快照相减 ——
 * 那还得处理「昨天没打开过 App」。
 *
 * ── 为什么只累计正增长 ──────────────────────────────────────
 *
 * 删掉一段、改写一段都会让总字数变小。如果按净变化算，作者辛苦写了两小时、
 * 回头删了三个不满意的段落，今日字数会变成「-800」—— 那是羞辱，不是激励。
 * 所以只记「写了多少」，不记「减了多少」。
 */
@Serializable
data class WritingLog(
    /** `"{projectId}_{yyyy-MM-dd}"`，见 [logId] */
    val id: String = "",
    val projectId: String = "",
    /** yyyy-MM-dd */
    val day: String = "",
    val words: Int = 0,
)

/**
 * 统计记录的 id。
 *
 * 用 id 而不是 (企划, 日期) 联合索引，是为了和整套同步协议保持同一形态：
 * 所有 kind 都是「一个 id 一份 payload」。字符集也落在服务端 uuidLike 的
 * `[A-Za-z0-9_-]{8,64}` 里。
 */
fun logId(projectId: String, day: String): String = "${projectId}_$day"
