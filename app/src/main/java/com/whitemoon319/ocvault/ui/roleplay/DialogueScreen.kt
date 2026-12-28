package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.repo.Transcript
import com.whitemoon319.ocvault.data.repo.RoleplayStore
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun DialogueScreen(vm: VaultViewModel, id: String, onRecast: () -> Unit, onBack: () -> Unit) = key(id) {
    val controller = vm.dialogue
    val observed = remember { vm.roleplay.observe(id).map { true to it } }
    val read by observed.collectAsStateWithLifecycle(false to null)
    val chat = read.second
    val active by controller.active.collectAsStateWithLifecycle()
    val running = active?.takeIf { it.busy }
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val account by vm.session.collectAsStateWithLifecycle()
    var details by rememberSaveable { mutableStateOf(false) }
    var excerpt by rememberSaveable { mutableStateOf<String?>(null) }
    val session = chat?.session
    val savedDialogs = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var reviewing by rememberSaveable { mutableStateOf<String?>(null) }
    // Loading initially yields a null session. Keep explicit opt-outs across recreation.
    var toolsChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var lookupChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val useTools = toolEnabled(session?.memoryTools == true, toolsChoice)
    val useLookup = toolEnabled(!session?.lookup.isNullOrEmpty(), lookupChoice)
    val changes = chat?.takeUnless { it.archived || it.outsideHistory }?.let { observeChanges(vm, it.session) }
    val name = session?.persona?.name?.ifBlank { tr(R.string.label_untitled) } ?: tr(R.string.rp_session)
    Scaffold(contentWindowInsets = WindowInsets(0,0,0,0), containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            DialogueBar(session?.title?.ifBlank { name } ?: name, session?.let {
                if (it.title.isBlank()) moment(it) else name + " · " + moment(it)
            }, onBack) {
                if (session != null) IconButton(onClick = { excerpt = "" }) {
                    Icon(Icons.Outlined.BookmarkBorder, tr(R.string.rp_mem))
                }
                if (session != null) IconButton(onClick = { details = true }) {
                    Icon(Icons.Outlined.Info, tr(R.string.rp_details))
                }
                ChatActions(vm, id, chat, active?.sessionId == id && active?.busy == true)
            }
        }) { pad ->
        val body = Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()
        if (chat == null) {
            Column(body.padding(Spacing.listHorizontal)) {
                Text(tr(if (read.first) R.string.rp_missing else R.string.slice_loading))
                if (running?.sessionId == id) BackgroundGeneration(running, controller)
            }
        } else {
            Column(body) {
                if (running != null && (running.sessionId != id || running.summarizing)) {
                    BackgroundGeneration(running, controller, Modifier.padding(horizontal = Spacing.listHorizontal))
                }
                if (changes?.changed == true && (chat.session.anchor.eventId == null || changes.current?.accepts(chat.session) == true)) {
                    OcTextButtonEx(tr(if (changes.current != null) R.string.rp_diff else R.string.rp_diff_missing),
                        { details = true }, Modifier.fillMaxWidth())
                }
                val canPlay = chat.session.anchor.eventId == null || changes?.current?.accepts(chat.session) == true
                if (!canPlay && changes != null) {
                    Hint(tr(if (changes.boundaryChanged) R.string.point_chat_changed else R.string.point_permissions))
                    Actions {
                        OcTextButtonEx(tr(if (changes.boundaryChanged) R.string.point_reselect else R.string.point_regrant),
                            onRecast, enabled = running == null && !chat.readOnly)
                        TextButton(tr(R.string.rp_details), { details = true })
                    }
                }
                Conversation(chat, active, config, account?.userId, vm.dialogueDrafts, controller, Modifier.weight(1f), onStop = { running?.let(controller::stop) },
                    onPin = { excerpt = it }, reviewing = reviewing, onReview = { reviewing = it },
                    useTools = useTools, setTools = { toolsChoice = it }, store = vm.roleplay,
                    useLookup = useLookup, setLookup = { lookupChoice = it },
                    canPlay = canPlay, onSend = { input -> controller.send(chat, input, config, account?.userId, useTools, useLookup) })
            }
        }
    }
    var organize by rememberSaveable { mutableStateOf(false) }
    if (chat != null) savedDialogs.SaveableStateProvider(id) {
        val review = reviewing
        if (review != null) {
            ProposalEditor(chat, review, controller, active?.busy == true, vm.roleplay) { reviewing = null }
        } else if (organize && !chat.readOnly) {
            MemoryAssistant(vm, chat, config, account?.userId, active?.busy == true) { organize = false }
        } else excerpt?.let {
            MemoryDialog(chat, chat.readOnly || (active?.sessionId == id && active?.busy == true),
                it, { excerpt = null }, vm.roleplay::updateMemory, organize = {
                    excerpt = null
                    organize = true
                })
        }
    }
    if (details && session != null) OcDialog(
        onDismissRequest = { details = false }, title = { Text(tr(R.string.rp_details)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(moment(session))
                Hint(tr(R.string.rp_frozen))
                if (session.memoryTools && !chat.readOnly) {
                    MemoryToolChoice(useTools, active?.busy != true, temporary = true) { toolsChoice = it }
                }
                if (session.lookup.isNotEmpty() && !chat.readOnly) {
                    LookupChoice(session, useLookup, active?.busy != true) { lookupChoice = it }
                }
                changes?.let { diff ->
                    ChangedDetails(session, diff) {
                        details = false
                        onRecast()
                    }
                }
                session.persona.age?.let { Hint(tr(R.string.slice_age, it)) }
                IdentityDetails(session)
                if (session.lookup.isNotEmpty()) SectionTitle(tr(R.string.rp_lookup_always))
                session.persona.details.forEach { DetailText(it, session.identity.contact?.id) }
                if (session.lookup.isNotEmpty()) {
                    SectionTitle(tr(R.string.rp_lookup_mode))
                    session.lookup.forEach { DetailText(it, session.identity.contact?.id) }
                }
            }
        },
        confirmButton = { OcTextButtonEx(tr(R.string.ed_close), { details = false }) },
    )
}

