package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.dialogueProvider
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.*

@Composable internal fun DirectPanel(c: DeskContext) {
    val b = c.book
    val rooms = c.studio.direct.filter { it.at.line == b.selected }
    var selected by remember(rooms.size) { mutableStateOf(rooms.lastOrNull()?.id) }
    Small(tr(R.string.mt_direct_hint))
    Actions {
        for ((i, room) in rooms.withIndex()) Pick("${i + 1} · ${room.name} · ${room.at.event.title}",
            selected == room.id, "direct-${room.id}") { selected = room.id }
    }
    rooms.find { it.id == selected }?.let { chat -> key(chat.id) { DirectConversation(c, chat) } }
    var creating by remember(rooms.size) { mutableStateOf(rooms.isEmpty()) }
    if (rooms.isNotEmpty()) Pick(tr(R.string.mt_direct_start),creating,"new-direct") { creating=!creating }
    if (!creating) return
    Section(tr(R.string.mt_direct_start))
    var event by remember { mutableStateOf(c.event) }
    EventPicks(c.line, c.main, event, "direct-event") { event = it }
    val at = event ?: return
    val frame = remember(b) { b.studio.replay(b) }
    val people = remember(b, c.main, at, c.live) { b.localNames(c.main,c.line, at, c.live).filterKeys { id ->
        val body = b.sceneBody(BodyRef(c.line.history, id))
        frame.location(body) == c.line.history && frame[body].controller != null
    } }
    var who by remember(at) { mutableStateOf<String?>(null) }
    ChoiceList("direct-person",people.toList(),setOfNotNull(who)) { who=it }
    val id = who ?: return
    val name = people[id] ?: return
    Apply(R.string.mt_direct_start, "direct-open", !c.busy) {
        c.commit { b.startDirect(c.main, Focus(b.selected, at), id, name) }
    }
}

@Composable private fun DirectConversation(c: DeskContext, chat: DirectScene) {
    val b = c.book
    var count by remember(chat.id) { mutableIntStateOf(6) }
    if (chat.exchanges.size>count) TextButton(tr(R.string.mt_more_history,chat.exchanges.size-count),{count+=12})
    for (turn in chat.exchanges.takeLast(count)) StudioCard {
        if (turn.privateOnly) Small(tr(R.string.mt_direct_private))
        Text("✎ · " + turn.question)
        Text(chat.name + " · " + turn.reply)
    }
    if (!remember(b, c.main) { chat.available(b, c.main) } ||
        b.localNames(c.main,c.line, chat.at.event, c.live)[chat.body.id] != chat.name)
        return Small(tr(R.string.mt_direct_gone))
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val session by c.vm.session.collectAsStateWithLifecycle()
    var input by remember(chat) { mutableStateOf("") }
    var reply by remember(chat) { mutableStateOf("") }
    var reviewing by remember(b, c.main, config, session?.userId) { mutableStateOf(false) }
    if (!reviewing) {
        Input(input, tr(R.string.mt_direct_question), "direct-input") { if (it.length <= RoleplayPrompt.MAX_INPUT) input = it }
        Input(reply, tr(R.string.mt_direct_answer), "direct-reply") { if (it.length <= RoleplayPrompt.MAX_REPLY) reply = it }
        if (reply.isNotBlank()) {
            Apply(R.string.mt_direct_reply, "direct-save", !c.busy && input.isNotBlank()) {
                val question = input
                val answer = reply
                c.vm.projectLines.run(b) { it.saveExchange(it.packet(b), c.main, chat, question, answer, null) }
            }
        } else if (input.isNotBlank() || chat.exchanges.any { !it.privateOnly }) {
            Pick(tr(if (input.isBlank()) R.string.mt_direct_recap else R.string.mt_ask), false, "direct-preview") { reviewing = true }
        }
        return
    }
    key(b, c.main, config, session?.userId) {
        DirectPreview(c, chat, input, config, session?.userId) { reviewing = false }
    }
}

