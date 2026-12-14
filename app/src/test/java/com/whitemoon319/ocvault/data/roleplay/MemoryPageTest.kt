package com.whitemoon319.ocvault.data.roleplay

import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import org.junit.Assert.*
import org.junit.Test

class MemoryPageTest {
    private val session = RoleplaySession("privateSession", "p", "a", SliceAnchor(Stamp(year = 8)),
        Timeline.DEFAULT_ERA, Persona("privateOC", null, emptyList(), "privateScene"), 1,
        memory = SessionMemory("privateMemory"), title = "privateTitle", memoryTools = true)
    private fun turn(n: Int) = RoleplayTurn("privateId$n", "p", session.id, n.toLong(), 2,
        "问$n", "答$n", TurnState.Complete)

    @Test fun pagesOnlyContainCompleteExchangesAndStableOrdinals() {
        val all = (1..26).map(::turn).reversed() + listOf(
            turn(27).copy(sessionId = "other"), turn(28).copy(projectId = "other"),
            turn(29).copy(state = TurnState.Stopped), turn(30).copy(reply = " "))
        val page = session.memoryPage(all, 0)!!
        assertEquals(3..26, page.start..page.end)
        assertEquals(26, page.total)
        val request = page.request()
        assertNull(request.tools)
        assertTrue(request.history.isEmpty())
        assertFalse(request.toString().contains("private"))
        assertTrue(request.input.contains("答26"))
        assertFalse(request.input.contains("问2\""))
        assertFalse(request.input.contains("问27"))
        assertTrue(request.system.contains("\"sources\":[3]"))
        val older = session.memoryPage(all, 24)!!
        assertEquals(listOf(turn(1), turn(2)), older.turns)
        assertNull(session.memoryPage(all, 26))
        val tied = session.memoryPage(listOf(turn(2).copy(sequence = 1), turn(1)), 0)!!
        assertEquals(listOf("问1", "问2"), tied.turns.map { it.input })
    }

    @Test fun longPagesKeepTheEdgesAndDontSkipEarlierTurns() {
        val history = (1..3).map { turn(it).copy(reply = "开" + "月".repeat(20000) + "尾") }
        val page = session.memoryPage(history, 0)!!
        assertTrue(page.shortened)
        assertEquals(2..3, page.start..page.end)
        assertTrue(page.turns.all { it.reply.startsWith("开") && it.reply.endsWith("尾") && "中段省略" in it.reply })
        assertEquals(1, session.memoryPage(history, 2)!!.end)
    }

    @Test fun onlyValidatedCitationsAndExplicitlyAppendedNotesChangeMemory() {
        val page = session.memoryPage((1..30).map(::turn), 0)!!
        val item = """{"field":"recap","text":"相识","sources":[7,9]}"""
        val note = page.suggestions("```json\n[$item]\n```").single()
        assertEquals(listOf(7, 9), note.sources)
        val saved = session.memory.appendNote(note)
        assertEquals("privateMemory\n相识", saved.recap)
        assertEquals(saved, saved.appendNote(note))
        assertEquals("privateMemory", session.memory.recap)
        assertTrue(page.suggestions("[]").isEmpty())
        for (bad in listOf("oops", "[$item,$item]", "[{}]", item,
            "[${item.replace("recap", "unknown")}]", "[${item.replace("相识", " ")}]",
            "[${item.replace("相识", "a".repeat(401))}]",
            List(7) { item.replace("recap", "pinned") }.joinToString(",", "[", "]")) +
            listOf("1", "31", "7,7", "", "\"7\"", "7,8,9,10,11,12,13").map { "[${item.replace("7,9", it)}]" }) {
            assertTrue(runCatching { page.suggestions(bad) }.isFailure)
        }
    }
}
