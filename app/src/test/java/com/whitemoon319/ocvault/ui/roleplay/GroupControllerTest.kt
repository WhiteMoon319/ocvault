package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.data.ai.*
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class GroupControllerTest {
    private val ids = listOf("甲", "乙", "丙")
    private val room = GroupRoom("meeting_01", "project_01", "会盟", SliceAnchor(Stamp(year = 630)), Timeline.DEFAULT_ERA,
        ids.map { GroupMember(it, it, null, emptyList(), "$it 的私注") }, ids.toSet(), "旁白", 1)
    private val chat = GroupThread(room, emptyList())
    private val config = AiConfig.State()
    private val begin: suspend (GroupThread, String, String?) -> GroupLine? = { thread, id, ref ->
        thread.newLine(GroupAction.Speech, id, replyTo = ref)
    }
    private suspend fun GroupController.done() = withTimeout(3000) { active.first { it?.busy == false }!! }

    @Test fun orderIsFiniteAndLateCallbacksCannotAlterTheNextSpeaker() = runBlocking {
        val history = mutableListOf<GroupLine>()
        var late: ((String) -> Unit)? = null
        val controller = GroupController(this, begin, { pending, text, state ->
            history.add(pending.copy(text = text, state = state))
        }) { _, _, _, request, append ->
            val index = history.size
            late?.invoke("迟到回包")
            late = append
            assertTrue("${ids[index]} 的私注" in request.system)
            assertTrue(history.all { it.text in request.input })
            assertNull(request.tools)
            append("发言$index")
            TurnState.Complete
        }
        assertFalse(controller.start(chat, ids + ids.first(), null, config, null))
        assertFalse(controller.start(chat, listOf("无授权"), null, config, null))
        assertTrue(controller.start(chat, ids, null, config, null))
        assertFalse(controller.start(chat, ids, null, config, null))
        assertFalse(controller.done().failed)
        late?.invoke("重复完成")
        assertEquals(ids, history.map { it.speaker })
        assertEquals(3, history.map { it.id }.distinct().size)
        assertEquals(listOf("发言0", "发言1", "发言2"), history.map { it.text })
        assertFalse(controller.active.value!!.busy)
    }

    @Test fun stopSecondSpeakerThenExplicitlyResumeOnlyThatPerson() = runBlocking {
        for (custom in listOf(false, true)) {
            val lines = mutableListOf<GroupLine>()
            val calls = mutableListOf<String>()
            val started = CompletableDeferred<Unit>()
            val controller = GroupController(this, begin, { line, text, state ->
                lines.add(line.copy(text = text, state = state))
            }) { cfg, _, id, request, append ->
                assertEquals(custom, cfg.useOwnKey)
                calls.add(id)
                if (calls.size == 2) {
                    append("半句话")
                    started.complete(Unit)
                    awaitCancellation()
                }
                assertFalse("半句话" in request.input)
                append("完整回应")
                TurnState.Complete
            }
            val provider = config.copy(useOwnKey = custom)
            assertTrue(controller.start(chat, ids, null, provider, null))
            withTimeout(3000) { started.await() }
            controller.stop(controller.active.value!!)
            assertTrue(controller.done().failed)
            assertEquals(listOf(TurnState.Complete, TurnState.Stopped), lines.map { it.state })
            assertEquals("半句话", lines[1].text)
            assertEquals(2, calls.size)
            assertTrue(controller.start(chat.copy(lines = lines.toList()), listOf("乙"), null, provider, null))
            assertFalse(controller.done().failed)
            assertEquals(listOf("甲", "乙", "乙"), lines.map { it.speaker })
            assertEquals(3, calls.distinct().size)
        }
    }

    @Test fun duplicateFinishOrBrokenStreamNeverStartsAnotherCall() = runBlocking {
        for (custom in listOf(false, true)) for (duplicate in listOf(false, true)) {
            var calls = 0
            val states = mutableListOf<TurnState>()
            val controller = GroupController(this, begin, { _, _, state -> states.add(state) }) { _, _, id, request, append ->
                RoleplayClient.exchange(id, request) { _, _, tools ->
                    calls++
                    assertNull(tools)
                    val chunk = if (custom) """{"choices":[{"delta":{"content":"半句"},"finish_reason":"stop"}]}"""
                        else """{"type":"message_delta","delta":{"stop_reason":"end_turn"}}"""
                    val stream = Buffer().writeUtf8("data: $chunk\n\n".repeat(if (duplicate) 2 else 1))
                    readDialogue(stream, custom, append = append)
                }
            }
            assertTrue(controller.start(chat, ids, null, config.copy(useOwnKey = custom), null))
            assertTrue(controller.done().failed)
            assertEquals(1, calls)
            assertEquals(listOf(TurnState.Failed), states)
        }
    }

    @Test fun saveFailureRestoresOnlyTheMatchingPendingRecordWithoutRebilling() = runBlocking {
        val disk = mutableMapOf<String, String>()
        fun recovery() = GroupRecovery(disk::get) { key, value -> if (value == null) disk.remove(key) else disk[key] = value }
        lateinit var pending: GroupLine
        var calls = 0
        val controller = GroupController(this, begin, { line, _, _ -> pending = line; false }, recovery()) { _, _, _, _, append ->
            calls++
            append("已收到")
            TurnState.Complete
        }
        controller.start(chat, ids, null, config, null)
        assertTrue(controller.done().failed)
        val reopened = GroupController(this, begin, { line, text, state ->
            line == pending && text == "已收到" && state == TurnState.Complete
        }, recovery()) { _, _, _, _, _ -> error("unexpected request") }
        assertNull(reopened.checkpoint(pending.copy(audience = setOf("甲"))))
        assertTrue(reopened.resolveInterrupted(pending))
        assertTrue(disk.isEmpty())
        assertEquals(1, calls)
    }

    @Test fun earlyStopAndChangedPermissionsMakeNoRequests() = runBlocking {
        var calls = 0
        val controller = GroupController(this, { _, _, _ -> null }, { _, _, _ -> false }) { _, _, _, _, _ ->
            calls++
            TurnState.Complete
        }
        assertTrue(controller.start(chat, ids, null, config, null))
        controller.stop(controller.active.value!!)
        assertTrue(controller.done().failed)
        assertTrue(controller.start(chat, ids, null, config, null))
        assertTrue(controller.done().failed)
        assertEquals(0, calls)
    }

    @Test fun completedCheckpointSurvivesRemoteStopBeforeRecovery() = runBlocking {
        val disk = mutableMapOf<String, String>()
        val recovery = GroupRecovery(disk::get) { key, value -> if (value == null) disk.remove(key) else disk[key] = value }
        val pending = chat.newLine(GroupAction.Speech, ids.first())
        val stopped = pending.copy(state = TurnState.Stopped)
        recovery.save(pending, "部分", TurnState.Stopped)
        assertNull(recovery.load(stopped))
        recovery.save(pending, "完整", TurnState.Complete)
        val controller = GroupController(this, begin, { request, text, state ->
            request == pending && text == "完整" && state == TurnState.Complete
        }, recovery) { _, _, _, _, _ -> error("must never bill again") }
        assertFalse(controller.resolveInterrupted(stopped.copy(audience = setOf(ids.first()))))
        assertTrue(controller.resolveInterrupted(stopped))
        assertFalse(controller.resolveInterrupted(stopped))
        assertTrue(disk.isEmpty())
    }

    @Test fun restoredGrantsRequireSameOrderedContentAndDate() {
        val details = listOf(Detail(TraitKind.Role, "使者"), Detail(TraitKind.Field, "城池", "北境"))
        val cast = Casting(room.projectId, ids.first(), room.anchor, room.era, ids.first(), null, details, emptyList())
        val key = cast.grantKey()
        assertEquals(key, cast.copy().grantKey())
        assertNotEquals(key, cast.copy(options = details.reversed()).grantKey())
        assertNotEquals(key, cast.copy(options = details.map { it.copy(text = "改写") }).grantKey())
        assertNotEquals(key, cast.copy(anchor = room.anchor.copy(before = true)).grantKey())
        assertNotEquals(key, cast.copy(ocId = ids[1]).grantKey())
    }
}
