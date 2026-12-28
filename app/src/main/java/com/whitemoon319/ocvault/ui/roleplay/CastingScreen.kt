package com.whitemoon319.ocvault.ui.roleplay

import android.net.Uri
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.stampText
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.security.MessageDigest

internal const val CASTING_ROUTE = "casting/{project}/{id}/{anchor}/{before}?world={world}&event={event}"

internal fun setupRoute(project: String, oc: String, at: SliceAnchor, world: String? = null): String {
    val path = "casting/${Uri.encode(project)}/${Uri.encode(oc)}/${Uri.encode(encodeStamp(at.stamp))}/${at.before}"
    val args = listOfNotNull(world?.let { "world=" + Uri.encode(it) }, at.eventId?.let { "event=" + Uri.encode(it) })
    return if (args.isEmpty()) path else path + "?" + args.joinToString("&")
}

@Composable
internal fun frozenMoment(era: com.whitemoon319.ocvault.data.model.Era, anchor: SliceAnchor, group: Boolean = false): String {
    val day = stampText(listOf(era), anchor.stamp)
    if (anchor.eventId != null) return day + " · #" + anchor.eventId.take(8) + " · " + pointSide(anchor.before)
    return day + " · " + if (group) tr(if (anchor.before) R.string.gp_before else R.string.gp_after)
        else tr(if (anchor.before) R.string.slice_before else R.string.slice_through)
}

@Composable
internal fun moment(session: RoleplaySession) = frozenMoment(session.era, session.anchor)

internal fun LazyListScope.sessions(
    history: List<RoleplaySession>?, anchor: SliceAnchor?, ready: Boolean,
    busyId: String?, onCreate: () -> Unit, onOpen: (String) -> Unit,
    onEdit: (RoleplaySession) -> Unit, onDelete: (RoleplaySession) -> Unit,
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
        SessionRow(session, session.id == busyId, false, onOpen, onEdit, onDelete)
    }
}

@Composable
internal fun DialogueBar(title: String, subtitle: String?, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    OcTopAppBar(title = title, subtitle = subtitle, navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.label_back)) }
    }, actions = actions)
}

@Composable
internal fun DetailHeading(detail: Detail, peerId: String? = null) {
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
    Hint(detail.knowledgeMode?.let { knowledgeLabel(it) } ?: tr(label))
    detail.time?.let { date ->
        Hint(when {
            date.day > 0 -> tr(R.string.tl_d_ymd, date.era, date.year, date.month, date.day)
            date.month > 0 -> tr(R.string.tl_d_ym, date.era, date.year, date.month)
            else -> tr(R.string.tl_d_y, date.era, date.year)
        })
    }
}

@Composable
internal fun DetailText(detail: Detail, peerId: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        DetailHeading(detail, peerId)
        if (detail.knowledgeMode == KnowledgeMode.Secret) Hint(tr(R.string.slice_secret_hint))
        Entry(detail.label, detail.text)
        detail.intensity?.let { Hint(tr(R.string.red_intensity, it)) }
    }
}

@Composable
internal fun RecastScreen(vm: VaultViewModel, id: String, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val drafts = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var dirty by rememberSaveable(id) { mutableStateOf(false) }
    val result by remember(id) { vm.roleplay.observe(id).map { true to it } }
        .collectAsStateWithLifecycle(false to null)
    val chat = result.second
    if (chat == null || chat.readOnly) {
        val submission by viewModel<OpeningTask>().request.state.collectAsStateWithLifecycle()
        LaunchedEffect(submission.created) { submission.created?.let(onCreated) }
        val dismiss = guardedExit(dirty, submission.saving || submission.created != null, close = onBack)
        androidx.activity.compose.BackHandler { dismiss() }
        Scaffold(topBar = { DialogueBar(tr(R.string.rp_setup), null, dismiss) }) { pad ->
            Text(tr(when {
                !result.first -> R.string.slice_loading
                chat == null -> R.string.rp_missing
                else -> R.string.rp_conflict
            }), Modifier.padding(pad).padding(Spacing.listHorizontal))
        }
    } else {
        val old = chat.session
        drafts.SaveableStateProvider(id) {
            CastingScreen(vm, old.projectId, old.ocId, encodeStamp(old.anchor.stamp), old.anchor.before,
                onBack, onCreated, previous = old, onDirty = { dirty = it })
        }
    }
}

