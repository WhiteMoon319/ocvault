package com.whitemoon319.ocvault.data.model

import kotlinx.serialization.Serializable

/* ═══════════════════════════ 时间轴 ═══════════════════════════ */

/**
 * 纪元。
 *
 * 用户自己定义的计时体系：「公元」「开元」「第三纪元」「魔历」都行。
 *
 * [startAbsolute] 是**本纪元第 1 年**对应的「绝对年」—— 这是整个时间轴唯一的
 * 坐标轴。所有跨纪元比较、年龄差、国祚，都是先换到绝对年再算。
 *
 *   公元   startAbsolute = 1     → 公元 618 年 = 绝对 618
 *   第三纪元 startAbsolute = 3001 → 第三纪元 1 年 = 绝对 3001（接在公元 3000 年后）
 *
 * 为什么不用「绝对年 + 偏移量」两套字段：一个数字能表达的事，两个数字只会出现
 * 「到底是加还是减」的争论。
 */
@Serializable
data class Era(
    val id: String = newId(),
    val name: String = "公元",
    /** 本纪元第 1 年 = 绝对第几年。允许为负（公元前） */
    val startAbsolute: Long = 1,
)

/**
 * 一个时间点。
 *
 * 月和日**可以为 0**，表示「没精确到这一级」。这是必须支持的：
 *
 *   · 用户常常只知道「公元 618 年他当了皇子」，不知道具体月日；
 *   · 强行要求填月日，用户就会瞎填 1 月 1 日，然后所有年龄都算错一天。
 *
 * 0 的语义是「不知道」，不是「1 月 1 日」—— 见 [TimelineMath.ageYears]。
 */
@Serializable
data class Stamp(
    /** 空字符串 = 用第一个纪元（只有一个纪元时用户不必选） */
    val eraId: String = "",
    val year: Long = 0,
    val month: Int = 0,
    val day: Int = 0,
)

/**
 * 时间轴上的一个事件点 —— 也是「这一刻各条目长什么样」的那张快照。
 *
 * [overrides] 是 `目标 id → 字段名 → 那一刻的值`。目标可以是角色也可以是世界条目：
 *
 * ```
 * overrides["oc_li_shimin"] = {"role": "皇子", "subtitle": "秦王"}
 * overrides["oc_li_shimin"] 在 630 年那条里 = {"role": "皇帝"}
 * ```
 *
 * 为什么存「覆盖」而不是「整份拷贝」：
 *
 *   · 角色有 18 个字段，一条事件存一份全量，10 个事件就是 10 份 —— 改一个没被
 *     覆盖的字段（比如补个头像），得改 10 处；
 *   · 覆盖读起来就是「这一刻变了什么」，正好是用户想写的东西；
 *   · 显示时是「基线 + 覆盖」，用户在角色页看到的是默认形态，在时间轴看到的是
 *     那一刻的形态，两者不会互相污染。
 */
@Serializable
data class TimelineEvent(
    val id: String = newId(),
    val stamp: Stamp = Stamp(),
    /** 事件名，如「玄武门之变」。留空就显示时间本身 */
    val title: String = "",
    /**
     * 参与这一事件的人（角色 id）。
     *
     * ── 和 [overrides] 的分工 ──────────────────────────────────
     *
     * overrides 记的是「谁**变成了**什么」—— 状态变化，旧值到新值。
     * 但作者写时间轴时更常见的诉求是「谁**干了**什么」：一件事发生了，
     * 某几个人在场、动了手，而他们的档案字段一个都没改。
     *
     * 这两件事都得能记。只留 overrides 的话，作者要么写不出动作，
     * 要么为了记动作硬造一个假的状态变化 —— 后者会污染「这一刻谁变了」
     * 的摘要，一条真正的变化淹在十几条假变化里。
     */
    val actorIds: List<String> = emptyList(),
    /** 一句话说明他们做了什么，如「伏兵于玄武门」。空 = 只记状态变化 */
    val action: String = "",
    /**
     * 前置原因：这一件事是由哪些事件引起的。
     *
     * 单向就够（原因指向结果），「结果」靠反查 —— 双向存要维护两边一致，
     * 删一条就得去改另一条，那是自找的 bug。
     *
     * 只在事件卡上用一行字显示，**不在图上画箭头**：时间轴上事件本来就是一
     * 条线，再加因果箭头，三五个事件就会织成蜘蛛网。
     */
    val causeIds: List<String> = emptyList(),
    /**
     * 归到哪个「大事件」下。空 = 独立事件。
     *
     * 自由文本（和文章的 book 一样），不是实体：修仙文里「天下大乱」这种
     * 宏大叙事本身就只是个名字，给它建表反而要先解决「大事件之间能不能嵌套」。
     *
     * 连续的同名事件在时间轴上折叠成一块，点开展开 —— 只折叠**相邻**的，
     * 不跨事件重组，否则时间顺序就乱了。
     */
    val group: String = "",
    val note: String = "",
    /** 目标 id（oc / world）→ 字段名 → 值 */
    val overrides: Map<String, Map<String, String>> = emptyMap(),
    val updatedAt: Long = nowMs(),
    /** null = point event. The original event and its stamp remain the only start. */
    val duration: EventDuration? = null,
    val orderBounds: EventOrder? = null,
)

/**
 * 一个企划的时间轴。`projectId` 指向所属企划。
 *
 * [eras] 永远至少有一个元素 —— 空列表会让「年」这个概念失去参照，所有计算都返回
 * null，UI 上一层空白。默认给一个「公元」。
 */
@Serializable
data class Timeline(
    val projectId: String = "",
    val eras: List<Era> = listOf(DEFAULT_ERA),
    val events: List<TimelineEvent> = emptyList(),
    val updatedAt: Long = nowMs(),
    val pendingEvents: List<PendingEvent> = emptyList(),
    val dayOrders: List<DayOrder> = emptyList(),
    val dateRevisions: List<DateRevision> = emptyList(),
) {
    companion object {
        /** 固定 id，不用 newId()：默认纪元的 id 每台设备都该一样，否则同步来同步去对不上 */
        const val DEFAULT_ERA_ID = "era-gongyuan"
        val DEFAULT_ERA = Era(id = DEFAULT_ERA_ID, name = "公元", startAbsolute = 1)
    }
}
