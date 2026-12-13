package com.whitemoon319.ocvault.ui.roleplay

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date
import java.security.MessageDigest

internal fun setupRoute(project: String, oc: String, at: SliceAnchor) =
    "casting/${Uri.encode(project)}/${Uri.encode(oc)}/${Uri.encode(encodeStamp(at.stamp))}/${at.before}"

@Composable
internal fun moment(session: RoleplaySession) =
    stampText(listOf(session.era), session.anchor.stamp) + " · " +
        tr(if (session.anchor.before) R.string.slice_before else R.string.slice_through)

internal fun LazyListScope.sessions(
    history: List<RoleplaySession>?, anchor: SliceAnchor?, ready: Boolean,
    busyId: String?, onCreate: () -> Unit, onOpen: (String) -> Unit, onDelete: (RoleplaySession) -> Unit,
) {
    item("start") {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (anchor == null) Hint(tr(R.string.rp_choose))
            Button(onClick = onCreate, enabled = ready && anchor != null) { Text(tr(R.string.rp_new)) }
            Hint(tr(R.string.rp_frozen))
            SectionTitle(tr(R.string.rp_history))
            if (history == null) Hint(tr(R.string.slice_loading))
            else if (history.isEmpty()) Hint(tr(R.string.rp_none))
        }
    }
    items(history.orEmpty(), key = { "session-${it.id}" }) { session ->
        Row(Modifier.fillMaxWidth().clickable { onOpen(session.id) }.padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(moment(session), style = MaterialTheme.typography.titleMedium)
                session.identity.contact?.let { Hint(tr(R.string.rp_identity) + " · " + it.name) }
                Text(session.persona.scene.ifBlank { session.persona.name.ifBlank { tr(R.string.label_untitled) } },
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Hint(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(session.createdAt)))
            }
            IconButton(onClick = { onDelete(session) }, enabled = busyId != session.id) {
                Icon(Icons.Outlined.Delete, tr(R.string.label_delete))
            }
        }
    }
}

@Composable
internal fun DialogueBar(title: String, subtitle: String?, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    OcTopAppBar(title = title, subtitle = subtitle, navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.label_back)) }
    }, actions = actions)
}

@Composable
internal fun DetailText(detail: Detail, peerId: String? = null) {
    val label = when (detail.kind) {
        TraitKind.Role -> R.string.rp_role
        TraitKind.Subtitle -> R.string.rp_subtitle
        TraitKind.Field -> R.string.slice_profile
        TraitKind.Relation -> if (peerId != null && detail.peerId == peerId) R.string.rp_peer_relation
            else R.string.slice_relations
        TraitKind.World -> R.string.slice_world
        TraitKind.Event -> R.string.slice_events
        TraitKind.Fact -> R.string.slice_fact
        TraitKind.Belief -> R.string.slice_belief
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Hint(detail.knowledgeMode?.let { knowledgeLabel(it) } ?: tr(label))
        if (detail.knowledgeMode == KnowledgeMode.Secret) Hint(tr(R.string.slice_secret_hint))
        detail.time?.let { date ->
            Hint(when {
                date.day > 0 -> tr(R.string.tl_d_ymd, date.era, date.year, date.month, date.day)
                date.month > 0 -> tr(R.string.tl_d_ym, date.era, date.year, date.month)
                else -> tr(R.string.tl_d_y, date.era, date.year)
            })
        }
        Entry(detail.label, detail.text)
        detail.intensity?.let { Hint(tr(R.string.red_intensity, it)) }
    }
}