@Composable
internal fun dialogueProvider(config: AiConfig.State, account: String?): String? {
    val host = if (config.useOwnKey) AiConfig.chatEndpoint(config.baseUrl).toHttpUrlOrNull()?.host else null
    return if (config.useOwnKey) {
        if (host != null && config.hasApiKey && config.model.isNotBlank()) "$host · ${config.model}" else null
    } else if (account != null) tr(R.string.slice_lint_builtin) else null
}

@Composable
internal fun BackgroundGeneration(
    running: Generation, controller: DialogueController, modifier: Modifier = Modifier,
) {
    var confirming by remember(running.requestId) { mutableStateOf(false) }
    val message = tr(if (running.summarizing) R.string.rp_digest_busy else R.string.rp_active_request)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Hint(message) }
        OcTextButtonEx(tr(R.string.rp_stop), { confirming = true })
    }
    if (confirming) OcDialog(
        onDismissRequest = { confirming = false },
        title = { Text(tr(R.string.rp_confirm_stop)) },
        text = { Text(message) },
        confirmButton = { OcTextButtonEx(tr(R.string.rp_stop), {
            confirming = false
            controller.stop(running)
        }, contentColor = MaterialTheme.colorScheme.error) },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirming = false }) },
    )
}

@Composable
private fun Conversation(
    chat: Transcript, active: Generation?, config: AiConfig.State, account: String?,
    drafts: DialogueDrafts, controller: DialogueController, modifier: Modifier,
    useTools: Boolean, setTools: (Boolean) -> Unit,
    useLookup: Boolean, setLookup: (Boolean) -> Unit,
    store: RoleplayStore, reviewing: String?, onReview: (String) -> Unit,
    onStop: () -> Unit, onPin: (String) -> Unit, canPlay: Boolean, onSend: (String) -> Boolean,
) {
    val session = chat.session
    val mine = active?.takeIf { it.sessionId == session.id && !it.summarizing }
    val busy = active?.busy == true
    if (chat.archived || chat.outsideHistory) {
        Column(modifier) {
            History(chat, mine, controller, busy, false, {}, {}, store, Modifier.weight(1f), null, {})
            Row(Modifier.fillMaxWidth().padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Hint(tr(if (chat.archived) R.string.rp_archived else R.string.mt_main_scope)) }
                if (mine?.busy == true) OcTextButtonEx(tr(R.string.rp_stop), onStop)
            }
        }
        return
    }
    val history = remember(chat) { RoleplayPrompt.history(session, chat.turns) }
    val provider = dialogueProvider(config, account)
    val input = drafts[session.id]
    var rejected by remember(input) { mutableStateOf(false) }
    DisposableEffect(session.id) { onDispose { drafts.flush(session.id) } }
    // Provider changes, restarts and new snapshots require explicit confirmation again.
    var confirmed by remember(session, config, account, useTools, useLookup, canPlay) { mutableStateOf(false) }
    var confirming by remember(session, config, account, chat.turns, canPlay) { mutableStateOf(false) }
    val inserting = mine?.busy == true && mine.turnId == null
    fun submit() {
        if (canPlay && input.isNotBlank() && !chat.blocked && provider != null && !busy && onSend(input.trim())) {
            confirmed = true
        }
        confirming = false
    }
    Column(modifier) {
        History(chat, mine, controller, busy, !inserting && input.isEmpty(), { drafts.edit(session.id, it) }, onPin, store, Modifier.weight(1f), reviewing, onReview)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.listHorizontal, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            when {
                chat.blocked -> Text(tr(R.string.rp_conflict), color = MaterialTheme.colorScheme.error)
                busy && mine == null -> Unit
                provider == null -> Hint(tr(R.string.rp_unavailable))
                mine?.error != null -> Text(tr(when (mine.error) {
                    401, 403 -> R.string.rp_unavailable
                    402, 429 -> R.string.rp_quota
                    409 -> R.string.rp_stale
                    else -> if (useTools || useLookup) R.string.rp_tools_retry else R.string.rp_failed
                }), color = MaterialTheme.colorScheme.error)
                history.limited -> Hint(tr(R.string.rp_history_limit, history.turns.size, history.total))
                else -> Hint(tr(R.string.slice_lint_provider, provider))
            }
            InputLimitHint(input, rejected)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextField(input, {
                    rejected = it.length > RoleplayPrompt.MAX_INPUT
                    if (!rejected) drafts.edit(session.id, it)
                },
                    Modifier.weight(1f), label = tr(R.string.rp_input), enabled = !inserting, maxLines = 4)
                if (mine?.busy == true) {
                    OcTextButtonEx(tr(R.string.rp_stop), onStop, contentColor = MaterialTheme.colorScheme.error)
                } else {
                    Button(onClick = { if (confirmed) submit() else confirming = true },
                        enabled = canPlay && !busy && !chat.blocked && input.isNotBlank() && provider != null) {
                        Text(tr(R.string.rp_send))
                    }
                }
            }
        }
    }
    if (confirming && canPlay && provider != null) OcDialog(
        onDismissRequest = { confirming = false }, title = { Text(tr(R.string.rp_confirm)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(tr(R.string.slice_lint_provider, provider))
                Text(moment(session))
                Text(tr(R.string.rp_privacy))
                if (history.limited) Hint(tr(R.string.rp_history_limit, history.turns.size, history.total))
                if (session.memory != SessionMemory()) Hint(tr(R.string.rp_mem_notice))
                if (session.memoryTools) MemoryToolChoice(useTools, !busy, temporary = true, setTools)
                if (session.lookup.isNotEmpty()) LookupChoice(session, useLookup, !busy, setLookup)
            }
        },
        confirmButton = { OcTextButtonEx(tr(R.string.rp_send), ::submit) },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { confirming = false }) },
    )
}

