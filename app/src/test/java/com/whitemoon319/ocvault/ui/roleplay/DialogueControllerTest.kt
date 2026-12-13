package com.whitemoon319.ocvault.ui.roleplay

import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.roleplay.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class DialogueControllerTest {
    private val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 8)),
        Timeline.DEFAULT_ERA, Persona("甲", null, emptyList(), ""), 1)
    private val chat = Transcript(session, emptyList(), false)
    private val pending = RoleplayTurn("turn", "p", "s", 1, 2, "早")
    private val config = AiConfig.State()
    private suspend fun DialogueController.finished() = withTimeout(5000) {
        active.first { it?.busy == false }!!
    }

    @Test fun stoppingRetainsPartialTextAndRejectsDoubleSubmission() = runBlocking {
        val saved = mutableListOf<RoleplayTurn>()
        val controller = DialogueController(this, { _, _ -> pending }, { _, turn, text, state ->
            yield()
            saved.add(turn.copy(reply = text, state = state))
        }) { _, _, _, _, append ->
            append("你")
            append("好")
            awaitCancellation()
        }
        assertTrue(controller.send(chat, "早", config, null))
        withTimeout(5000) { controller.active.first { it?.text == "你好" } }
        controller.stop("other")
        assertFalse(controller.send(chat, "再发", config, null))
        controller.stop("s")
        assertNull(controller.finished().error)
        assertEquals(listOf(pending.copy(reply = "你好", state = TurnState.Stopped)), saved)
    }

    @Test fun stoppingDuringInsertDoesNotStartARequest() = runBlocking {
        val inserting = CompletableDeferred<Unit>()
        val commit = CompletableDeferred<Unit>()
        var state: TurnState? = null
        val controller = DialogueController(this, { _, _ ->
            inserting.complete(Unit)
            commit.await()
            pending
        }, { _, _, _, end -> state = end; true }) { _, _, _, _, _ -> error("unexpected request") }
        controller.send(chat, "早", config, null)
        withTimeout(5000) { inserting.await() }
        controller.stop("s")
        commit.complete(Unit)
        assertNull(controller.finished().error)
        assertEquals(TurnState.Stopped, state)
    }

    @Test fun staleHistoryBlocksTransportAndCompletedTurnsResumeInOrder() = runBlocking {
        val saved = mutableListOf<RoleplayTurn>()
        var calls = 0
        val controller = DialogueController(this, { current, input ->
            if (current.turns != saved) null else pending.copy(id = "t${saved.size}", input = input)
        }, { _, turn, text, state ->
            saved.add(turn.copy(reply = text, state = state))
        }) { _, _, _, request, append ->
            calls++
            assertEquals(saved, request.history)
            append("答" + request.input)
            TurnState.Complete
        }
        assertFalse(controller.send(chat.copy(blocked = true), "早", config, null))
        assertTrue(controller.send(chat, "早", config, null))
        assertNull(controller.finished().error)
        assertTrue(controller.send(chat, "过时", config, null))
        assertEquals(409, controller.finished().error)
        assertTrue(controller.send(chat.copy(turns = saved.toList()), "晚", config, null))
        assertNull(controller.finished().error)
        assertEquals(2, calls)
        assertEquals(listOf("答早", "答晚"), saved.map { it.reply })
    }
}
