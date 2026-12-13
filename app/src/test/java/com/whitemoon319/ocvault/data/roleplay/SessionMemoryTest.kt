package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SessionMemoryTest {
    @Test fun twoLongRepliesKeepBothSpeakersAndTheirEndingsWithoutChangingStorage() {
        val long = turns.take(3).map { it.copy(input = "问".repeat(4000), reply = "头" + "🌙".repeat(10000) + "尾") }
        val window = RoleplayPrompt.history(session, long.reversed() + turns.last().copy(state = TurnState.Pending))
        assertEquals(3, window.total)
        assertTrue(window.limited && window.shortened)
        assertEquals(listOf("t2", "t3"), window.turns.map { it.id })
        assertTrue(window.turns.sumOf { it.input.length + it.reply.length } <= RoleplayPrompt.MAX_HISTORY)
        for (turn in window.turns) {
            assertEquals(long.first().input, turn.input)
            assertTrue(turn.reply.startsWith("头") && turn.reply.endsWith("尾"))
            assertEquals(turn.reply, turn.reply.toByteArray().decodeToString())
        }
        assertEquals(20002, long.last().reply.length)
        assertFalse(RoleplayPrompt.history(session, turns.take(24)).limited)
        assertTrue(RoleplayPrompt.history(session, turns.take(25)).limited)
    }

    private val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 2)),
        Timeline.DEFAULT_ERA, Persona("甲", null, emptyList(), "初遇"), 1)
    private val turns = (1L..60).map {
        RoleplayTurn("t$it", "p", "s", it, it, "第${it}问", "第${it}答", TurnState.Complete)
    }

    @Test fun modelSearchOnlyReturnsScopedCompleteExcerptsOutsideRecentContext() {
        val history = RoleplayPrompt.history(session, turns).turns
        val unrelated = turns.first().copy(id = "x", reply = "答不应命中")
        val older = turns[35].copy(reply = "🌙".repeat(200) + "答" + "🌙".repeat(200))
        val tools = DialogueTools(session.copy(memoryTools = true), turns - turns[35] + listOf(older,
            unrelated.copy(state = TurnState.Stopped), unrelated.copy(sessionId = "s2"),
            unrelated.copy(projectId = "p2"))) {}
        val hits = tools.run(ToolRequests("答"), history).hits!!
        assertEquals(3, hits.size)
        val text = hits.toString()
        assertTrue("第36问" in text && "第34答" in text && "第37答" !in text)
        assertEquals(text, text.toByteArray().decodeToString())
        assertTrue(text.length < 500)
        assertTrue(tools.run(ToolRequests("不应命中"), history).hits!!.isEmpty())
        assertTrue(tools.run(ToolRequests("第60答"), history).hits!!.isEmpty())
    }

    @Test fun newSessionsDefaultOnAndLegacySessionsStayOff() {
        val cast = Casting("p","a",session.anchor,session.era,"甲",null,emptyList(),emptyList())
        val fresh = cast.freeze(emptyList(), "")
        assertTrue(Json.decodeFromString<RoleplaySession>(Json.encodeToString(fresh)).memoryTools)
        assertFalse(cast.freeze(emptyList(), "", memoryTools = false).memoryTools)
        assertFalse(Json.decodeFromString<RoleplaySession>(Json.encodeToString(session)).memoryTools)
        val draft = MemoryProposal(MemoryField.pinned, "待确认")
        val old = SessionMemory("过去", "旧约", "旧态度")
        assertEquals(old.copy(pinned = "旧约\n待确认"), draft.preview(old))
        assertFalse("待确认" in RoleplayPrompt.build(fresh.copy(memory = old), turns, "好").system)
    }

    @Test fun authorNotesSurviveHistoryBudgetAndNeverCarryIntoAnotherSession() {
        val plain = RoleplayPrompt.build(session, turns, "继续")
        assertEquals(24, plain.history.size)
        assertFalse(plain.history.contains(turns.first()))
        val notes = SessionMemory("曾于桥边相识", "约定中秋见", "将信将疑")
        val saved = session.copy(memory = notes)
        val restored = Json.decodeFromString<RoleplaySession>(Json.encodeToString(saved))
        val next = RoleplayPrompt.build(restored, turns, "继续")
        assertEquals(plain.history, next.history)
        for (text in listOf(notes.recap, notes.pinned, notes.attitude)) {
            assertTrue(text in next.system)
            assertFalse(text in RoleplayPrompt.build(session.copy(id = "b"), turns, "继续").system)
        }
        assertEquals(plain, RoleplayPrompt.build(restored.copy(memory = SessionMemory()), turns, "继续"))
    }

    @Test fun oldWireFormatAndLocalExcerptsKeepOnlyCompleteScopedTurns() {
        val old = Json.encodeToString(session)
        assertFalse("memory" in old || "identity" in old || "template" in old)
        assertEquals(session, Json.decodeFromString<RoleplaySession>(old))
        val bad = turns.first().copy(input = "不应摘录")
        val draft = session.recapDraft(turns.reversed() + listOf(bad.copy(sessionId = "b"),
            bad.copy(projectId = "z"), bad.copy(state = TurnState.Stopped)), "你", "甲")
        assertTrue("第1问" in draft && "第60答" in draft)
        assertFalse("不应摘录" in draft)
        assertFalse("第1问" in RoleplayPrompt.build(session, turns, "继续").system)
        assertFalse(SessionMemory(pinned = "a".repeat(4001)).fits())
        assertFalse(SessionMemory(pinned = "\n".repeat(3200)).fits())
        val text = turns.first().copy(input = "ab🌙").excerpt("你", "甲", 3)
        assertTrue("ab…" in text)
    }
}
