package com.whitemoon319.ocvault.data.ai

import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class DialogueCallsTest {
    private val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 8)),
        Timeline.DEFAULT_ERA, Persona("甲", null, emptyList(), ""), 1, memoryTools = true)
    private val past = RoleplayTurn("a", "p", "s", 1, 0, "竹桥", "来过", TurnState.Complete)
    private fun events(vararg lines: String) = Buffer().writeUtf8(lines.joinToString("") { "data: $it\n\n" })
    private val start = """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","name":"search_memory","input":{}}}"""
    private val args = """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"query\":\"竹桥\"}"}}"""
    private val stop = """{"type":"message_delta","delta":{"stop_reason":"tool_use"}}"""
    private val done = """{"type":"message_stop"}"""

    private val searchable = session.copy(template = 4, memoryTools = false, lookup = listOf(
        Detail(TraitKind.Fact, "城门已开", sourceId = "note-private"),
        Detail(TraitKind.Relation, "阿柳", "朋友 · 信赖", "link-private", "person-private", 4),
        Detail(TraitKind.World, "柳城", "月下渡船", "world-private"),
        Detail(TraitKind.World, "山寺", "未命中内容", "elsewhere"),
    ))

    @Test fun providerSchemasAndResultsOnlyContainAuthorizedProjections() = runBlocking {
        val d = Dialogue("固定", emptyList(), "柳城如何", DialogueTools(searchable, listOf(past), allowLookup = true) {})
        for (model in listOf(null, "own")) {
            val payload = d.payload(model).toString()
            for (tool in SliceTool.entries) assertTrue(tool.wire in payload)
            for (word in listOf("propose_memory", "search_memory", "月下渡船", "城门已开", "信赖", "private"))
                assertFalse(word in payload)
            var requests = 0
            RoleplayClient.exchange("t", d) { _, msg, calls ->
                if (++requests == 1) {
                    val queries = listOf("城门", "阿柳", "柳城")
                    val lines = SliceTool.entries.mapIndexed { i, kind ->
                        if (model == null) start.replace("search_memory", kind.wire).replace("\"index\":1", "\"index\":$i")
                            .replace("\"input\":{}", "\"input\":{\"query\":\"${queries[i]}\"}")
                        else """{"choices":[{"delta":{"tool_calls":[{"index":$i,"function":{"name":"${kind.wire}","arguments":"{\"query\":\"${queries[i]}\"}"}}]}}]}"""
                    }
                    val end = if (model == null) listOf(stop, done)
                        else listOf("""{"choices":[{"finish_reason":"tool_calls"}]}""", "[DONE]")
                    readDialogue(events(*(lines + end).toTypedArray()), model != null, calls) { fail() }
                } else {
                    assertNull(calls)
                    assertNull(msg.tools)
                    for (word in listOf("月下渡船", "城门已开", "信赖")) assertTrue(word in msg.input)
                    for (word in listOf("private", "未命中内容", "来过")) assertFalse(word in msg.input)
                    TurnState.Complete
                }
            }
            assertEquals(2, requests)
        }
    }

    @Test fun unapprovedSourcesDuplicateCallsAndTimeOverridesFailBeforeContinuation() = runBlocking {
        val tools = DialogueTools(searchable.copy(lookup = searchable.lookup.take(1)), listOf(past), allowLookup = true) {}
        val d = Dialogue("固定", emptyList(), "问", tools)
        assertTrue("search_world" !in d.payload(null).toString())
        val valid = start.replace("search_memory", "search_knowledge")
        for (bad in listOf(events(start, args, stop, done),
            events(start.replace("search_memory", "search_world"), args, stop, done),
            events(valid, args.replace("竹桥", "竹桥\\\",\\\"year\\\":\\\"21"), stop, done),
            events(valid, args, valid.replace(":1", ":2"), args.replace(":1", ":2"), stop, done))) {
            var count = 0
            assertTrue(runCatching {
                RoleplayClient.exchange("t", d) { _, _, calls ->
                    count++
                    readDialogue(bad, false, calls) { fail() }
                }
            }.isFailure)
            assertEquals(1, count)
        }
    }

    @Test fun builtinRoundTripAddsOnlyQuotedExcerptsAndDisablesFurtherCalls() = runBlocking {
        var hits: JsonArray? = null
        val d = Dialogue("设定", emptyList(), "还记得吗", DialogueTools(session, listOf(past)) { hits = it.hits })
        val keys = mutableListOf<String>()
        val state = RoleplayClient.exchange("t", d) { id, msg, calls ->
            keys.add(id)
            if (keys.size == 1) {
                val payload = msg.payload(null)
                assertTrue("input_schema" in payload.toString())
                assertFalse("竹桥" in payload.toString())
                readDialogue(events(start, args, stop, done), false, calls) { fail() }
            } else {
                assertNull(calls)
                assertFalse("tools" in msg.payload(null))
                assertTrue("竹桥" in msg.input && "还记得吗" in msg.input)
                assertFalse("竹桥" in msg.system)
                TurnState.Complete
            }
        }
        assertEquals(TurnState.Complete, state)
        assertEquals(1, hits!!.size)
        assertEquals(listOf("t", "t-memory"), keys)
    }

    @Test fun customInterleavedCallsHandleSplitNamesAndArgumentsWithoutLeakingDrafts() = runBlocking {
        var result: ToolResult? = null
        val d = Dialogue("设定", emptyList(), "好", DialogueTools(session, listOf(past.copy(input = "灯"))) { result = it })
        assertTrue("parameters" in d.payload("own").toString())
        var count = 0
        RoleplayClient.exchange("t", d) { _, msg, calls ->
            if (++count == 1) readDialogue(events(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"propose_","arguments":"{\"category\":\"pinned\","}},{"index":1,"function":{"name":"search_memory","arguments":"{\"query\":\"桥\"}"}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"memory","arguments":"\"text\":\"草稿\"}"}}]},"finish_reason":"tool_calls"}]}""",
                "[DONE]"), true, calls) { fail() }
            else {
                assertFalse("草稿" in msg.payload("own").toString())
                assertNull(msg.tools)
                TurnState.Complete
            }
        }
        assertEquals(2, count)
        assertEquals(0, result!!.hits!!.size)
        assertEquals(MemoryProposal(MemoryField.pinned, "草稿"), result.proposal)
    }

    @Test fun incompleteInvalidAndUnrequestedToolsDoNotTriggerAnotherRequest() = runBlocking {
        val d = Dialogue("设定", emptyList(), "好", DialogueTools(session, listOf(past)) { fail() })
        for (bad in listOf(events(start, args, stop), events(start, args, done), events(start, stop, done),
            events(start, args, stop.replace("tool_use", "max_tokens"), done),
            events(start.replace("search_memory", "unknown"), args, stop, done),
            events(start, args.replace("query","sessionId"), stop, done),
            events(start, args.replace("竹桥", "桥".repeat(65)), stop, done),
            events(start, args, start, args, stop, done))) {
            var count = 0
            assertTrue(runCatching {
                RoleplayClient.exchange("t", d) { _, _, calls ->
                    count++
                    readDialogue(bad, false, calls) { fail() }
                }
            }.isFailure)
            assertEquals(1, count)
        }
        assertTrue(runCatching { readDialogue(events(start, args, stop, done), false) {} }.isFailure)
    }

    @Test fun noRedundantSearchWhenAllCompleteTurnsAreAlreadyVisible() = runBlocking {
        val tools = DialogueTools(session, listOf(past, past.copy(id = "b", state = TurnState.Failed))) { fail() }
        val d = Dialogue("设定", listOf(past), "好", tools)
        for (model in listOf(null, "model")) {
            val schema = d.payload(model).getValue("tools").toString()
            assertTrue("propose_memory" in schema && "search_memory" !in schema)
            assertTrue("search_memory" in d.copy(history = listOf(past.copy(reply = "…"))).payload(model).toString())
            assertFalse("tools" in d.copy(tools = null).payload(model))
        }
        var count = 0
        assertTrue(runCatching {
            RoleplayClient.exchange("t", d) { _, _, calls ->
                count++
                readDialogue(events(start, args, stop, done), false, calls) { fail() }
            }
        }.isFailure)
        assertEquals(1, count)
    }

    @Test fun plainResponsesCostOneRequestAndCancellationPreventsContinuation() = runBlocking {
        var count = 0
        val d = Dialogue("设定", emptyList(), "好", DialogueTools(session, emptyList()) { fail() })
        RoleplayClient.exchange("t", d) { _, _, calls ->
            count++
            readDialogue(events("""{"choices":[{"delta":{"content":"好"},"finish_reason":"stop"}]}""", "[DONE]"),
                true, calls) { assertEquals("好", it) }
        }
        assertEquals(1, count)
        launch {
            RoleplayClient.exchange("t", d) { _, _, calls ->
                count++
                cancel()
                readDialogue(events(start, args, stop, done), false, calls) { fail() }
            }
        }.join()
        assertEquals(2, count)
    }
}
