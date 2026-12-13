package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class DialogueStreamTest {
    private fun events(vararg lines: String) = Buffer().writeUtf8(lines.joinToString("") { "data: $it\r\n\r\n" })

    @Test fun providerPayloadsPreserveAlternatingMessages() {
        val d = Dialogue("system", listOf(RoleplayTurn("1","p","s",1,1,"ask","answer",TurnState.Complete)), "next")
        val builtIn = d.payload(null)
        assertEquals("system", builtIn.getValue("system").jsonPrimitive.content)
        assertEquals(3, builtIn.getValue("messages").jsonArray.size)
        val custom = d.payload("m")
        assertFalse("system" in custom)
        assertEquals(listOf("system","ask","answer","next"),
            custom.getValue("messages").jsonArray.map { it.jsonObject.getValue("content").jsonPrimitive.content })
    }

    @Test fun builtInIgnoresThinkingAndMarksTruncation() {
        val tokens = StringBuilder()
        val state = readDialogue(events(
            """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"internal"}}""",
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"早🌙"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"max_tokens"}}""",
            """{"type":"message_stop"}"""
        ), false) { tokens.append(it) }
        assertEquals(TurnState.Truncated, state)
        assertEquals("早🌙", tokens.toString())
    }

    @Test fun openAiRequiresCompletionAndNonemptyText() {
        val text = """{"choices":[{"delta":{"content":"你好"}}]}"""
        val out = StringBuilder()
        assertEquals(TurnState.Complete, readDialogue(events(text,"[DONE]"),true) { out.append(it) })
        assertEquals("你好", out.toString())
        for (bad in listOf(events(text), events("[DONE]"), events(text,"""{"error":{}}""","[DONE]"))) {
            assertTrue(runCatching { readDialogue(bad,true) {} }.isFailure)
        }
    }
}
