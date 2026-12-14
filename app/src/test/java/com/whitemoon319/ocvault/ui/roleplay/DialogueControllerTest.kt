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
    @Test fun quotedRepliesStayBoundedWithoutSplittingEmoji() {
        val quoted = quoteReply("甲", "早\n  安" + "🌙".repeat(800))
        assertTrue(quoted.startsWith("> 甲 · 早 安"))
        assertTrue(quoted.endsWith("…\n"))
        assertTrue(quoted.length < RoleplayPrompt.MAX_INPUT)
        assertEquals(quoted, quoted.toByteArray().decodeToString())
    }

    private val session = RoleplaySession("s", "p", "a", SliceAnchor(Stamp(year = 8)),
        Timeline.DEFAULT_ERA, Persona("甲", null, emptyList(), ""), 1)
    private val chat = Transcript(session, emptyList(), false)
    private val pending = RoleplayTurn("turn", "p", "s", 1, 2, "早")
    private val config = AiConfig.State()
    private val disk = mutableMapOf<String, String>()
    private fun storage() = ReplyRecovery(disk::get) { key, value ->
        if (value == null) disk.remove(key) else disk[key] = value
    }

    @Test fun memoryRequestIsExclusiveAndNeverCreatesATurn() = runBlocking {
        val full = chat.copy(turns = listOf(pending.copy(reply = "好", state = TurnState.Complete)))
        val page = session.memoryPage(full.turns, 0)!!
        var calls = 0
        var current = true
        val controller = DialogueController(this, { _, _ -> error("insert") }, { _, _, _, _ -> error("write") },
            current = { current && it == full }) { _, _, _, request, append ->
            calls++
            assertNull(request.tools)
            if (calls == 1) awaitCancellation()
            if (calls == 3) current = false
            append("""[{"field":"pinned","text":"好","sources":[1]}]""")
            TurnState.Complete
        }
        val running = launch { controller.summarize(full, page, config, null) }
        while (calls == 0) yield()
        assertTrue(controller.active.value!!.summarizing)
        assertFalse(controller.send(full, "不能并发", config, null))
        assertTrue(runCatching { controller.summarize(full, page, config, null) }.isFailure)
        controller.stop(controller.active.value!!)
        running.join()
        assertTrue(running.isCancelled)
        assertNull(controller.active.value)
        assertEquals("好", controller.summarize(full, page, config, null).single().text)
        repeat(2) { assertTrue(runCatching { controller.summarize(full, page, config, null) }.isFailure) }
        assertEquals(3, calls)
        assertNull(controller.active.value)
        assertEquals(SessionMemory(), full.session.memory)
    }

    @Test fun failedSaveCanBeRecoveredWithoutPayingAgain() = runBlocking {
        var requests = 0
        val controller = DialogueController(this, { _, _ -> pending }, { _, _, _, _ -> false }, storage()) {
            _, _, _, _, append ->
            requests++
            append("完整回应")
            TurnState.Complete
        }
        controller.send(chat, "早", config, null)
        assertEquals(409, controller.finished().error)
        val reopened = DialogueController(this, { _, _ -> error("unexpected insert") }, { _, turn, text, end ->
            assertEquals(pending, turn)
            assertEquals("完整回应", text)
            assertEquals(TurnState.Complete, end)
            true
        }, storage()) { _, _, _, _, _ -> error("unexpected request") }
        val history = chat.copy(turns = listOf(pending))
        assertNull(reopened.checkpoint(pending.copy(input = "已改")))
        assertFalse(reopened.restoreReply(history.copy(blocked = true), pending))
        val other = session.copy(persona = session.persona.copy(scene = "changed"))
        assertFalse(reopened.restoreReply(history.copy(session = other), pending))
        assertFalse(SavedReply(pending, "old", TurnState.Complete).matches(session))
        assertTrue(reopened.restoreReply(history.copy(session = session.organized("new", true)), pending))
        assertFalse(reopened.restoreReply(history, pending))
        assertTrue(disk.isEmpty())
        assertEquals(1, requests)
    }

    @Test fun interruptedCheckpointIsNeverCompleteAndNormalStopClearsIt() = runBlocking {
        val ready = CompletableDeferred<Unit>()
        val checkpoints = ReplyRecovery(disk::get) { key, value ->
            if (value == null) disk.remove(key) else {
                disk[key] = value
                ready.complete(Unit)
            }
        }
        val controller = DialogueController(this, { _, _ -> pending }, { _, _, _, _ -> true }, checkpoints) {
            _, _, _, _, append ->
            append("前半句")
            awaitCancellation()
        }
        controller.send(chat, "早", config, null)
        withTimeout(5000) { ready.await() }
        val saved = storage().load(pending)!!
        assertEquals("前半句", saved.text)
        assertEquals(TurnState.Stopped, saved.state)
        assertFalse(controller.restoreReply(chat.copy(turns = listOf(pending)), pending))
        controller.stop(controller.active.value!!)
        assertNull(controller.finished().error)
        assertTrue(disk.isEmpty())
    }

    private suspend fun DialogueController.finished() = withTimeout(5000) {
        active.first { it?.busy == false }!!
    }

    @Test fun proposalsRemainLocalAndBoundToSavedReplyUntilReviewed() = runBlocking {
        val suggestion = MemoryProposal(MemoryField.attitude, "有些信任")
        val enabled = chat.copy(session = session.copy(memoryTools = true))
        for (status in listOf(TurnState.Complete, TurnState.Truncated, TurnState.Failed)) {
            val controller = DialogueController(this, { _, _ -> pending }, { s, _, text, _ ->
                assertEquals(SessionMemory(), s.memory)
                assertEquals("正文", text)
                true
            }, storage()) { _, _, _, dialogue, append ->
                append("前言")
                dialogue.tools!!.onResult(ToolResult(null, suggestion))
                append("正文")
                status
            }
            assertTrue(controller.send(enabled, "早", config, null, true))
            assertEquals("正文", controller.finished().text)
            val turn = pending.copy(state = status, reply = "正文")
            assertNull(storage().suggestion(turn.copy(sessionId = "别场")))
            assertNull(storage().suggestion(turn.copy(reply = "改写")))
            if (status == TurnState.Complete) {
                assertEquals(suggestion, storage().suggestion(turn))
                controller.dismiss(turn)
            }
            assertTrue(disk.isEmpty())
        }
    }

    @Test fun lookupAndMemoryRequireIndependentConsent() = runBlocking {
        val frozen = session.copy(template = 4, memoryTools = true,
            lookup = listOf(Detail(TraitKind.World, "城", "背景", "w")))
        val options = mutableListOf<Pair<Boolean, Boolean>>()
        val controller = DialogueController(this, { _, _ -> pending }, { _, _, _, _ -> true }) {
            _, _, _, d, append ->
            assertFalse("背景" in d.system.substringAfter("本人资料 "))
            val tools = d.tools
            options += (tools?.memory == true) to !tools?.available.isNullOrEmpty()
            append("好")
            TurnState.Complete
        }
        val modes = listOf(false to false, true to false, false to true, true to true)
        for ((memory, lookup) in modes) {
            controller.send(chat.copy(session = frozen), "早", config, null, memory, lookup)
            assertNull(controller.finished().error)
        }
        assertEquals(modes, options)
    }

    @Test fun toolsRequireBothSessionChoiceAndSendConsent() = runBlocking {
        var requests = 0
        val controller = DialogueController(this, { _, _ -> pending }, { _, _, _, _ -> true }) {
            _, _, _, d, append ->
            assertNull(d.tools)
            requests++
            append("好")
            TurnState.Complete
        }
        controller.send(chat, "早", config, null, true)
        controller.finished()
        controller.send(chat.copy(session = session.copy(memoryTools = true)), "早", config, null)
        controller.finished()
        assertEquals(2, requests)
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
        controller.stop(controller.active.value!!.copy(sessionId = "other"))
        assertFalse(controller.send(chat, "再发", config, null))
        controller.stop(controller.active.value!!)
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
        controller.stop(controller.active.value!!)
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
        assertFalse(controller.send(chat.copy(archived = true), "早", config, null))
        assertTrue(controller.send(chat, "早", config, null))
        assertNull(controller.finished().error)
        assertTrue(controller.send(chat, "过时", config, null))
        assertEquals(409, controller.finished().error)
        assertTrue(controller.send(chat.copy(turns = saved.toList()), "晚", config, null))
        assertNull(controller.finished().error)
        assertEquals(2, calls)
        assertEquals(listOf("答早", "答晚"), saved.map { it.reply })
    }

    @Test fun memoryRequestSurvivesObserverCancellationAndOnlyRunsOnce() = runBlocking {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val request = MemoryRequest(owner)
            val output = CompletableDeferred<List<SuggestedNote>>()
            var calls = 0
            val observer = launch {
                request.start("original") { calls++; output.await() }
                awaitCancellation()
            }
            while (calls == 0) yield()
            observer.cancelAndJoin()
            assertTrue(request.state.value!!.running)
            request.start("duplicate") { error("duplicate") }
            output.complete(listOf(SuggestedNote(MemoryField.pinned, "remember", listOf(1))))
            val finished = withTimeout(5000) { request.state.first { it?.notes != null }!! }
            assertEquals(1, calls)
            assertEquals("original", finished.fingerprint)
            assertEquals("remember", finished.notes!!.single().text)
            request.consume(finished)
            assertNull(request.state.value)
            request.start("cancel") { awaitCancellation() }
            yield()
            request.stop()
            withTimeout(5000) { request.state.first { it == null } }
            assertNull(request.state.value)
        } finally {
            owner.cancel()
        }
    }

    @Test fun rotatingWhileCreatingDoesNotInsertTwiceOrLoseNavigation() = runBlocking {
        val request = OpeningRequest(this)
        val committed = CompletableDeferred<Boolean>()
        var inserts = 0
        val firstScreen = launch {
            request.submit("s") { inserts++; committed.await() }
            awaitCancellation()
        }
        while (inserts == 0) yield()
        firstScreen.cancelAndJoin()
        request.submit("duplicate") { inserts++; true }
        committed.complete(true)
        withTimeout(5000) { request.state.first { it.created != null } }
        request.submit("other") { inserts++; true }
        assertEquals("s", request.state.value.created)
        assertEquals(1, inserts)
    }

    @Test fun oldStopConfirmationCannotCancelNextRequestInSameSession() = runBlocking {
        val controller = DialogueController(this, { _, _ -> pending }, { _, _, _, _ -> true }) {
            _, _, _, _, append -> append("ok"); awaitCancellation()
        }
        assertTrue(controller.send(chat, "1", config, null))
        val first = controller.active.value!!
        withTimeout(5000) { controller.active.first { it?.text == "ok" } }
        controller.stop(first)
        controller.finished()
        assertTrue(controller.send(chat, "2", config, null))
        val second = withTimeout(5000) { controller.active.first { it?.text == "ok" }!! }
        controller.stop(first)
        yield()
        assertTrue(controller.active.value!!.busy)
        controller.stop(second)
        controller.finished()
        Unit
    }

    @Test fun deletedTurnRejectsLateCheckpointsUntilRestored() {
        val checkpoints = storage()
        checkpoints.save(pending, "draft", "cast")
        checkpoints.updateDeleted(listOf(pending.id))
        checkpoints.save(pending, "late", "cast")
        assertNull(checkpoints.load(pending))
        checkpoints.updateDeleted(emptyList())
        checkpoints.save(pending, "restored", "cast")
        assertEquals("restored", checkpoints.load(pending)?.text)
    }
}