@Composable
internal fun CastingScreen(
    vm: VaultViewModel, project: String, oc: String, encoded: String, before: Boolean,
    onBack: () -> Unit, onCreated: (String) -> Unit,
    previous: RoleplaySession? = null, rootId: String? = previous?.rootId, eventId: String? = previous?.anchor?.eventId,
    onDirty: (Boolean) -> Unit = {},
) = if (!com.whitemoon319.ocvault.ui.time.originalScope(vm, project, oc)) {
    Scaffold(topBar = { DialogueBar(tr(R.string.rp_setup), null, onBack) }) { pad ->
        Text(tr(R.string.mt_main_scope), Modifier.padding(pad).padding(Spacing.listHorizontal))
    }
} else key(project, oc, encoded, before, rootId, eventId) {
    val draft = rememberCastingDraft(previous)
    val task = viewModel<OpeningTask>().request
    val submission by task.state.collectAsStateWithLifecycle()
    val saving = submission.saving || submission.created != null
    LaunchedEffect(submission.created) { submission.created?.let(onCreated) }
    var optionsChanged by rememberSaveable { mutableStateOf(false) }
    val originalPoint = remember { runCatching { decodeStamp(encoded) }.getOrNull()?.let { SliceAnchor(it, before, eventId) } }
    var chosen by formValue { originalPoint }
    val anchor = chosen
    var choosing by rememberSaveable { mutableStateOf(false) }
    val dirty = anchor != originalPoint || optionsChanged || draft.changedFrom(previous)
    SideEffect { onDirty(dirty) }
    val selections = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var refreshed by rememberSaveable { mutableStateOf(false) }
    val dismiss = guardedExit(dirty, saving, close = onBack)
    androidx.activity.compose.BackHandler { dismiss() }
    val read by remember { vm.characters.observe(project, oc) }.collectAsStateWithLifecycle(ArchiveRead.Loading)
    val archive = (read as? ArchiveRead.Ready)?.archive
    var initial by rememberSaveable { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<Casting?>(null) }
    var resolved by remember { mutableStateOf<CharacterArchive?>(null) }
    var revision by remember { mutableStateOf<String?>(null) }
    if (choosing && !saving && archive != null) {
        val tables by vm.countryReigns.collectAsStateWithLifecycle()
        MomentPicker(archive.timeline, anchor, { choosing = false }, tables, archive.worldData) { point ->
            choosing = false
            if (point != anchor) {
                initial?.let { selections.removeState(it) }
                chosen = point
                refreshed = true
                initial = null
                revision = null
                current = null
                resolved = null
                optionsChanged = false
            }
        }
    }
    LaunchedEffect(archive, anchor) {
        val next = withContext(Dispatchers.Default) {
            if (archive != null && anchor != null) {
                val cast = archive.casting(anchor, rootId) ?: return@withContext null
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
    val casting = remember(current, initial, revision, archive, previous, anchor) {
        current?.takeIf { initial == revision && archive != null &&
            (previous == null || previous.anchor != anchor || previous.compareWith(it).current != null) }
    }
    val loaded = resolved == archive
    Scaffold(contentWindowInsets = WindowInsets(0,0,0,0), containerColor = MaterialTheme.colorScheme.background,
        topBar = { DialogueBar(tr(R.string.rp_setup), casting?.name, dismiss) }) { pad ->
        val body = Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()
        if (casting == null) {
            Column(body.verticalScroll(rememberScrollState()).padding(Spacing.listHorizontal),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                when {
                    read == ArchiveRead.Loading || !loaded -> Hint(tr(R.string.slice_loading))
                    current != null && revision != initial -> {
                        Text(tr(R.string.rp_refresh_hint))
                        Button(enabled = !saving, onClick = {
                            initial?.let { selections.removeState(it) }
                            refreshed = true
                            initial = revision
                            optionsChanged = false
                        }) {
                            Text(tr(R.string.rp_refresh_cast))
                        }
                    }
                    else -> {
                        val clock = if (anchor != null && archive != null) SliceClock(archive.timeline, anchor) else null
                        val disputed = if (clock == null || archive == null) emptySet() else
                            com.whitemoon319.ocvault.data.model.DayIndex(archive.timeline).disputedFields(clock::includes)[oc].orEmpty()
                        Text(tr(when {
                            "name" in disputed -> R.string.point_name_dispute
                            anchor?.eventId != null && clock?.cutoff == null -> R.string.point_lost
                            else -> R.string.point_permissions
                        }))
                    }
                }
                if (archive != null && loaded) {
                    anchor?.let { Text(pointLabel(archive.timeline, it)) }
                    TextButton(tr(R.string.point_pick), { choosing = true }, enabled = !saving)
                }
                listOf(draft.description.value, draft.scene.value, draft.supplement.value)
                    .filter(String::isNotBlank).forEach { androidx.compose.foundation.text.selection.SelectionContainer { Text(it) } }
            }
        } else selections.SaveableStateProvider(requireNotNull(initial)) {
            val heading = if (archive != null && anchor?.eventId != null) pointLabel(archive.timeline, anchor) else null
            CastingForm(casting, body, loaded, previous, refreshed, draft, saving, submission.failed, heading, { choosing = true }, { optionsChanged = it }) { session ->
                task.submit(session.id) { vm.roleplay.create(session, casting) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CastingForm(
    casting: Casting, modifier: Modifier, ready: Boolean, previous: RoleplaySession?,
    refreshed: Boolean, draft: CastingDraft, saving: Boolean, error: Boolean, heading: String?, choose: () -> Unit, changed: (Boolean) -> Unit,
    create: (RoleplaySession) -> Unit,
) {
    var scene by draft.scene
    var mode by draft.mode
    var peerId by draft.peer
    var description by draft.description
    var supplement by draft.supplement
    var memoryTools by draft.tools
    val peer = if (mode == IdentityMode.Character) casting.contacts.firstOrNull { it.id == peerId } else null
    val valid = mode != IdentityMode.Character || peer != null
    val identity = if (valid) Identity(mode, description.trim(), peer) else Identity()
    var selected by rememberSaveable(casting) {
        mutableStateOf(openingOptions(refreshed) { previous?.let { casting.reselect(it) } ?: casting.defaults })
    }
    var onDemand by rememberSaveable(casting) {
        mutableStateOf(openingOptions(refreshed) { previous?.let { casting.reselect(it, lookupOnly = true) }.orEmpty() })
    }
    fun clearBoundSelections() {
        selected = selected.filter { casting.options[it].ruleKey !in casting.audiences }
        onDemand = onDemand.filter { it in selected }
    }
    val visible = remember(casting, identity) { casting.options.indices.filter { casting.permits(casting.options[it], identity) } }
    val allowed = remember(visible, selected) { visible.filter { it in selected } }
    val eligible = remember(casting, allowed) { allowed.filter { casting.options[it].sliceTool != null } }
    val original = remember(casting, previous) { previous?.let { casting.reselect(it) } ?: casting.defaults }
    val deferredOriginal = remember(casting, previous) { previous?.let { casting.reselect(it, lookupOnly = true) }.orEmpty() }
    SideEffect {
        changed(selected.toSet() != original.toSet() || onDemand.toSet() != deferredOriginal.toSet())
    }
    val snapshot = remember(casting, scene, selected, identity, supplement, memoryTools, onDemand) {
        casting.freeze(allowed, scene, identity, supplement, memoryTools, onDemand.filter { it in allowed })
    }
    val size = remember(snapshot) { RoleplayPrompt.system(snapshot).length }
    val lookupSize = remember(snapshot.lookup) { snapshot.lookupSize }
    val fits = size <= RoleplayPrompt.MAX_SYSTEM && lookupSize <= MAX_LOOKUP
    BoxWithConstraints(modifier) {
        val footerHeight = minOf(180.dp, maxHeight * 0.45f)
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Spacing.listHorizontal),
                verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
                item {
                    SectionTitle(heading ?: moment(snapshot))
                    TextButton(tr(R.string.point_pick), choose, enabled = ready && !saving)
                    if (refreshed || previous != null && previous.orderDigest != casting.orderDigest)
                        Hint(tr(R.string.point_confirm_grants))
                    if (casting.rootId != null) Hint(tr(R.string.hub_strict))
                    snapshot.persona.age?.let { Hint(tr(R.string.slice_age, it)) }
                    Spacer(Modifier.height(Spacing.sm))
                    Hint(tr(if (previous == null) R.string.rp_scope else R.string.rp_diff_scope))
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        IdentityPicker(casting, mode, peer, !saving, {
                            if (mode != it) clearBoundSelections()
                            mode = it
                        }, {
                            if (peerId != it) clearBoundSelections()
                            peerId = it
                        })
                        if (casting.audiences.isNotEmpty()) Hint(tr(R.string.rp_vis_filtered))
                        if (peer != null) PartnerPreview(snapshot)
                        CastingTextField(description, tr(R.string.rp_description), !saving) { description = it }
                        CastingTextField(scene, tr(R.string.rp_scene_only), !saving, minLines = 2) { scene = it }
                        CastingTextField(supplement, tr(R.string.rp_extra), !saving, minLines = 2) { supplement = it }
                        Hint(tr(R.string.rp_extra_hint))
                        MemoryToolChoice(memoryTools, !saving, temporary = false) { memoryTools = it }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Hint(tr(R.string.rp_lookup_choose))
                        if (eligible.isNotEmpty()) {
                            val all = eligible.size == snapshot.lookup.size
                            OcTextButtonEx(tr(if (all) R.string.rp_lookup_reset else R.string.rp_lookup_bulk),
                                { onDemand = if (all) emptyList() else eligible }, enabled = !saving)
                        }
                        if (snapshot.lookup.isNotEmpty()) LookupSummary(snapshot)
                    }
                }
                items(visible, key = { "option-$it" }) { index ->
                    val checked = index in selected
                    val detail = casting.options[index]
                    Column {
                        if (peer != null && detail.ruleKey in casting.audiences)
                            Hint(tr(R.string.rp_vis_bound, partnerLabel(casting, peer)))
                        Row(Modifier.fillMaxWidth().toggleable(checked, !saving, Role.Checkbox) {
                            if (checked) onDemand = onDemand - index
                            selected = if (checked) selected - index else selected + index
                        }.padding(vertical = Spacing.xs)) {
                            Checkbox(checked, null, enabled = !saving)
                            Column(Modifier.weight(1f)) { DetailText(detail, peer?.id) }
                        }
                        if (checked && detail.sliceTool != null) {
                            val deferred = index in onDemand
                            Actions {
                                OcFilterChip(!deferred, { onDemand = onDemand - index },
                                    { Text(tr(R.string.rp_lookup_always)) }, enabled = !saving)
                                OcFilterChip(deferred, { if (!deferred) onDemand = onDemand + index },
                                    { Text(tr(R.string.rp_lookup_mode)) }, enabled = !saving)
                            }
                        }
                    }
                }
                item { Hint(tr(R.string.rp_sync)) }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = footerHeight).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.listHorizontal, vertical = Spacing.xs)) {
                Hint(tr(R.string.rp_size, snapshot.persona.details.size, size, RoleplayPrompt.MAX_SYSTEM))
                if (snapshot.lookup.isNotEmpty()) Hint(tr(R.string.rp_lookup_size, snapshot.lookup.size, lookupSize, MAX_LOOKUP))
                if (size > RoleplayPrompt.MAX_SYSTEM) Text(tr(R.string.rp_too_long), color = MaterialTheme.colorScheme.error)
                if (lookupSize > MAX_LOOKUP) Text(tr(R.string.rp_lookup_long), color = MaterialTheme.colorScheme.error)
                if (error) Text(tr(R.string.rp_stale), color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    create(snapshot)
                }, enabled = ready && valid && fits && !saving, modifier = Modifier.fillMaxWidth()) { Text(tr(R.string.rp_create)) }
            }
        }
    }
}

@Composable
private fun CastingTextField(
    value: String, label: String, enabled: Boolean, minLines: Int = 1, update: (String) -> Unit,
) {
    var rejected by remember(value) { mutableStateOf(false) }
    TextField(value, {
        rejected = it.length > RoleplayPrompt.MAX_INPUT && it.length >= value.length
        if (!rejected) update(it)
    }, Modifier.fillMaxWidth(), label = label, minLines = minLines, enabled = enabled)
    InputLimitHint(value, rejected)
}