@Composable private fun DirectPreview(c: DeskContext, chat: DirectScene, question: String,
    config: AiConfig.State, account: String?, close: () -> Unit) {
    val b = c.book
    val summary = question.isBlank()
    var grant by remember { mutableStateOf<SceneGrant?>(null) }
    var choices by remember { mutableStateOf(emptyList<SceneGrant>()) }
    var visits by remember { mutableStateOf(listOf(0)) }
    val skip = visits.last()
    var page by remember(skip) { mutableStateOf<MemoryPage?>(null) }
    var shown by remember(grant, skip) { mutableStateOf<Dialogue?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf<List<SuggestedNote>?>(null) }
    val scope = rememberCoroutineScope()
    fun TimePacket.request(choice: SceneGrant?) = if (summary) requireNotNull(summaryPage(c.main, chat, skip)).request()
        else directRequest(c.main, chat, question, choice)
    LaunchedEffect(grant, c.live, skip) {
        val choice = grant
        shown = null
        choices = emptyList()
        failed = false
        try {
            val snapshot = c.vm.projectLines.packet(b)
            if (summary) {
                val selected = withContext(Dispatchers.Default) { requireNotNull(snapshot.summaryPage(c.main, chat, skip)) }
                page = selected
                shown = selected.request()
            } else {
                choices = withContext(Dispatchers.Default) { snapshot.options(c.main, chat) }
                shown = withContext(Dispatchers.Default) { snapshot.request(choice) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    TextButton(tr(R.string.label_cancel), close)
    if (failed) Small(tr(R.string.mt_error))
    if (choices.isNotEmpty()) {
        Small(tr(R.string.mt_loan_hint))
        for (entry in choices) Pick(entry.note.fact.text, grant == entry, "direct-loan-${entry.note.id}") {
            if (!busy) grant = entry.takeUnless { it == grant }
        }
    }
    val preview = shown ?: return
    page?.let { selected ->
        Section(tr(R.string.rp_digest_range, selected.start, selected.end, selected.total))
        if (selected.shortened) Small(tr(R.string.rp_digest_clip))
        if (selected.start > 1 || visits.size > 1) Actions {
            TextButton(tr(R.string.rp_digest_older), { visits = visits + (skip + selected.turns.size); notes = null },
                enabled = !busy && selected.start > 1 && selected.turns.isNotEmpty())
            TextButton(tr(R.string.rp_digest_newer), { visits = visits.dropLast(1); notes = null },
                enabled = !busy && visits.size > 1)
        }
    }
    Small(preview.system)
    for (turn in preview.history) Small(turn.input + "\n" + turn.reply)
    Small(preview.input)
    notes?.let { result ->
        if (result.isEmpty()) Small(tr(R.string.mt_slice_none))
        for (item in result) {
            Text(item.text)
            Small(tr(R.string.rp_digest_sources, item.sources.joinToString()))
        }
        return
    }
    val provider = dialogueProvider(config, account) ?: return Small(tr(R.string.hub_unavailable))
    Small(tr(R.string.hub_cost, provider, 0))
    Apply(if (summary) R.string.mt_direct_summary else R.string.mt_direct_send, "direct-send", !busy && !c.busy) {
        val choice = grant
        busy = true
        failed = false
        scope.launch {
            try {
                val current = c.vm.projectLines.packet(b)
                val actual = withContext(Dispatchers.Default) { current.request(choice) }
                fun unchanged() = c.vm.currentProjectId.value == b.projectId && c.vm.timeline.value == c.main &&
                    c.vm.session.value?.userId == account && AiConfig.state.value == config && choice == grant &&
                    c.vm.projectLines.state.value.book == b
                check(actual == preview && unchanged())
                val output = StringBuilder()
                val state = RoleplayClient.send(c.vm.getApplication<OcApp>(), config, account, newId(), actual) {
                    output.append(it)
                    require(output.length <= RoleplayPrompt.MAX_REPLY)
                }
                check(state == TurnState.Complete && output.isNotBlank())
                check(current == c.vm.projectLines.packet(b) && unchanged())
                if (summary) notes = withContext(Dispatchers.Default) {
                    requireNotNull(current.summaryPage(c.main, chat, skip)).suggestions(output.toString())
                } else c.vm.projectLines.run(b, close) {
                    it.saveExchange(current, c.main, chat, question, output.toString(), choice)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { grant = null; busy = false }
        }
    }
}
