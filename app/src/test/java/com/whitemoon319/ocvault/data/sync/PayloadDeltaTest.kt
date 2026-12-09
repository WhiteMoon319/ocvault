package com.whitemoon319.ocvault.data.sync

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PayloadDelta 的回归测试。
 *
 * 这块是「历史回滚」的唯一依据：版本表里存的是增量，回滚时靠
 * [PayloadDelta.apply] 逐条叠回扁平 map，再用 [PayloadDelta.rebuild] 填回模板。
 * 它算错一位，用户看到的就不是自己写过的内容 —— 而且是静默的。
 *
 * 所以这里的用例全部是「输入 → 期望的完整 JSON」，比较的是解析后的结构，
 * 不是字符串（键序不该影响结果）。
 */
class PayloadDeltaTest {

    private val json = Json

    private fun assertSame(expected: String, actual: String) {
        assertEquals(json.parseToJsonElement(expected), json.parseToJsonElement(actual))
    }

    /** 一趟完整的「差异 → 叠回 → 还原」，模拟 replay 的路径 */
    private fun roundTrip(from: String, to: String): String {
        val patch = PayloadDelta.diff(PayloadDelta.flat(from), PayloadDelta.flat(to))
        val map = PayloadDelta.apply(PayloadDelta.flat(from), patch)
        return PayloadDelta.rebuild(from, map)
    }

    /* ───────────────── 数组：这片以前是错的 ───────────────── */

    @Test
    fun `删掉数组中间一项_还原后不留空壳`() {
        val tpl = """{"fields":[{"n":"a"},{"n":"b"},{"n":"c"}]}"""
        val next = """{"fields":[{"n":"a"},{"n":"c"}]}"""
        assertSame(next, roundTrip(tpl, next))
    }

    @Test
    fun `删掉数组末尾一项`() {
        val tpl = """{"fields":[{"n":"a"},{"n":"b"}]}"""
        val next = """{"fields":[{"n":"a"}]}"""
        assertSame(next, roundTrip(tpl, next))
    }

    @Test
    fun `数组删空`() {
        val tpl = """{"fields":[{"n":"a"}],"tags":["x"]}"""
        val next = """{"fields":[],"tags":["x"]}"""
        assertSame(next, roundTrip(tpl, next))
    }

    @Test
    fun `中间删一项后_后面的值不会重复`() {
        val tpl = """{"fields":[{"n":"a","v":"1"},{"n":"b","v":"2"},{"n":"c","v":"3"}]}"""
        val next = """{"fields":[{"n":"a","v":"1"},{"n":"c","v":"3"}]}"""
        val out = roundTrip(tpl, next)
        assertSame(next, out)
        /* 空壳会让字段数变多，这条直接盯住数量 */
        assertEquals(2, PayloadDelta.flat(out).keys.count { it.matches(Regex("/fields/\\d+/n")) })
    }

    @Test
    fun `嵌套数组里的元素被删`() {
        val tpl = """{"a":{"b":[{"c":[1,2,3]}]}}"""
        val next = """{"a":{"b":[{"c":[1,3]}]}}"""
        assertSame(next, roundTrip(tpl, next))
    }

    /* ───────────────── 非数组：别被改动带坏 ───────────────── */

    @Test
    fun `数组没动时_还原结果与原文本结构一致`() {
        val tpl = """{"fields":[{"n":"a"},{"n":"b"}],"name":"祁昭"}"""
        assertSame(tpl, roundTrip(tpl, tpl))
    }

    @Test
    fun `只改标量值`() {
        val tpl = """{"fields":[{"n":"a","v":""}]}"""
        val next = """{"fields":[{"n":"a","v":"新"}]}"""
        assertSame(next, roundTrip(tpl, next))
    }

    @Test
    fun `删掉对象里的一个键`() {
        val tpl = """{"name":"祁昭","subtitle":"一句话"}"""
        val next = """{"name":"祁昭"}"""
        assertSame(next, roundTrip(tpl, next))
    }

    /* ───────────────── 版本链 ───────────────── */

    @Test
    fun `多版增量依次叠加_最后一版还原正确`() {
        val v1 = """{"name":"A","fields":[{"n":"a"}],"tags":["t1"]}"""
        val v2 = """{"name":"B","fields":[{"n":"a"},{"n":"b"}],"tags":["t1"]}"""
        val v3 = """{"name":"B","fields":[{"n":"b"}],"tags":["t1","t2"]}"""

        var map = PayloadDelta.flat(v1)
        map = PayloadDelta.apply(map, PayloadDelta.diff(PayloadDelta.flat(v1), PayloadDelta.flat(v2)))
        map = PayloadDelta.apply(map, PayloadDelta.diff(PayloadDelta.flat(v2), PayloadDelta.flat(v3)))

        assertSame(v3, PayloadDelta.rebuild(v1, map))
    }

    /* ───────────────── 序列化往返 ───────────────── */

    @Test
    fun `锚点与增量的编解码是对称的`() {
        val flat = PayloadDelta.flat("""{"a":"文","b":1,"c":true,"d":null}""")
        assertEquals(flat, PayloadDelta.decodeAnchor(PayloadDelta.encodeAnchor(flat)))

        val patch = VersionPatch(set = mapOf("/a" to "\"新\""), del = listOf("/b"))
        val back = PayloadDelta.decodePatch(PayloadDelta.encodePatch(patch))
        assertEquals(patch.set, back.set)
        assertEquals(patch.del, back.del)
    }

    /* ───────────────── 对象：清空之后必须真的变成 null ───────────────── */

    /**
     * 把 `birth` 从「有值」改成 `null`。
     *
     * 删除阶段只删叶子（`/birth/eraId` 等），对象节点本身会留下成 `{}`，
     * 反序列化就是 `Stamp(year = 0)` —— 界面上表现为「生日删掉了，但显示
     * 公元 0 年」。这是 collapse() 存在的理由。
     */
    @Test
    fun `清空对象字段_还原后该键真的不存在`() {
        val tpl = """{"name":"祁昭","birth":{"eraId":"e1","year":618,"month":6,"day":18}}"""
        val next = """{"name":"祁昭"}"""
        val back = roundTrip(tpl, next)
        assertSame(next, back)
        // 不能是 "birth":{} —— 那会反序列化成 Stamp(0,0,0)
        assertEquals(null, json.parseToJsonElement(back).let {
            (it as kotlinx.serialization.json.JsonObject)["birth"]
        })
    }

    /** 本来就空的对象不该被动 —— 判据是「模板里非空、还原后为空」 */
    @Test
    fun `模板里本来就空的容器保持原样`() {
        val tpl = """{"name":"未命名","fields":[]}"""
        val next = """{"name":"祁昭","fields":[]}"""
        assertSame(next, roundTrip(tpl, next))
    }

    /** 清空后再填回去，也要能还原 —— 别把「塌陷」做成不可逆的破坏 */
    @Test
    fun `清空之后重新填值_还能还原`() {
        val tpl = """{"birth":{"year":618}}"""
        val cleared = """{}"""
        val refilled = """{"birth":{"year":630}}"""

        var map = PayloadDelta.flat(tpl)
        map = PayloadDelta.apply(map, PayloadDelta.diff(PayloadDelta.flat(tpl), PayloadDelta.flat(cleared)))
        assertSame(cleared, PayloadDelta.rebuild(tpl, map))

        map = PayloadDelta.apply(map, PayloadDelta.diff(PayloadDelta.flat(cleared), PayloadDelta.flat(refilled)))
        assertSame(refilled, PayloadDelta.rebuild(tpl, map))
    }
}