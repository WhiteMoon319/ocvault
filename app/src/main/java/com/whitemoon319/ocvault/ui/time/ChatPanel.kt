package com.whitemoon319.ocvault.ui.time

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.OcApp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.ai.RoleplayClient
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.data.roleplay.TurnState
import com.whitemoon319.ocvault.data.time.*
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.*

@Composable internal fun ChatPanel(c: DeskContext) {
    val b = c.book
    Small(tr(R.string.mt_privacy))
    val rooms = c.studio.chats.filter { it.at.line == b.selected }
    var active by remember(rooms.size) { mutableStateOf(rooms.lastOrNull()?.room?.id) }
    ChoiceList("room",rooms.map { it.room.id to it.room.title },setOfNotNull(active)) { active=it }
    rooms.find { it.room.id == active }?.let { key(it.room.id) { Conversation(c, it) } }
    var creating by remember(rooms.size) { mutableStateOf(rooms.isEmpty()) }
    if (rooms.isNotEmpty()) Pick(tr(R.string.mt_open),creating,"new-group") { creating=!creating }
    if (!creating) return
    var at by remember { mutableStateOf(c.event) }
    var title by remember(rooms.size) { mutableStateOf("") }
    var cast by remember(rooms.size) { mutableStateOf(emptySet<String>()) }
    Section(tr(R.string.mt_open))
    EventPicks(c.line, c.main, at, "chat-event") { at = it }
    Input(title, tr(R.string.mt_room), "room-name") { if (it.length <= 80) title = it }
    val frame = remember(b) { b.studio.replay(b) }
    val present = remember(b, c.main, c.live, at) { at?.let { b.localNames(c.main,c.line, it, c.live) }.orEmpty() }
    val eligible = present.filterKeys { id ->
        val body = b.sceneBody(BodyRef(c.line.history, id))
        frame[body].controller != null && frame.location(body) == c.line.history
    }
    if (eligible.size<2) return Small(tr(R.string.mt_missing_cast))
    ChoiceList("member",eligible.toList(),cast,true) { cast=cast.flip(it) }
    if (cast.size < 2) Small(tr(R.string.mt_missing_cast))
    val event = at
    val members = eligible.filterKeys { it in cast }
    Apply(R.string.mt_open, "open-room", !c.busy && members.size >= 2 && title.isNotBlank() && event != null) {
        if (event != null) c.commit { b.openChat(c.main, Focus(b.selected, event), members, title) }
    }
}

@Composable private fun Conversation(c: DeskContext, chat: LineChat) {
    val b = c.book
    val room = chat.room
    Section(room.title + " · " + chat.at.event.caption(c.line.axis(c.main)))
    var count by remember(room.id) { mutableIntStateOf(8) }
    if (chat.lines.size > count) TextButton(tr(R.string.mt_more_history,chat.lines.size-count),{count+=16})
    for (line in chat.lines.takeLast(count)) StudioCard {
        Small(line.label(room))
        Text(line.text)
    }
    val available = remember(b, c.main, c.live, chat.at) { b.localNames(c.main,c.line, chat.at.event, c.live) }
    if (!chat.validNow(b, c.main) || !available.keys.containsAll(room.ids)) return Small(tr(R.string.mt_expired))
    var who by remember { mutableStateOf(room.members.first().ocId) }
    Small(tr(R.string.mt_speaker))
    ChoiceList("speaker",room.ids.map { it to room.displayName(it) },setOf(who)) { who=it }
    if (who in c.line.round?.memories.orEmpty() && chat.identities[who] == BodyRef(c.line.history, who).nativeMind) {
        TextButton(tr(if (who in chat.grants) R.string.mt_revoke else R.string.mt_allow), {
            val changed = chat.copy(grants = chat.grants.flip(who))
            c.commit { b.updateChat(chat, changed) }
        })
    }
    val drafts = remember(room.id) { mutableStateMapOf<String,String>() }
    val text = drafts[who].orEmpty()
    Input(text, tr(R.string.mt_say), "speech") { if (it.length <= 2000) drafts[who] = it }
    Apply(R.string.mt_save, "speak", !c.busy && text.isNotBlank()) {
        val speaker = who
        val line = text
        c.vm.projectLines.run(b, { if (drafts[speaker] == line) drafts.remove(speaker) }) {
            it.applyChange(b, c.main, b.say(c.main, chat, speaker, line))
        }
    }
    val config by AiConfig.state.collectAsStateWithLifecycle()
    var preview by remember(who, b, c.main, config) { mutableStateOf(false) }
    Pick(tr(R.string.mt_ask), preview, "request") { preview = !preview }
    if (preview) {
        var grant by remember { mutableStateOf<SceneGrant?>(null) }
        var options by remember { mutableStateOf(emptyList<SceneGrant>()) }
        var waiting by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var request by remember(grant) { mutableStateOf<com.whitemoon319.ocvault.data.roleplay.Dialogue?>(null) }
        LaunchedEffect(grant, c.live) {
            val choice = grant
            request = null
            options = emptyList()
            try {
                val current = c.vm.projectLines.packet(b)
                val available = withContext(Dispatchers.Default) { current.options(c.main, chat, who) }
                options = available
                request = withContext(Dispatchers.Default) { current.dialogue(c.main, chat, who, choice) }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
        }
        if (options.isNotEmpty()) {
            Section(tr(R.string.mt_loan))
            Small(tr(R.string.mt_loan_hint))
            for (item in options) Pick(item.note.fact.text, grant == item, "grant-${item.note.id}") {
                if (!waiting) grant = item.takeIf { it != grant }
            }
        }
        if (failed) Small(tr(R.string.mt_error))
        val shown = request ?: return
        Small(shown.system + "\n" + shown.input)
        if (!config.useOwnKey || !config.hasApiKey) return Small(tr(R.string.mt_no_key))
        Small(config.baseUrl + " · " + config.model)
        val scope = rememberCoroutineScope()
        Apply(R.string.mt_send, "send-model", !waiting && !c.busy && text.isBlank()) {
            val speaker = who
            val expected = config
            val selected = grant
            waiting = true
            scope.launch {
                try {
                    val current = c.vm.projectLines.packet(b)
                    check(expected == AiConfig.state.value && c.vm.timeline.value == c.main && c.vm.currentProjectId.value == b.projectId)
                    val fresh = withContext(Dispatchers.Default) { current.dialogue(c.main, chat, speaker, selected) }
                    check(fresh == shown && speaker == who && selected == grant)
                    val output = StringBuilder()
                    val state = RoleplayClient.send(c.vm.getApplication<OcApp>(), expected, null, newId(), fresh) { output.append(it) }
                    check(state == TurnState.Complete && output.isNotBlank() && output.length <= 2000)
                    check(c.vm.projectLines.packet(b) == current && c.vm.currentProjectId.value == b.projectId)
                    if (drafts[speaker].isNullOrEmpty() && speaker == who) drafts[speaker] = output.toString()
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { failed = true }
                finally { grant = null; waiting = false }
            }
        }
    }
}
