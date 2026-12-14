package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.roleplay.RoleplaySession
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SessionHistoryScreen(
    vm: VaultViewModel, project: String, close: () -> Unit, open: (String) -> Unit,
) = key(project) {
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val ids = remember(ocs) { ocs.filter { it.projectId == project }.mapTo(hashSetOf()) { it.id } }
    val active by vm.dialogue.active.collectAsStateWithLifecycle()
    val busyId = active?.takeIf { it.busy }?.sessionId
    var search by rememberSaveable { mutableStateOf("") }
    var query by remember { mutableStateOf(search.trim()) }
    LaunchedEffect(search) {
        if (search.isNotBlank()) delay(300)
        query = search.trim()
    }
    val history = key(query) {
        val rows by remember { vm.roleplay.sessions(project, query = query) }.collectAsStateWithLifecycle(null)
        rows
    }
    var editing by rememberSaveable { mutableStateOf<SessionEdit?>(null) }
    var removing by remember { mutableStateOf<RoleplaySession?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DialogueBar(tr(R.string.rp_all), current?.takeIf { it.id == project }?.name, close) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()
            .padding(horizontal = Spacing.listHorizontal), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            TextField(search, { search = it }, Modifier.fillMaxWidth(), label = tr(R.string.rp_find), singleLine = true)
            when {
                history == null -> Hint(tr(R.string.slice_loading))
                history.isEmpty() -> Hint(tr(if (query.isEmpty()) R.string.rp_none else R.string.search_empty_hint))
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(history, key = { it.id }) { session ->
                        SessionRow(session, session.id == busyId,
                            current?.id == project && session.ocId !in ids, open, { editing = SessionEdit(it) }) { removing = it }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
    editing?.let { draft ->
        val target = history?.firstOrNull { it.id == draft.id }
        ManageSessionDialog(vm, draft, target, target?.id == busyId || current?.id != project || target?.ocId !in ids) { editing = null }
    }
    removing?.let { DeleteSessionDialog(vm, it, busyId) { removing = null } }
}

@Composable
internal fun SessionRow(
    session: RoleplaySession, busy: Boolean, archived: Boolean,
    open: (String) -> Unit, edit: (RoleplaySession) -> Unit, remove: (RoleplaySession) -> Unit,
) {
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var menu by remember { mutableStateOf(false) }
    val name = session.persona.name.ifBlank { tr(R.string.label_untitled) }
    val cast = listOfNotNull(name, session.identity.contact?.name).joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable { open(session.id) }.padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            val title = session.title.ifBlank { cast }
            val prefix = if (session.pinned) tr(R.string.rp_top) + " · " else ""
            Text(prefix + title, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (session.title.isNotBlank()) Hint(cast)
            Hint(moment(session))
            if (session.persona.scene.isNotBlank()) Text(session.persona.scene, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Hint(tr(R.string.rp_created, format.format(Date(session.createdAt))))
            if (busy) Hint(tr(R.string.rp_writing))
            if (archived) Hint(tr(R.string.rp_archived))
        }
        Box {
            IconButton(onClick = { menu = true }, enabled = !busy) {
                Icon(Icons.Outlined.MoreVert, tr(R.string.rp_session_menu))
            }
            OcDropdownMenu(expanded = menu && !busy, onDismissRequest = { menu = false }) {
                if (!archived) OcDropdownMenuItem(text = { Text(tr(R.string.rp_manage)) },
                    onClick = { menu = false; edit(session) })
                OcDropdownMenuItem(text = { Text(tr(R.string.label_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; remove(session) })
            }
        }
    }
}

// Save the original fields and a fingerprint, never a full conversation or persona.
internal class SessionEdit private constructor(
    val id: String, val title: String, val pinned: Boolean, private val version: String,
) : java.io.Serializable {
    constructor(session: RoleplaySession) : this(session.id, session.title, session.pinned, fingerprint(session))

    fun matches(session: RoleplaySession?) = session != null && session.id == id && version == fingerprint(session)

    private companion object {
        fun fingerprint(session: RoleplaySession): String {
            val raw = kotlinx.serialization.json.Json.encodeToString(RoleplaySession.serializer(), session)
            return java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).contentToString()
        }
    }
}

@Composable
internal fun ManageSessionDialog(
    vm: VaultViewModel, draft: SessionEdit, target: RoleplaySession?, locked: Boolean, close: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(draft.id) { mutableStateOf(draft.title) }
    var pinned by rememberSaveable(draft.id) { mutableStateOf(draft.pinned) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val matches = remember(draft, target) { draft.matches(target) }
    val stale = locked || !matches
    val editable = !stale && !saving && !failed
    val dismiss = guardedExit(title != draft.title || pinned != draft.pinned, saving, close = close)
    OcDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(R.string.rp_manage)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                TextField(title, { value ->
                    if (value.length <= RoleplaySession.MAX_TITLE && value.none { it.isISOControl() || it == '\u2028' || it == '\u2029' }) title = value
                }, Modifier.fillMaxWidth(), label = tr(R.string.rp_title), singleLine = true, enabled = editable)
                Hint(tr(R.string.rp_title_hint, RoleplaySession.MAX_TITLE))
                Row(Modifier.fillMaxWidth().toggleable(pinned, editable, Role.Checkbox, onValueChange = { pinned = it }),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(pinned, null, enabled = editable)
                    Text(tr(R.string.rp_keep_top))
                }
                if (stale || failed) Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.action_save), {
                if (target == null || !editable) return@OcTextButtonEx
                saving = true
                scope.launch {
                    failed = !runCatching { vm.roleplay.organize(target, title, pinned) }.getOrDefault(false)
                    saving = false
                    if (!failed) close()
                }
            }, enabled = editable && (title.trim() != draft.title || pinned != draft.pinned))
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), dismiss, enabled = !saving) },
    )
}

@Composable
internal fun DeleteSessionDialog(vm: VaultViewModel, target: RoleplaySession, busyId: String?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val observed by remember(target.id) { vm.roleplay.observe(target.id).map { true to it } }
        .collectAsStateWithLifecycle(false to null)
    val current = observed.second
    var reviewed by remember(target) { mutableStateOf<com.whitemoon319.ocvault.data.repo.Transcript?>(null) }
    LaunchedEffect(current) {
        if (reviewed == null && current?.session == target) reviewed = current
    }
    val expected = reviewed
    val ready = expected != null && current?.canRemove(expected) == true
    var saving by remember(target) { mutableStateOf(false) }
    var failed by remember(target) { mutableStateOf(false) }
    OcDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text(tr(R.string.label_delete)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(target.title.ifBlank { target.persona.name.ifBlank { tr(R.string.label_untitled) } })
                Hint(listOfNotNull(target.persona.name, target.identity.contact?.name, moment(target)).joinToString(" · "))
                expected?.let { Hint(tr(R.string.rp_remove_count, it.turns.size)) }
                Text(tr(when {
                    !observed.first -> R.string.slice_loading
                    failed || current?.session != target || current.blocked ||
                        (expected != null && !ready) -> R.string.rp_stale
                    !ready -> R.string.slice_loading
                    else -> R.string.rp_remove
                }))
            }
        },
        confirmButton = {
            OcTextButtonEx(tr(R.string.label_delete), {
                saving = true
                scope.launch {
                    failed = !runCatching { vm.roleplay.remove(requireNotNull(expected)) }.getOrDefault(false)
                    if (!failed) close()
                    saving = false
                }
            }, enabled = ready && !saving && !failed && target.id != busyId, contentColor = MaterialTheme.colorScheme.error)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { close() }, enabled = !saving) },
    )
}
