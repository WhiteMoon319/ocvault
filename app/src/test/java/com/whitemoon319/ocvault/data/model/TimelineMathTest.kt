package com.whitemoon319.ocvault.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [TimelineMath] 的回归测试。
 *
 * 这块是时间轴的全部语义：角色「在某时刻长什么样」、年龄、事件的先后。
 * 之前一个测试都没有 —— 不是因为它简单，是因为它只在 UI 里被间接用到，
 * 出错的表现是「显示不对」，而不是崩溃，很难被发现。
 *
 * 用例按「会被改动、改错了不容易看出来」的顺序排。
 */
class TimelineMathTest {

    private val era = Era(id = "era-1", name = "公元", startAbsolute = 1)
    private val eras = listOf(era)

    private fun stamp(year: Long, month: Int = 0, day: Int = 0) =
        Stamp(eraId = era.id, year = year, month = month, day = day)

    private fun event(
        id: String,
        year: Long,
        overrides: Map<String, Map<String, String>> = emptyMap(),
    ) = TimelineEvent(id = id, stamp = stamp(year), overrides = overrides)

    /* ─────────────────── 某一刻的形态（累加） ─────────────────── */

    @Test
    fun overrides_accumulate_in_time_order() {
        val events = listOf(
            event("b", 620, mapOf("oc1" to mapOf("role" to "太子"))),
            event("a", 618, mapOf("oc1" to mapOf("role" to "皇子"))),
        )
        /* 618 在前、620 在后，所以 621 年看到的是「太子」 */
        val at = TimelineMath.overridesAt(eras, events, stamp(621), "oc1")
        assertEquals("太子", at["role"])
    }

    @Test
    fun events_after_target_are_ignored() {
        val events = listOf(
            event("a", 618, mapOf("oc1" to mapOf("role" to "皇子"))),
            event("b", 630, mapOf("oc1" to mapOf("role" to "皇帝"))),
        )
        val at = TimelineMath.overridesAt(eras, events, stamp(620), "oc1")
        assertEquals("皇子", at["role"])
    }

    @Test
    fun different_fields_merge() {
        /* 一条事件改身份、另一条改定位：累加后两个都在，不是「后一条盖掉前一条」 */
        val events = listOf(
            event("a", 618, mapOf("oc1" to mapOf("role" to "皇子"))),
            event("b", 620, mapOf("oc1" to mapOf("subtitle" to "秦王"))),
        )
        val at = TimelineMath.overridesAt(eras, events, stamp(621), "oc1")
        assertEquals("皇子", at["role"])
        assertEquals("秦王", at["subtitle"])
    }

    @Test
    fun later_event_wins_for_same_field() {
        val events = listOf(
            event("a", 618, mapOf("oc1" to mapOf("role" to "皇子"))),
            event("b", 620, mapOf("oc1" to mapOf("role" to "太子"))),
        )
        assertEquals("太子", TimelineMath.overridesAt(eras, events, stamp(621), "oc1")["role"])
    }

    @Test
    fun event_on_deleted_era_is_skipped() {
        /*
         * 事件挂在一个不存在的纪元上（纪元被删了）：它没有可用的时间坐标，
         * 判断不了在目标时刻之前还是之后，只能跳过。
         * 但它在时间轴页面上仍然会显示出来（sorted 排在末尾）——两条路径
         * 的处理不同且有意不同，这里把差异钉住。
         */
        val ghost = TimelineEvent(
            id = "ghost",
            stamp = Stamp(eraId = "era-deleted", year = 700),
            overrides = mapOf("oc1" to mapOf("role" to "不应出现")),
        )
        val at = TimelineMath.overridesAt(eras, listOf(ghost), stamp(999), "oc1")
        assertTrue(at.isEmpty())
    }

    @Test
    fun same_day_events_ordered_by_id() {
        /*
         * 同一天的两条事件，顺序由 id 的字典序决定 —— **不是**用户写的先后。
         *
         * 这是个已知的语义缺陷（同一输入永远同一输出，所以不会闪，但用户
         * 无法控制谁赢）。钉在这里是为了：将来若改成按 createdAt 排，
         * 这个用例会红，提醒改的人「行为变了」。
         */
        val events = listOf(
            event("zzz", 620, mapOf("oc1" to mapOf("role" to "后写的"))),
            event("aaa", 620, mapOf("oc1" to mapOf("role" to "先写的"))),
        )
        /*
         * 字典序：aaa 在前、zzz 在后，所以 zzz 最后覆盖（"后写的" 生效）。
         * 真正的断言只有这一条 —— 顺序不是用户写的先后，而是 id 的大小。
         */
        val at = TimelineMath.overridesAt(eras, events, stamp(621), "oc1")
        assertEquals("后写的", at["role"])
    }

    /* ───────────────────── 排序 ───────────────────── */

    @Test
    fun sorted_puts_uncoordinated_events_last() {
        val ghost = TimelineEvent(id = "g", stamp = Stamp(eraId = "no-era", year = 1))
        val normal = event("n", 618)
        val out = TimelineMath.sorted(eras, listOf(ghost, normal))
        assertEquals(listOf("n", "g"), out.map { it.id })
    }

    /* ───────────────────── 年龄 ───────────────────── */

    @Test
    fun age_plain() {
        assertEquals(26, TimelineMath.ageAt(eras, stamp(600), null, stamp(626)))
    }

