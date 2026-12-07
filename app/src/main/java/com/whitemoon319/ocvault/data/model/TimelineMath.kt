package com.whitemoon319.ocvault.data.model

/**
 * 时间轴的全部计算。
 *
 * 这里只有纯函数 —— 没有 Android、没有 Compose、没有 IO。理由很实际：
 * 年龄差和国祚这种算错一天就全错的逻辑，必须能单独推敲、单独验证；
 * 混进 Composable 之后就只剩「肉眼看看对不对」这一条路。
 *
 * ── 唯一的坐标轴：绝对年 ────────────────────────────────────────
 *
 * 用户看到的是「公元 618 年」「开元 5 年」「第三纪元 12 年」，这些**互相不可比**。
 * 所有比较、相减都先把时间点换成绝对年（[absoluteYear]），算完再换回用户的语言。
 *
 * ── 月日为 0 的含义 ────────────────────────────────────────────
 *
 * 0 = 不知道，不是 1 月 1 日。年龄计算里只有两边都给了月日才做「生日过了没有」
 * 的修正；一边没给就按整年算 —— 宁可差一岁，也不凭一个编出来的日期给出精确答案。
 */
object TimelineMath {

    /** 排序用的复合键：年 × 10000 + 月 × 100 + 日。月日缺省按 0，会排在同年的最前面 */
    private const val MONTH_SCALE = 100L
    private const val YEAR_SCALE = 10_000L

    /** 纪元不存在时回退到第一个 —— 宁可算在默认纪元，也不返回 null 让整页空白 */
    fun eraOf(eras: List<Era>, eraId: String): Era? =
        eras.firstOrNull { it.id == eraId } ?: eras.firstOrNull()

    /**
     * 时间点 → 绝对年。
     *
     * 公式：`startAbsolute + (year - 1)`。纪元第 1 年就是它的起点本身。
     * 公元 618 年 → 1 + 617 = 618 ✓；第三纪元（起点 3001）1 年 → 3001 ✓。
     */
    fun absoluteYear(eras: List<Era>, stamp: Stamp): Long? {
        val era = eraOf(eras, stamp.eraId) ?: return null
        return era.startAbsolute + (stamp.year - 1)
    }

    /** 排序/比较键。纪元未知时返回 null，调用方应当跳过这条而不是当成 0 */
    fun orderKey(eras: List<Era>, stamp: Stamp): Long? {
        val y = absoluteYear(eras, stamp) ?: return null
        val m = stamp.month.coerceIn(0, 12)
        val d = stamp.day.coerceIn(0, 31)
        return y * YEAR_SCALE + m * MONTH_SCALE + d
    }

    /**
     * 两个时间点之间差多少年。
     *
     * 用于国祚（建立 → 灭亡）和「至今」。**只数整年**：618 到 630 是 12 年，
     * 中间有没有跨具体的某一天不影响「国祚 12 年」这个说法。
     */
    fun yearsBetween(eras: List<Era>, from: Stamp, to: Stamp): Long? {
        val a = absoluteYear(eras, from) ?: return null
        val b = absoluteYear(eras, to) ?: return null
        return b - a
    }

    /**
     * 年龄。
     *
     * 规则：
     *   1. 目标时间早于出生 → null（还没出生，显示「—」，不是 0 岁）
     *   2. 两边都给了月（且出生给了日）→ 还没过生日就减一岁
     *   3. 任一边缺月日 → 按整年差算
     *
     * 第 3 条是有意的取舍。举个具体例子：生日是公元 600 年 6 月 18 日，
     * 目标点是「公元 620 年」（月日未知，因为用户只记到年）——
     * 这时答案是 20 岁，而不是「19 岁（如果那天在 6 月 18 日之前）」。
     * 给一个确定的 20，比给一个「可能 19 可能 20」的区间更有用。
     */
    fun ageYears(eras: List<Era>, birth: Stamp, at: Stamp): Int? {
        val born = absoluteYear(eras, birth) ?: return null
        val now = absoluteYear(eras, at) ?: return null
        if (now < born) return null
        var age = now - born
        if (birth.month > 0 && at.month > 0) {
            val beforeBirthday = at.month < birth.month ||
                (at.month == birth.month && birth.day > 0 && at.day > 0 && at.day < birth.day)
            if (beforeBirthday) age -= 1
        }
        return age.coerceAtLeast(0).toInt()
    }

    /**
     * 某一时刻，某个条目的状态覆盖。
     *
     * 取「时间点 ≤ 目标时刻」里**最近**的那一条，而不是要求精确相等 ——
     * 因为用户不会给每一年都写一条。「618 年是皇子」「630 年是皇帝」这两条写好，
     * 去看 640 年，答案自然是皇帝（最近的状态延续下来）。
     *
     * 目标时刻早于所有事件 → 空 map，表示「还是默认形态」。
     */
    fun overridesAt(
        eras: List<Era>,
        events: List<TimelineEvent>,
        at: Stamp,
        targetId: String,
    ): Map<String, String> {
        val atKey = orderKey(eras, at) ?: return emptyMap()
        val nearest = events
            .mapNotNull { e -> orderKey(eras, e.stamp)?.let { k -> k to e } }
            .filter { it.first <= atKey }
            .maxByOrNull { it.first }
            ?: return emptyMap()
        return nearest.second.overrides[targetId].orEmpty()
    }

    /** 事件按时间升序。无法排序的（纪元被删了）排最后，不静默丢弃 */
    fun sorted(eras: List<Era>, events: List<TimelineEvent>): List<TimelineEvent> =
        events.sortedWith(
            compareBy({ orderKey(eras, it.stamp) ?: Long.MAX_VALUE }, { it.id })
        )

    /**
     * 某条目在时间轴上出现过的所有时刻 —— UI 用来显示「他一生的关键节点」。
     */
    fun momentsOf(eras: List<Era>, events: List<TimelineEvent>, targetId: String): List<TimelineEvent> =
        sorted(eras, events.filter { it.overrides.containsKey(targetId) })
}
