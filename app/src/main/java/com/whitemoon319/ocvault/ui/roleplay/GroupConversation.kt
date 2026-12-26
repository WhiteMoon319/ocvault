package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.launch
import android.widget.Toast
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.ui.components.OcAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
internal fun GroupConversation(vm: VaultViewModel, chat: GroupThread, axis: Timeline, back: () -> Unit, recast: () -> Unit) {
    val room = chat.room
    val people by vm.ocs.collectAsStateWithLifecycle()
    val cast = remember(people, room.projectId) { people.filter { it.projectId == room.projectId }.associateBy { it.id } }
    val progress by vm.groupController.active.collectAsStateWithLifecycle()
    val running = progress?.takeIf { it.room == room.id }
    val busy = progress?.busy == true
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val login by vm.session.collectAsStateWithLifecycle()
    val account = login?.userId
    val provider = dialogueProvider(config, account)
    val drafts = vm.groupDrafts
    val input = drafts[room.id]
    DisposableEffect(room.id) { onDispose { drafts.flush(room.id) } }
    var order by remember(room.id, chat.present) { mutableStateOf(emptyList<String>()) }
    var reply by remember(chat.excluded) { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var speaker by remember { mutableStateOf<String?>(null) }
    var stars by remember { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    val moved = remember(room, axis) { room.moved(axis) }
    val invalid = room.anchor.eventId != null && moved
    var preview by remember(chat, config, account, invalid) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var review by remember(chat) { mutableStateOf(false) }
    var interrupt by remember(chat) { mutableStateOf<GroupLine?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val visible = remember(chat.lines, speaker, stars) {
        chat.lines.filter { (speaker == null || it.speaker.orEmpty() == speaker) && (!stars || it.favorite) }
    }
    val byId = remember(chat.lines) { chat.lines.associateBy { it.id } }
    val recovered = remember(chat.lines) { chat.lines.mapNotNull { it.recoveredFrom }.toSet() }
    val editable = !busy && !saving && !chat.blocked
    val canSend = editable && !invalid && chat.ready
    fun commit(action: suspend () -> Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            failed = !runCatching { action() }.getOrDefault(false)
            saving = false
        }
    }
    LaunchedEffect(visible.size, speaker, stars) { if (visible.isNotEmpty()) list.scrollToItem(visible.lastIndex) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
        Hint(frozenMoment(room.era, room.anchor, group = true))
        if (moved)
            Hint(tr(if (room.anchor.eventId == null) R.string.gp_moved else R.string.point_chat_changed))
        if (chat.blocked || chat.incomplete || failed) Hint(tr(R.string.gp_changed))
        Actions {
            if (invalid) TextButton(tr(R.string.gp_recast), recast, enabled = !busy && !saving)
            TextButton(tr(R.string.gp_manage), { manage = true })
            TextButton(tr(R.string.gp_more), { menu = true })
            if (selected.isNotEmpty()) TextButton(tr(R.string.gp_excerpt, selected.size), { export = true },
                enabled = !chat.blocked)
        }
        if (chat.needsReview) {
            TextButton(tr(R.string.gp_inspect), { review = true }, enabled = editable && !chat.incomplete)
        } else if (chat.present.isEmpty()) Hint(tr(R.string.gp_empty_cast))
        if (stars || speaker != null) TextButton(tr(R.string.rp_filter_all) + " ×", { stars = false; speaker = null })
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
            items(visible, key = { it.id }) { line ->
                val name = line.label(room)
                val who = cast[line.speaker]
                if (!line.spoken) {
                    Hint("${line.sequence} · $name · " + tr(if (line.action == GroupAction.Enter) R.string.gp_enter else R.string.gp_leave))
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            if (who != null) OcAvatar(who, size = 28.dp)
                            Text("${line.sequence} · $name" + if (line.favorite) " ★" else "",
                                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        byId[line.replyTo]?.let { parent ->
                            Hint("↪ ${parent.label(room)} · ${parent.text.take(64)}")
                        }
                        if (line.recoveredFrom != null) Hint(tr(R.string.gp_recovered))
                        if (line.id in chat.excluded) Hint(tr(R.string.gp_excluded))
                        if (line.text.isNotEmpty()) Text(line.text)
                        if (line.complete) {
                            Actions {
                                TextButton(tr(R.string.gp_reply), { reply = line.id }, enabled = line.id !in chat.excluded)
                                TextButton(tr(if (line.favorite) R.string.gp_unstar else R.string.gp_star),
                                    { commit { vm.groups.favorite(chat, line) } }, enabled = editable)
                                GroupChoice(line.id in selected, tr(R.string.gp_select)) {
                                    selected = if (line.id in selected) selected - line.id else selected + line.id
                                }
                            }
                        } else if (line.state == TurnState.Pending && running?.lineId == line.id) {
                            Text(running.text.ifBlank { tr(R.string.rp_writing) })
                        } else {
                            Hint(tr(if (line.state == TurnState.Failed) R.string.rp_failed else R.string.rp_incomplete))
                            val local = vm.groupController.checkpoint(line)
                            if (line.state == TurnState.Pending || local != null) {
                                if (local != null) Text(local.text)
                                TextButton(tr(if (local != null) R.string.gp_recover else R.string.gp_interrupt), {
                                    if (local == null) interrupt = line
                                    else commit { vm.groupController.resolveInterrupted(line) }
                                }, enabled = editable)
                            } else if (line.id !in recovered && line.speaker in chat.speakers) TextButton(tr(R.string.gp_only, name), {
                                order = listOfNotNull(line.speaker); reply = line.replyTo?.takeUnless { it in chat.excluded }; preview = true
                            }, enabled = canSend)
                        }
                    }
                }
                HorizontalDivider()
            }
        }
        if (busy && running == null) {
            progress?.let { other -> TextButton(tr(R.string.gp_stop_other), { vm.groupController.stop(other) }) }
        } else if (running != null && running.busy) {
            TextButton(tr(R.string.rp_stop) + " · ${running.index + 1}/${running.order.size}", { vm.groupController.stop(running) })
        } else if (chat.ready) {
            if (running?.failed == true) Hint(tr(R.string.gp_halted, room.displayName(running.order[running.index])))
            reply?.let { id ->
                val original = byId[id]
                TextButton("↪ ${original?.label(room).orEmpty()} · ${original?.text.orEmpty().take(24)} ×", { reply = null })
            }
            TextField(input, { drafts.edit(room.id, it.take(RoleplayPrompt.MAX_INPUT)) }, Modifier.fillMaxWidth().heightIn(max = 130.dp),
                label = tr(R.string.gp_input, room.author))
            if (!invalid) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                for (m in room.members.filter { it.ocId in chat.speakers }) {
                    val ix = order.indexOf(m.ocId)
                    GroupChoice(ix >= 0, if (ix < 0) room.displayName(m.ocId) else "${ix + 1} · ${room.displayName(m.ocId)}") {
                        order = if (ix < 0) order + m.ocId else order - m.ocId
                    }
                }
            }
            Actions {
                TextButton(tr(R.string.gp_post), {
                    val body = input.trim()
                    val ref = reply
                    commit {
                        val saved = vm.groups.append(chat, GroupAction.Author, room.authorOc, body, ref) != null
                        if (saved) { drafts.accepted(room.id, body); if (reply == ref) reply = null }
                        saved
                    }
                }, enabled = canSend && input.isNotBlank())
                TextButton(tr(R.string.gp_round, order.size), { preview = true }, enabled = canSend && order.isNotEmpty() && input.isBlank())
            }
        }
    }
    if (menu) OcDialog(onDismissRequest = { menu = false }, title = { Text(tr(R.string.gp_filter)) },
        text = { GroupScroll {
            GroupChoice(stars, tr(R.string.gp_favorites)) { stars = !stars }
            GroupChoice(speaker == null, tr(R.string.rp_filter_all)) { speaker = null; stars = false }
            if (room.authorOc == null) GroupChoice(speaker == "", room.author) { speaker = "" }
            room.members.forEach { m -> GroupChoice(speaker == m.ocId, room.displayName(m.ocId)) { speaker = m.ocId } }
            HorizontalDivider()
            TextButton(tr(R.string.gp_recast), { menu = false; recast() }, enabled = !busy)
        } }, confirmButton = { TextButton(tr(R.string.label_close), { menu = false }) })
    interrupt?.let { line ->
        OcDialog(onDismissRequest = { interrupt = null }, title = { Text(line.label(room)) },
            text = { Text(tr(R.string.gp_takeover)) },
            confirmButton = { TextButton(tr(R.string.gp_interrupt), {
                interrupt = null
                commit { vm.groupController.resolveInterrupted(line) }
            }, enabled = editable) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { interrupt = null }) })
    }
    if (review) GroupReview(chat, { review = false }) {
        review = false
        commit { vm.groups.update(chat, room.copy(reviewed = chat.disputed)) }
    }
    if (preview && !invalid) com.whitemoon319.ocvault.ui.theme.OpaqueTheme {
        var checked by remember(chat, order) { mutableStateOf(false) }
        val revoked by produceState<Set<String>?>(null, chat, order) {
            value = runCatching { vm.groups.checkSpeakers(chat, order) }.getOrNull()
            checked = true
        }
        val requests = remember(chat, order, reply) { order.mapIndexed { i, id ->
            runCatching { chat.request(id, reply.takeIf { i == 0 }) }.getOrNull()
        } }
        OcDialog(onDismissRequest = { preview = false }, title = { Text(tr(R.string.gp_round, order.size)) },
            text = { GroupScroll {
                Hint(provider?.let { tr(R.string.slice_lint_provider, it) } ?: tr(R.string.rp_unavailable))
                Text(tr(R.string.gp_cost, order.size))
                if (!checked) Hint(tr(R.string.slice_loading)) else if (revoked == null) Hint(tr(R.string.gp_changed))
                requests.forEachIndexed { i, req ->
                    val name = room.displayName(order[i])
                    Text("${i + 1} · ${name}", style = MaterialTheme.typography.titleMedium)
                    if (revoked?.contains(order[i]) == true) Hint(tr(R.string.gp_revoked, name))
                    else if (req == null && i == 0 && reply?.let { !chat.canQuote(it, order[i]) } == true)
                        Hint(tr(R.string.gp_bad_quote))
                    else if (req == null) Hint(tr(R.string.gp_long, name)) else {
                        var expanded by remember { mutableStateOf(false) }
                        TextButton(tr(R.string.gp_preview), { expanded = !expanded })
                        if (expanded) { Text(req.system); Text(req.input) }
                    }
                }
            } },
            confirmButton = { TextButton(tr(R.string.rp_send), {
                failed = !vm.groupController.start(chat, order, reply, config, account)
                if (!failed) { order = emptyList(); reply = null }
                preview = false
            }, enabled = canSend && provider != null && checked && revoked?.isEmpty() == true && requests.isNotEmpty() && requests.all { it != null }) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { preview = false }) })
    }
    if (manage) GroupManage(vm, chat, editable, { manage = false }, back)
    if (export) GroupExcerpt(vm, chat, selected, { export = false }, { export = false; selected = emptySet() })
}