    @Test
    fun age_capped_by_death() {
        /* 626 年死了，看 900 年时不该变成 300 岁 */
        assertEquals(26, TimelineMath.ageAt(eras, stamp(600), stamp(626), stamp(900)))
    }

    @Test
    fun age_before_birth_is_null() {
        assertNull(TimelineMath.ageAt(eras, stamp(600), null, stamp(590)))
    }

    @Test
    fun age_without_birth_is_null() {
        assertNull(TimelineMath.ageAt(eras, null, null, stamp(600)))
    }

    /* ───────────────────── 生平生成 ───────────────────── */

    private val hero = Oc(
        name = "江驰原",
        subtitle = "清云宗弟子",
        birth = stamp(600),
        death = stamp(626),
    )

    @Test
    fun biography_has_name_and_lifespan() {
        val text = TimelineMath.biographyOf(eras, emptyList(), hero)
        assertTrue(text.contains("江驰原"))
        assertTrue(text.contains("生于公元600年"))
        assertTrue(text.contains("卒于公元626年"))
        assertTrue(text.contains("年26"))
    }

    @Test
    fun biography_lists_only_related_events() {
        val mine = TimelineEvent(
            id = "a",
            stamp = stamp(618),
            title = "玄武门之变",
            actorIds = listOf(hero.id),
            action = "伏兵于玄武门",
        )
        /* 别人主导、他既不在场也没有状态变化的事件，不该进他的生平 */
        val others = TimelineEvent(
            id = "b",
            stamp = stamp(620),
            title = "别人的事",
            actorIds = listOf("someone-else"),
        )
        val text = TimelineMath.biographyOf(eras, listOf(mine, others), hero)
        assertTrue(text.contains("玄武门之变"))
        assertTrue(text.contains("伏兵于玄武门"))
        assertTrue(!text.contains("别人的事"))
    }

    @Test
    fun biography_shows_state_change() {
        val e = TimelineEvent(
            id = "a",
            stamp = stamp(618),
            title = "玄武门之变",
            overrides = mapOf(hero.id to mapOf("role" to "太子")),
        )
        val text = TimelineMath.biographyOf(eras, listOf(e), hero)
        assertTrue(text.contains("身份："))
        assertTrue(text.contains("太子"))
    }

    @Test
    fun biography_without_events_says_so() {
        val text = TimelineMath.biographyOf(eras, emptyList(), hero)
        assertTrue(text.contains("还没有关于"))
    }

    @Test
    fun age_counts_birthday_not_yet_reached() {
        /* 生日 6 月 18 日，目标 3 月 1 日 —— 还没过生日，少一岁 */
        val birth = stamp(600, month = 6, day = 18)
        val at = stamp(620, month = 3, day = 1)
        assertEquals(19, TimelineMath.ageAt(eras, birth, null, at))
    }

    @Test fun laterEditsAndDeletionOfAddedField() {
        val events = listOf(
            event("a", 1, mapOf("oc" to mapOf("+颜色" to "白"))),
            event("b", 2, mapOf("oc" to mapOf("f:ov-颜色" to "黑"))),
            event("c", 3, mapOf("oc" to mapOf("-ov-颜色" to ""))),
        )
        fun at(year: Long) = TimelineMath.applyOverrides(Oc(),
            TimelineMath.overridesAt(eras, events, stamp(year), "oc"))
        assertEquals("白", at(1).fields.single().value)
        assertEquals("黑", at(2).fields.single().value)
        assertTrue(at(3).fields.isEmpty())
    }

    @Test fun sameStampEditsPreserveOtherCharactersAndEventMetadata() {
        val original = Timeline(eras = eras, events = listOf(
            event("a", 1, mapOf("oc" to mapOf("role" to "A"))).copy(action = "出发"),
            event("b", 1, mapOf("oc" to mapOf("role" to "B"), "other" to mapOf("role" to "C"))),
        ))
        val edited = TimelineMath.replaceMoment(original, "oc", original.events.last(), mapOf("role" to "D"))
        assertEquals("D", TimelineMath.overridesAt(eras, edited.events, stamp(1), "oc")["role"])
        val one = TimelineMath.replaceMoment(edited, "oc", edited.events.last(), emptyMap())
        assertEquals("A", TimelineMath.overridesAt(eras, one.events, stamp(1), "oc")["role"])
        val cleared = TimelineMath.replaceMoment(one, "oc", one.events.first(), emptyMap())
        assertTrue(TimelineMath.overridesAt(eras, cleared.events, stamp(1), "oc").isEmpty())
        assertEquals("C", TimelineMath.overridesAt(eras, cleared.events, stamp(1), "other")["role"])
        assertEquals("出发", cleared.events.first().action)
    }

    @Test fun projectedCastMatchesIndividualHistoryAndRetainsBaseline() {
        val cast = listOf(Oc(id = "a", name = "旧名"), Oc(id = "b", name = "乙"))
        val timeline = Timeline(eras = eras, events = listOf(
            event("2", 3, mapOf("a" to mapOf("name" to "未来"))),
            event("1", 1, mapOf("a" to mapOf("name" to "新名", "role" to "主角"))),
        ))
        val projected = TimelineMath.castAt(cast, timeline, stamp(2))
        assertEquals("新名", projected.first().name)
        assertEquals("主角", projected.first().role)
        assertEquals(cast.last(), projected.last())
        assertEquals("旧名", TimelineMath.castAt(cast, timeline, null).first().name)
    }
}