@Composable
private fun History(
    chat: Transcript, live: Generation?, controller: DialogueController, busy: Boolean,
    canReuse: Boolean, reuse: (String) -> Unit,
    onPin: (String) -> Unit, store: RoleplayStore, modifier: Modifier,
    reviewing: String?, onReview: (String) -> Unit,
) {
    val scroll = rememberLazyListState()
    var stars by rememberSaveable(chat.session.id) { mutableStateOf(false) }
    val turns = remember(chat, stars) {
        if (!stars) chat.turns else chat.turns.filter { it.favorite && it.usableBy(chat.session) }
    }
    LaunchedEffect(live?.busy) { if (live?.busy == true) stars = false }
    val name = chat.session.persona.name.ifBlank { tr(R.string.label_untitled) }
    var follow by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress to scroll.canScrollForward }.collect { (moving, canMove) ->
            if (moving) follow = !canMove
        }
    }
    val viewport by remember { derivedStateOf { scroll.layoutInfo.viewportEndOffset } }
    LaunchedEffect(stars, turns.lastOrNull(), live?.text, viewport, follow) {
        if (turns.isNotEmpty() && follow && !scroll.isScrollInProgress) {
            scroll.scrollToItem(turns.size + 1)
        }
    }
    Column(modifier.fillMaxWidth()) {
        if (stars || remember(chat.turns) { chat.turns.any { it.favorite } }) {
            FavoriteFilter(stars, !busy) {
                stars = !stars
                follow = true
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = scroll,
                contentPadding = PaddingValues(horizontal = Spacing.listHorizontal, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap)) {
                item("opening") {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val scene = chat.session.persona.scene
                        if (scene.isNotBlank()) Text(scene, style = MaterialTheme.typography.bodyMedium)
                        if (turns.isEmpty()) Hint(tr(if (stars) R.string.dq_none else R.string.rp_empty))
                    }
                }
                items(turns, key = { "turn-${it.id}" }) { turn ->
                    val writing = live?.busy == true && live.turnId == turn.id
                    val checkpoint = remember(turn, writing) {
                        if (writing) null else controller.checkpoint(turn)
                    }
                    val reply = if (writing) live.text else checkpoint?.text ?: turn.reply
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val user = chat.session.identity.contact?.name ?: tr(R.string.rp_you)
                        Bubble(if (turn.favorite) "$user ★" else user, turn.input, true) {
                            if (!writing) TurnActions(chat, turn, reply, name, user, store, busy, canReuse, reuse, onPin)
                        }
                        if (reply.isNotEmpty()) Bubble(name, reply, false)
                        if (live?.turnId == turn.id) {
                            live.matches?.let { Hint(tr(R.string.rp_tools_matches, it)) }
                            live.lookups.forEach { (kind, count) ->
                                Hint(tr(R.string.rp_lookup_matches, sliceToolName(kind), count))
                            }
                        }
                        if (writing) Hint(tr(R.string.rp_writing))
                        else if (checkpoint != null && !chat.readOnly) {
                            val scope = rememberCoroutineScope()
                            var failed by remember(turn) { mutableStateOf(false) }
                            var saving by remember(turn) { mutableStateOf(false) }
                            val matches = remember(checkpoint, chat.session) { checkpoint.matches(chat.session) }
                            Hint(tr(when {
                                !matches -> R.string.rp_recovery_changed
                                failed -> R.string.rp_stale
                                checkpoint.state == TurnState.Complete -> R.string.rp_unsaved_full
                                else -> R.string.rp_unsaved_partial
                            }))
                            OcTextButtonEx(tr(R.string.rp_save_reply), {
                                saving = true
                                scope.launch {
                                    failed = !runCatching { controller.restoreReply(chat, turn) }.getOrDefault(false)
                                    saving = false
                                }
                            }, enabled = matches && !saving && !busy && !chat.blocked)
                        }
                        else if (turn.state != TurnState.Complete) {
                            Hint(tr(when (turn.state) {
                                TurnState.Truncated -> R.string.rp_cut
                                TurnState.Stopped -> R.string.rp_stopped
                                TurnState.Failed -> R.string.rp_failed
                                else -> R.string.rp_incomplete
                            }))
                            if (canReuse && !busy && !chat.readOnly && turn.input.length <= RoleplayPrompt.MAX_INPUT)
                                OcTextButtonEx(tr(R.string.rp_reuse), { reuse(turn.input) })
                        } else if (!chat.readOnly && turn.usableBy(chat.session)) {
                            ProposalReview(chat, turn, controller, busy, reviewing, onReview)
                        }
                    }
                }
                // A trailing item lets even a multi-screen reply scroll all the way to its end.
                item("end") { Spacer(Modifier.height(Spacing.xs)) }
            }
            if (!follow && scroll.canScrollForward) {
                Button(onClick = {
                    follow = true
                }, modifier = Modifier.align(Alignment.BottomCenter).padding(Spacing.sm)) { Text(tr(R.string.rp_jump)) }
            }
        }
    }
}