@Composable
private fun GroupScroll(body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical), content = body)
}

@Composable
private fun GroupManage(vm: VaultViewModel, chat: GroupThread, editable: Boolean, close: () -> Unit, deleted: () -> Unit) {
    val room = chat.room
    val scope = rememberCoroutineScope()
    val draft = remember { chat }
    val revision = remember(room) { formDigest(Json.encodeToString(room)) }
    val original = rememberSaveable { revision }
    var title by rememberSaveable { mutableStateOf(room.title) }
    var pinned by rememberSaveable { mutableStateOf(room.pinned) }
    var summary by rememberSaveable { mutableStateOf(room.summary) }
    var readers by formValue { room.readers }
    var edits by formValue { emptyMap<String, String>() }
    val members = room.members.map { member -> edits[member.ocId]?.let { member.copy(memory = it) } ?: member }
    val dirty = title != room.title || pinned != room.pinned || summary != room.summary || readers != room.readers || members != room.members
    var saving by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val active = editable && !saving && chat == draft && revision == original && chat.pending.isEmpty()
    val dismiss = guardedExit(dirty, saving, close = close)
    fun runChange(action: suspend () -> Boolean) {
        saving = true
        scope.launch {
            failed = !runCatching { action() }.getOrDefault(false)
            saving = false
            if (!failed) { close(); if (remove) deleted() }
        }
    }
    OcDialog(onDismissRequest = { if (remove) remove = false else dismiss() }, title = { Text(tr(R.string.gp_manage)) },
        text = { GroupScroll {
            if (remove) Text(tr(R.string.gp_delete_confirm, room.title)) else {
                TextField(title, { title = it.take(80) }, label = tr(R.string.rp_title), singleLine = true)
                GroupChoice(pinned, tr(R.string.rp_keep_top)) { pinned = !pinned }
                if (room.scene.isNotBlank()) Text(room.scene)
                Hint(tr(R.string.gp_recap_hint))
                TextField(summary, { summary = it.take(3000) }, label = tr(R.string.gp_recap))
                for (member in members) key(member.ocId) {
                    val id = member.ocId
                    val inside = id in chat.present
                    HorizontalDivider()
                    Text(room.displayName(id) + " · " + tr(if (inside) R.string.gp_present else R.string.gp_absent))
                    if (id != room.authorOc) {
                        if (inside || id in readers) GroupChoice(id in readers, tr(R.string.gp_share)) {
                            readers = if (id in readers) readers - id else readers + id
                        }
                        TextField(member.memory, { text -> edits = edits + (id to text.take(3000)) }, label = tr(R.string.gp_memory, room.displayName(id)))
                        TextButton(tr(if (inside) R.string.gp_leave else R.string.gp_enter), {
                            runChange { vm.groups.append(chat, if (inside) GroupAction.Leave else GroupAction.Enter, id) != null }
                        }, enabled = active && chat.canChangeCast && (!inside || chat.present.size > 1) && !dirty)
                    }
                }
                TextButton(tr(R.string.tl_delete), { remove = true }, enabled = active)
            }
            if (failed || chat != draft || revision != original) Hint(tr(R.string.gp_changed))
        } },
        confirmButton = { TextButton(tr(if (remove) R.string.tl_delete else R.string.tl_save), {
            runChange {
                if (remove) vm.groups.remove(chat) else vm.groups.update(chat, room.copy(title = title.trim(), pinned = pinned,
                    summary = summary, readers = if (summary.isBlank()) emptySet() else readers.intersect(chat.present), members = members))
            }
        }, enabled = active && (remove || title.isNotBlank())) },
        dismissButton = { TextButton(tr(R.string.tl_cancel), { if (remove) remove = false else dismiss() }, enabled = !saving) })
}

