package com.whitemoon319.ocvault.data.sync

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ConflictMerge] 的回归测试。
 *
 * 合并直接改写用户数据，错一次就是丢字段，所以这里断言的是**合并后的完整
 * JSON**（解析后比较，键序无关），不是「有几个选择」。
 */
class ConflictMergeTest {

    private val json = Json

    private fun assertJson(expected: String, actual: String) {
        assertEquals(json.parseToJsonElement(expected), json.parseToJsonElement(actual))
    }

    private val local = """{"id":"x","name":"李世民","subtitle":"秦王","role":"皇子"}"""

    private val server = """{"id":"x","name":"李世民","subtitle":"天策上将","role":"太子"}"""

    /*
     * 注意 key 的格式：`PayloadDelta.walk` 用 `"$path/$k"` 拼，初始 path 是
     * 空串，所以顶层字段的路径是 `/role` 而不是 `role`。
     */
    @Test
    fun choices_lists_only_differences() {
        val c = ConflictMerge.choices(local, server)
        assertEquals(setOf("/subtitle", "/role"), c.map { it.key }.toSet())
        /* 两边一样的 name 不该出现 */
        assertTrue(c.none { it.key == "/name" })
    }

    @Test
    fun choices_carry_both_values() {
        val role = ConflictMerge.choices(local, server).first { it.key == "/role" }
        assertEquals("皇子", role.localValue)
        assertEquals("太子", role.serverValue)
        assertEquals("身份", role.label)
    }

    @Test
    fun merge_with_no_local_picks_equals_server() {
        assertJson(server, ConflictMerge.merge(local, server, emptySet()))
    }

    @Test
    fun merge_all_local_picks_equals_local() {
        val all = ConflictMerge.choices(local, server).map { it.key }.toSet()
        assertJson(local, ConflictMerge.merge(local, server, all))
    }

    @Test
    fun merge_mixed_takes_both_sides() {
        /* 定位用服务端的、身份用本地的 */
        val out = ConflictMerge.merge(local, server, setOf("/role"))
        assertJson(
            """{"id":"x","name":"李世民","subtitle":"天策上将","role":"皇子"}""",
            out,
        )
    }

    @Test
    fun array_paths_are_not_offerable() {
        val l = """{"id":"x","fields":[{"name":"弱点","value":"怕火"}]}"""
        val s = """{"id":"x","fields":[{"name":"弱点","value":"怕水"}]}"""
        /* fields 是按索引的路径，逐项合并会错位，所以不列出来 */
        assertTrue(ConflictMerge.choices(l, s).isEmpty())
    }

    @Test
    fun array_path_passed_to_merge_is_ignored() {
        val l = """{"id":"x","fields":[{"name":"弱点","value":"怕火"}]}"""
        val s = """{"id":"x","fields":[{"name":"弱点","value":"怕水"}]}"""
        /* 硬塞索引路径进来也不该生效 —— 以服务端为准 */
        assertJson(s, ConflictMerge.merge(l, s, setOf("/fields/0/value")))
    }

    @Test fun knowledgeMustBeResolvedAsAWhole() {
        assertTrue(!ConflictMerge.allowsFieldMerge("knowledge"))
        assertTrue(ConflictMerge.allowsFieldMerge("oc"))
    }

    @Test fun relationViewConflictsAreResolvedAsAWhole() {
        assertTrue(!ConflictMerge.allowsFieldMerge("relationView"))
        assertTrue(!ConflictMerge.allowsCopy("relationView"))
    }

    @Test fun workDirectoryCanBeSelectedWithoutMixingArrayIndices() {
        val mine = """{"name":"a","works":[{"id":"w","outline":"NEW"}]}"""
        val theirs = """{"name":"b","works":[{"id":"w","outline":"OLD"}]}"""
        val keys = ConflictMerge.choices(mine, theirs).map { it.key }.toSet()
        assertEquals(setOf("/works", "/name"), keys)
        assertJson(mine, ConflictMerge.merge(mine, theirs, keys))
        assertJson(theirs, ConflictMerge.merge(mine, theirs, emptySet()))
    }

    @Test fun chapterPlacementAndEventCannotBeSplitEvenAgainstAnOldClient() {
        val mine = """{"workId":"w","book":"V","order":2,"eventId":"E","stamp":{"year":2},"linkedOcIds":["a"]}"""
        val theirs = """{"book":"legacy","order":1,"stamp":{"year":1},"linkedOcIds":["b"]}"""
        val keys = ConflictMerge.choices(mine, theirs).map { it.key }.toSet()
        assertEquals(setOf("/workId", "/eventId", "/linkedOcIds"), keys)
        assertJson(mine, ConflictMerge.merge(mine, theirs, keys))
        assertJson(theirs, ConflictMerge.merge(mine, theirs, setOf("/book", "/stamp/year")))
        assertJson(theirs, ConflictMerge.merge(theirs, mine, keys))
    }

    @Test fun unavailableSideDoesNotBreakTheConflictDialog() {
        assertTrue(ConflictMerge.choices("", server).isEmpty())
        assertTrue(ConflictMerge.choices(local, "null").isEmpty())
    }

    @Test fun looseChaptersAndDateOnlyDraftsKeepTheirGroupsWhenBothIdsAreAbsent() {
        val mine = """{"book":"新卷","order":5,"stamp":{"year":3,"month":1}}"""
        val theirs = """{"book":"旧卷","order":2,"stamp":{"year":2,"day":7}}"""
        val choices = ConflictMerge.choices(mine, theirs)
        assertEquals(setOf("/workId", "/eventId"), choices.map { it.key }.toSet())
        assertJson(theirs, ConflictMerge.merge(mine, theirs, setOf("/book", "/stamp/day")))
        assertJson("""{"book":"新卷","order":5,"stamp":{"year":2,"day":7}}""",
            ConflictMerge.merge(mine, theirs, setOf("/workId")))
        assertJson(mine, ConflictMerge.merge(mine, theirs, setOf("/workId", "/eventId")))
    }

    @Test fun legacyDirectoryIsSelectableWithoutReplacingTheShelf() {
        val mine = """{"works":[{"id":"a"}],"volumes":[{"name":"上"}]}"""
        val theirs = """{"works":[{"id":"b"}],"volumes":[{"name":"下"}]}"""
        assertEquals(setOf("/works", "/volumes"), ConflictMerge.choices(mine, theirs).map { it.key }.toSet())
        assertJson("""{"works":[{"id":"b"}],"volumes":[{"name":"上"}]}""",
            ConflictMerge.merge(mine, theirs, setOf("/volumes")))
    }
}