@Composable
private fun Bubble(author: String, content: String, mine: Boolean, actions: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (actions == null) Hint(author) else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false)) { Hint(author) }
            actions()
        }
        Surface(shape = RoundedCornerShape(Radius.card),
            color = if (mine) scheme.primaryContainer else scheme.surfaceVariant,
            contentColor = if (mine) scheme.onPrimaryContainer else scheme.onSurfaceVariant) {
            SelectionContainer {
                Text(content, Modifier.padding(Spacing.md), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

internal fun toolEnabled(available: Boolean, choice: Boolean?): Boolean = available && choice != false

@Composable
internal fun InputLimitHint(input: String, rejected: Boolean) {
    if (rejected) Text(tr(R.string.rp_input_limit, RoleplayPrompt.MAX_INPUT),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    else if (input.length >= RoleplayPrompt.MAX_INPUT * 9 / 10)
        Hint(tr(R.string.rp_count, input.length, RoleplayPrompt.MAX_INPUT))
}

@Composable
internal fun FavoriteFilter(selected: Boolean, enabled: Boolean, toggle: () -> Unit) {
    OcFilterChip(selected, toggle, { Text(tr(R.string.gp_favorites)) },
        Modifier.padding(horizontal = Spacing.listHorizontal), enabled = enabled)
}