@Composable
private fun GroupExcerpt(vm: VaultViewModel, chat: GroupThread, ids: Set<String>, close: () -> Unit, done: () -> Unit) {
    val base = remember { chat }
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val text = remember(base, ids) { base.excerpt(ids) }
    var title by remember { mutableStateOf(base.room.title) }
    var work by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val success = tr(R.string.gp_saved)
    val valid = !saving && base == chat && text.isNotBlank() && project?.id == base.room.projectId
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            saving = true
            scope.launch {
                failed = !runCatching { withContext(Dispatchers.IO) {
                    check(vm.groups.observe(base.room.projectId, base.room.id).first() == base)
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                } }.isSuccess
                saving = false
                if (!failed) { Toast.makeText(context, success, Toast.LENGTH_SHORT).show(); done() }
            }
        }
    }
    OcDialog(onDismissRequest = { if (!saving) close() }, title = { Text(tr(R.string.gp_excerpt, ids.size)) },
        text = { GroupScroll {
            Hint(tr(R.string.gp_copy_hint))
            TextField(title, { title = it }, label = tr(R.string.rp_title))
            GroupChoice(work == null, tr(R.string.gp_standalone)) { work = null }
            project?.works?.forEach { item -> GroupChoice(work == item.id, item.title) { work = item.id } }
            Text(text)
            if (failed || base != chat) Hint(tr(R.string.gp_changed))
            TextButton(tr(R.string.gp_txt), { picker.launch("${title.trim()}.txt") }, enabled = valid)
        } },
        confirmButton = { TextButton(tr(R.string.gp_convert), {
            saving = true
            scope.launch {
                val ok = runCatching { vm.groups.convert(base, ids, title, work) }.getOrDefault(false)
                saving = false
                failed = !ok
                if (ok) { Toast.makeText(context, success, Toast.LENGTH_SHORT).show(); done() }
            }
        }, enabled = valid && title.isNotBlank()) },
        dismissButton = { TextButton(tr(R.string.tl_cancel), close, enabled = !saving) })
}