@Composable
internal fun RecastScreen(vm: VaultViewModel, id: String, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val result by remember(id) { vm.roleplay.observe(id).map { true to it } }
        .collectAsStateWithLifecycle(false to null)
    val chat = result.second
    if (chat == null || chat.readOnly) {
        Scaffold(topBar = { DialogueBar(tr(R.string.rp_setup), null, onBack) }) { pad ->
            Text(tr(when {
                !result.first -> R.string.slice_loading
                chat == null -> R.string.rp_missing
                else -> R.string.rp_conflict
            }), Modifier.padding(pad).padding(Spacing.listHorizontal))
        }
    } else {
        val old = chat.session
        CastingScreen(vm, old.projectId, old.ocId, encodeStamp(old.anchor.stamp), old.anchor.before,
            onBack, onCreated, previous = old)
    }
}

@Composable
internal fun CastingScreen(
    vm: VaultViewModel, project: String, oc: String, encoded: String, before: Boolean,
    onBack: () -> Unit, onCreated: (String) -> Unit,
    previous: RoleplaySession? = null,
) = key(project, oc, encoded, before) {
    val anchor = remember { decodeStamp(encoded)?.let { SliceAnchor(it, before) } }
    val read by remember { vm.characters.observe(project, oc) }.collectAsStateWithLifecycle(ArchiveRead.Loading)
    val archive = (read as? ArchiveRead.Ready)?.archive
    var initial by rememberSaveable { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<Casting?>(null) }
    var resolved by remember { mutableStateOf<CharacterArchive?>(null) }
    var revision by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(archive) {
        val next = withContext(Dispatchers.Default) {
            if (archive != null && anchor != null) {
                val cast = archive.casting(anchor) ?: return@withContext null
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(Json.encodeToString(Casting.serializer(), cast).toByteArray())
                cast to digest.joinToString(".")
            } else null
        }
        if (initial == null) initial = next?.second
        current = next?.first
        revision = next?.second
        resolved = archive
    }
    val casting = remember(current, initial, revision, archive, previous) {
        current?.takeIf { initial == revision && archive != null &&
            (previous == null || previous.compareWith(it).current != null) }
    }
    val loaded = resolved == archive
    Scaffold(contentWindowInsets = WindowInsets(0,0,0,0), containerColor = MaterialTheme.colorScheme.background,
        topBar = { DialogueBar(tr(R.string.rp_setup), casting?.name, onBack) }) { pad ->
        val body = Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()
        if (casting == null) {
            Text(tr(if (read == ArchiveRead.Loading || (!loaded && archive != null)) R.string.slice_loading else R.string.rp_changed),
                body.padding(Spacing.listHorizontal))
        } else {
            CastingForm(casting, body, loaded, previous) { session ->
                vm.roleplay.create(session, casting).also { if (it) onCreated(session.id) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CastingForm(
    casting: Casting, modifier: Modifier, ready: Boolean, previous: RoleplaySession?,
    create: suspend (RoleplaySession) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var scene by rememberSaveable { mutableStateOf(previous?.persona?.scene.orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(previous?.identity?.mode ?: IdentityMode.Free) }
    var peerId by rememberSaveable { mutableStateOf(previous?.identity?.contact?.id) }
    var description by rememberSaveable { mutableStateOf(previous?.identity?.description.orEmpty()) }
    var supplement by rememberSaveable { mutableStateOf(previous?.supplement.orEmpty()) }
    var memoryTools by rememberSaveable { mutableStateOf(previous?.memoryTools ?: true) }
    val peer = if (mode == IdentityMode.Character) casting.contacts.firstOrNull { it.id == peerId } else null
    val valid = mode != IdentityMode.Character || peer != null
    val identity = if (valid) Identity(mode, description.trim(), peer) else Identity()
    var selected by rememberSaveable(casting) {
        mutableStateOf(if (previous != null) casting.reselect(previous) else casting.defaults)
    }
    var onDemand by rememberSaveable(casting) {
        mutableStateOf(previous?.let { casting.reselect(it, lookupOnly = true) }.orEmpty())
    }
    val eligible = remember(casting, selected) { selected.filter { casting.options[it].sliceTool != null } }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val snapshot = remember(casting, scene, selected, identity, supplement, memoryTools, onDemand) {
        casting.freeze(selected, scene, identity, supplement, memoryTools, onDemand)
    }
    val size = remember(snapshot) { RoleplayPrompt.system(snapshot).length }
    val lookupSize = remember(snapshot.lookup) { snapshot.lookupSize }
    val fits = size <= RoleplayPrompt.MAX_SYSTEM && lookupSize <= MAX_LOOKUP
    LazyColumn(modifier, contentPadding = PaddingValues(Spacing.listHorizontal),
        verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
        item {
            SectionTitle(moment(snapshot))
            snapshot.persona.age?.let { Hint(tr(R.string.slice_age, it)) }
            Spacer(Modifier.height(Spacing.sm))
            Hint(tr(if (previous == null) R.string.rp_scope else R.string.rp_diff_scope))
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                IdentityPicker(casting, mode, peer, !saving, { mode = it }, { peerId = it })
                if (peer != null && (snapshot.persona.details + snapshot.lookup).none { it.peerId == peer.id })
                    Hint(tr(R.string.rp_peer_no_relation))
                TextField(description, { if (it.length <= RoleplayPrompt.MAX_INPUT) description = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_description), enabled = !saving)
                TextField(scene, { if (it.length <= RoleplayPrompt.MAX_INPUT) scene = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_scene_only), minLines = 2, enabled = !saving)
                TextField(supplement, { if (it.length <= RoleplayPrompt.MAX_INPUT) supplement = it },
                    Modifier.fillMaxWidth(), label = tr(R.string.rp_extra), minLines = 2, enabled = !saving)
                Hint(tr(R.string.rp_extra_hint))
                MemoryToolChoice(memoryTools, !saving, temporary = false) { memoryTools = it }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Hint(tr(R.string.rp_lookup_choose))
                if (eligible.isNotEmpty()) {
                    val all = eligible.size == onDemand.size
                    OcTextButtonEx(tr(if (all) R.string.rp_lookup_reset else R.string.rp_lookup_bulk),
                        { onDemand = if (all) emptyList() else eligible }, enabled = !saving)
                }
                if (onDemand.isNotEmpty()) LookupSummary(snapshot)
            }
        }
        items(casting.options.size) { index ->
            val checked = index in selected
            val detail = casting.options[index]
            Column {
                Row(Modifier.fillMaxWidth().clickable(enabled = !saving) {
                    if (checked) onDemand = onDemand - index
                    selected = if (checked) selected - index else selected + index
                }.padding(vertical = Spacing.xs)) {
                    Checkbox(checked, null, enabled = !saving)
                    Column(Modifier.weight(1f)) { DetailText(detail, peer?.id) }
                }
                if (checked && detail.sliceTool != null) {
                    val deferred = index in onDemand
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        OcFilterChip(!deferred, { onDemand = onDemand - index },
                            { Text(tr(R.string.rp_lookup_always)) }, enabled = !saving)
                        OcFilterChip(deferred, { if (!deferred) onDemand = onDemand + index },
                            { Text(tr(R.string.rp_lookup_mode)) }, enabled = !saving)
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(tr(R.string.rp_size, snapshot.persona.details.size, size, RoleplayPrompt.MAX_SYSTEM))
                if (onDemand.isNotEmpty()) Text(tr(R.string.rp_lookup_size, onDemand.size, lookupSize, MAX_LOOKUP))
                Hint(tr(R.string.rp_sync))
                if (size > RoleplayPrompt.MAX_SYSTEM) Text(tr(R.string.rp_too_long), color = MaterialTheme.colorScheme.error)
                if (lookupSize > MAX_LOOKUP) Text(tr(R.string.rp_lookup_long), color = MaterialTheme.colorScheme.error)
                if (error) Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    if (!saving) {
                        saving = true
                        val session = snapshot
                        scope.launch {
                            error = !runCatching { create(session) }.getOrDefault(false)
                            saving = false
                        }
                    }
                }, enabled = ready && valid && fits && !saving, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.rp_create)) }
            }
        }
    }
}
