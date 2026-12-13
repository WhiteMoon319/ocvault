package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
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
    var removing by remember { mutableStateOf<RoleplaySession?>(null) }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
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
                        Row(Modifier.fillMaxWidth().clickable { open(session.id) }.padding(vertical = Spacing.md),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                val name = session.persona.name.ifBlank { tr(R.string.label_untitled) }
                                val peer = session.identity.contact?.name
                                Text(listOfNotNull(name, peer).joinToString(" · "), style = MaterialTheme.typography.titleMedium)
                                Hint(moment(session))
                                if (session.persona.scene.isNotBlank()) Text(session.persona.scene, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Hint(tr(R.string.rp_created, format.format(Date(session.createdAt))))
                                if (session.id == busyId) Hint(tr(R.string.rp_writing))
                                if (current?.id == project && session.ocId !in ids) Hint(tr(R.string.rp_archived))
                            }
                            IconButton(onClick = { removing = session }, enabled = session.id != busyId) {
                                Icon(Icons.Outlined.Delete, tr(R.string.label_delete))
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
    removing?.let { DeleteSessionDialog(vm, it, busyId) { removing = null } }
}

@Composable
internal fun DeleteSessionDialog(vm: VaultViewModel, target: RoleplaySession, busyId: String?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember(target) { mutableStateOf(false) }
    var failed by remember(target) { mutableStateOf(false) }
    OcDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text(tr(R.string.label_delete)) },
        text = { Text(tr(if (failed) R.string.rp_stale else R.string.rp_remove)) },
        confirmButton = {
            OcTextButtonEx(tr(R.string.label_delete), {
                saving = true
                scope.launch {
                    failed = !runCatching { vm.roleplay.remove(target) }.getOrDefault(false)
                    if (!failed) close()
                    saving = false
                }
            }, enabled = !saving && !failed && target.id != busyId, contentColor = MaterialTheme.colorScheme.error)
        },
        dismissButton = { OcTextButtonEx(tr(R.string.label_cancel), { close() }, enabled = !saving) },
    )
}