@Composable
private fun GroupReview(chat: GroupThread, close: () -> Unit, confirm: () -> Unit) {
    val room = chat.room
    fun names(ids: Set<String>) = room.members.filter { it.ocId in ids }.joinToString { room.displayName(it.ocId) }
    OcDialog(onDismissRequest = close, title = { Text(tr(R.string.gp_inspect)) }, text = { GroupScroll {
        Hint(tr(R.string.gp_order_warning))
        for (line in chat.lines.filter { it.id in chat.disputed }) {
            HorizontalDivider()
            Text("${line.sequence} · ${line.label(room)}", style = MaterialTheme.typography.titleMedium)
            if (line.spoken) {
                if (line.text.isNotEmpty()) Text(line.text)
                if (!line.complete) Hint(tr(R.string.rp_incomplete))
            } else Text(tr(if (line.action == GroupAction.Enter) R.string.gp_enter else R.string.gp_leave))
            Hint(tr(R.string.gp_attendees, names(line.audience)))
            if (line.id in chat.excluded) Hint(tr(R.string.gp_excluded))
        }
        HorizontalDivider()
        if (chat.present.isEmpty()) Hint(tr(R.string.gp_empty_cast))
        else Text(tr(R.string.gp_after_review, names(chat.present)))
    } }, confirmButton = { TextButton(tr(R.string.gp_review), confirm) },
        dismissButton = { TextButton(tr(R.string.tl_cancel), close) })
}
