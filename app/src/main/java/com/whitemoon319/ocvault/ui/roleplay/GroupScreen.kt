package com.whitemoon319.ocvault.ui.roleplay

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.core.content.edit
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.activity.compose.BackHandler
import com.whitemoon319.ocvault.ui.timeline.StampField
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun groupRoute(pid: String, event: String? = null, members: List<String> = emptyList(),
    date: Stamp? = null, before: Boolean = event != null, point: String? = null) =
    "groups/${Uri.encode(pid)}?event=${Uri.encode(event.orEmpty())}&members=${Uri.encode(Json.encodeToString(members))}&date=${Uri.encode(encodeStamp(date))}&before=$before" +
        (point?.let { "&point=" + Uri.encode(it) } ?: "")

@Composable
internal fun GroupScreen(vm: VaultViewModel, pid: String, eventId: String?, seed: String?, date: String?, initialBefore: Boolean, point: String? = null, back: () -> Unit) {
    val current by vm.currentProjectId.collectAsStateWithLifecycle()
    val axis by vm.timeline.collectAsStateWithLifecycle()
    val people by vm.ocs.collectAsStateWithLifecycle()
    val running by vm.groupController.active.collectAsStateWithLifecycle()
    val rooms by remember(pid) { vm.groups.rooms(pid) }.collectAsStateWithLifecycle(null)
    val session by vm.session.collectAsStateWithLifecycle()
    val prefs = LocalContext.current.getSharedPreferences("group_casts", 0)
    val key = "${vm.reignDisplayOwner}/${session?.userId.orEmpty()}/$pid"
    var presets by remember(key) { mutableStateOf(runCatching {
        Json.decodeFromString<List<GroupPreset>>(prefs.getString(key, null) ?: "[]")
    }.getOrDefault(emptyList())) }
    fun store(next: List<GroupPreset>) {
        prefs.edit { putString(key, Json.encodeToString(next)) }
        presets = next
    }
    val event = axis.events.singleOrNull { it.id == eventId }
    val ids = remember(seed) { runCatching { Json.decodeFromString<List<String>>(seed ?: "[]") }.getOrDefault(emptyList()) }
    var roomId by rememberSaveable(pid) { mutableStateOf<String?>(null) }
    var creating by rememberSaveable(pid) { mutableStateOf(point != null || eventId != null || ids.isNotEmpty()) }
    var useSeed by rememberSaveable(pid) { mutableStateOf(true) }
    var preset by formValue<GroupPreset?> { null }
    var recast by formValue<SliceAnchor?> { null }
    var removing by remember { mutableStateOf<GroupPreset?>(null) }
    val castingExit = remember { mutableStateOf<(() -> Unit)?>(null) }
    fun close() {
        if (!creating && roomId == null) back()
        else { roomId = null; creating = false; preset = null; recast = null; useSeed = false }
    }
    val goBack = { if (creating) castingExit.value?.invoke() ?: close() else close() }
    BackHandler(creating || roomId != null) { goBack() }
    removing?.let { saved ->
        OcDialog(onDismissRequest = { removing = null }, title = { Text(tr(R.string.gp_presets)) },
            text = { Text(tr(R.string.gp_remove_cast, saved.title)) },
            confirmButton = { TextButton(tr(R.string.tl_delete), { store(presets - saved); removing = null }) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { removing = null }) })
    }
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), containerColor = MaterialTheme.colorScheme.background,
        topBar = { DialogueBar(tr(if (creating) R.string.gp_new else R.string.gp_title),
        rooms?.find { it.id == roomId }?.title, goBack) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding().padding(horizontal = Spacing.listHorizontal)) {
            val id = roomId
            when {
                current != pid || axis.projectId != pid || rooms == null -> Hint(tr(R.string.slice_loading))
                creating -> GroupCasting(vm, axis, people.filter { it.projectId == pid },
                    event.takeIf { useSeed }, preset ?: GroupPreset("", if (useSeed) event?.actorIds ?: ids else emptyList()),
                    if (useSeed) date?.let { runCatching { decodeStamp(it) }.getOrNull() } ?: event?.stamp else recast?.stamp,
                    presets, if (useSeed) initialBefore else recast?.before ?: false,
                    if (useSeed) point else recast?.eventId, castingExit, ::close,
                    { saved -> store(listOf(saved) + presets.filterNot { it.title == saved.title }) },
                    { created -> roomId = created; creating = false; useSeed = false; recast = null; preset = null })
                id != null -> key(id) {
                    val thread by remember(pid, id) { vm.groups.observe(pid, id) }.collectAsStateWithLifecycle(null)
                    val chat = thread
                    if (rooms.orEmpty().none { it.id == id }) Hint(tr(R.string.gp_changed))
                    else if (chat == null) Hint(tr(R.string.slice_loading))
                    else GroupConversation(vm, chat, axis, { close() }, {
                        preset = chat.room.preset(); recast = chat.room.anchor; roomId = null; creating = true; useSeed = false
                    })
                }
                else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
                    item { TextButton("+ " + tr(R.string.gp_new), { creating = true; useSeed = false }) }
                    running?.takeIf { it.busy }?.let { currentRun ->
                        item { TextButton(tr(R.string.rp_stop) + " · ${currentRun.index + 1}/${currentRun.order.size}",
                            { vm.groupController.stop(currentRun) }) }
                    }
                    if (presets.isNotEmpty()) item { Hint(tr(R.string.gp_presets)) }
                    items(presets) { p ->
                        Actions {
                            TextButton(p.title, { preset = p; creating = true; useSeed = false })
                            TextButton(tr(R.string.tl_delete), { removing = p })
                        }
                    }
                    item { Hint(tr(R.string.gp_history)) }
                    items(rooms.orEmpty(), key = { it.id }) { room ->
                        Column(Modifier.fillMaxWidth().clickable { roomId = room.id }.padding(vertical = Spacing.snug)) {
                            Text((if (room.pinned) "★ " else "") + room.title, style = MaterialTheme.typography.titleMedium)
                            Hint(frozenMoment(room.era, room.anchor, group = true) + " · " + room.members.joinToString { it.name })
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/** Stable author-only suffixes. Extend colliding prefixes until all members are identifiable. */
internal fun memberSuffixes(ids: List<String>): Map<String, String> {
    val distinct = ids.distinct()
    var length = 6
    while (distinct.map { it.take(length) }.toSet().size < distinct.size) length++
    return distinct.associateWith { " · #" + it.take(length) }
}

@Composable
private fun GroupCasting(vm: VaultViewModel, axis: Timeline, people: List<Oc>, event: TimelineEvent?,
    preset: GroupPreset, date: Stamp?, presets: List<GroupPreset>, initialBefore: Boolean, initialEvent: String?,
    exit: MutableState<(() -> Unit)?>, close: () -> Unit, savePreset: (GroupPreset) -> Unit, created: (String) -> Unit) {
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val display = com.whitemoon319.ocvault.ui.timeline.rememberReignDisplay(vm, axis, worlds, false, {}) { detail = it.id }
    detail?.let { id ->
        com.whitemoon319.ocvault.ui.timeline.EventDetails(axis, people, id) { detail = null }
    }
    val pid = axis.projectId
    val narrator = tr(R.string.gp_narrator)
    val initialTitle = preset.title.ifBlank { event?.title.orEmpty() }.take(80)
    var title by rememberSaveable { mutableStateOf(initialTitle) }
    var scene by rememberSaveable { mutableStateOf(preset.scene) }
    var selected by formValue { preset.ids.distinct() }
    var stamp by formValue { date }
    var before by rememberSaveable { mutableStateOf(initialBefore) }
    var eventPoint by rememberSaveable { mutableStateOf(initialEvent) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var author by rememberSaveable { mutableStateOf(narrator) }
    var play by rememberSaveable { mutableStateOf<String?>(null) }
    var late by formValue { emptySet<String>() }
    var overwrite by remember { mutableStateOf<GroupPreset?>(null) }
    val template = GroupPreset(title.trim(), selected, scene.trim())
    val stored = template in presets
    overwrite?.let { proposal ->
        OcDialog(onDismissRequest = { overwrite = null }, title = { Text(tr(R.string.gp_presets)) },
            text = { Text(tr(R.string.gp_overwrite, proposal.title)) },
            confirmButton = { TextButton(tr(R.string.gp_replace), { savePreset(proposal); overwrite = null }) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { overwrite = null }) })
    }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val anchor = stamp?.let { SliceAnchor(it, before, eventPoint) }
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    val suffixes = remember(people, selected) { memberSuffixes(people.map { it.id } + selected) }
    if (choosing) MomentPicker(axis, anchor, { choosing = false }, tables, worlds) { picked ->
        stamp = picked.stamp
        before = picked.before
        eventPoint = picked.eventId
        choosing = false
    }
    val clock = remember(axis, anchor) { anchor?.let { SliceClock(axis, it) } }
    val digest = remember(clock) { clock?.orderDigest() }
    val pair = key(selected, stamp, eventPoint, axis, people) {
        val choices by produceState<Map<String, Pair<Casting?, Casting?>>?>(null) {
            val point = anchor ?: return@produceState
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                selected.associateWith { id ->
                    val a = (vm.characters.current(pid, id) as? ArchiveRead.Ready)?.archive
                        ?.takeIf { point.eventId == null || it.timeline == axis }
                    a?.casting(point.copy(before = true)) to a?.casting(point.copy(before = false))
                }
            }
        }
        choices
    }
    val cast = pair.orEmpty().mapValues { if (before) it.value.first else it.value.second }
    var savedGrants by formValue { emptyMap<String, Set<Int>>() }
    val keys = remember(cast) { cast.mapValues { it.value?.grantKey() } }
    val grants = keys.mapValues { savedGrants[it.value].orEmpty() }
    var grantsChanged by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(keys, pair != null) {
        if (pair != null && savedGrants.keys.any { it !in keys.values }) {
            savedGrants = savedGrants.filterKeys { it in keys.values }
            grantsChanged = true
        }
    }
    val dirty = (!stored && (title != initialTitle || scene != preset.scene || selected != preset.ids.distinct())) ||
        stamp != date || eventPoint != initialEvent || before != initialBefore || author != narrator ||
        play != null || late.isNotEmpty() || savedGrants.isNotEmpty()
    val dismiss = rememberUpdatedState(guardedExit(dirty, saving, close = close))
    DisposableEffect(exit) {
        exit.value = { dismiss.value() }
        onDispose { exit.value = null }
    }
    val sameDay = axis.events.filter { anchor != null && TimelineMath.orderKey(axis.eras, it.stamp) == TimelineMath.orderKey(axis.eras, anchor.stamp) }
    val era = anchor?.let { TimelineMath.eraOf(axis.eras, it.stamp.eraId) }
    val eligible = anchor != null && era != null && clock?.cutoff != null && selected.size >= 2 && title.isNotBlank() &&
        cast.values.all { it?.orderDigest == digest } &&
        selected.all { !cast[it]?.name.isNullOrBlank() } && (selected - late).isNotEmpty() &&
        (if (play != null) play in selected && play !in late else author.isNotBlank())
    val members = remember(cast, play, grants, selected) {
        selected.mapNotNull { id -> cast[id]?.groupMember(if (id == play) emptySet() else grants[id].orEmpty()) }
    }
    val draft = if (anchor != null && era != null && members.size == selected.size)
        GroupRoom("draft", pid, title.trim(), anchor, era, members, (selected - late).toSet(),
            cast[play]?.name ?: author.trim(), 0L, play, scene.trim(),
            anchor.eventId ?: event?.takeIf { it.stamp == anchor.stamp }?.id, orderDigest = digest)
        else null
    val sizes = remember(draft) { draft?.let { room ->
        val preview = GroupThread(room, emptyList())
        room.members.filter { it.ocId != room.authorOc }.associate { it.ocId to preview.instructions(it).length }
    }.orEmpty() }
    val ready = eligible && draft?.valid() == true && sizes.values.all { it <= RoleplayPrompt.MAX_SYSTEM }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Spacing.snug),
        verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical)) {
        TextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), label = tr(R.string.rp_title), singleLine = true)
        StampField(tr(R.string.gp_date), stamp, axis.eras) { stamp = it; eventPoint = null }
        TextButton(tr(R.string.point_pick), { choosing = true })
        if (anchor != null) {
            com.whitemoon319.ocvault.ui.timeline.EventReigns(display, anchor.stamp)
            if (anchor.eventId != null) {
                Text(pointLabel(axis, anchor))
                if (clock?.cutoff == null) Hint(tr(R.string.point_lost))
                else {
                    Hint(tr(R.string.point_chat))
                    if (clock.between) Hint(tr(R.string.point_partial))
                }
            }
            Actions {
                for (side in listOf(true, false)) {
                    val label = if (anchor.eventId == null) tr(if (side) R.string.gp_before else R.string.gp_after) else pointSide(side)
                    GroupChoice(before == side, label) { before = side }
                }
                if (anchor.eventId != null) TextButton(tr(R.string.point_whole), { eventPoint = null })
            }
            if (anchor.eventId == null && sameDay.isNotEmpty())
                Hint(tr(R.string.gp_whole) + " " + sameDay.joinToString { it.title.ifBlank { "…" } })
        }
        TextField(scene, { scene = it.take(2000) }, Modifier.fillMaxWidth(), label = tr(R.string.gp_scene))
        Hint(tr(R.string.gp_choose))
        if (people.isEmpty()) Hint(tr(R.string.rp_hub_no_oc))
        for (id in selected.filter { key -> people.none { it.id == key } }) {
            TextButton(tr(R.string.reign_missing) + suffixes[id].orEmpty() + " ×", { selected = selected - id; if (play == id) play = null })
        }
        for (oc in people) key(oc.id) {
            GroupChoice(oc.id in selected, oc.name.ifBlank { tr(R.string.ed_untitled) } + suffixes[oc.id].orEmpty()) {
                if (oc.id in selected) {
                    selected = selected - oc.id; late = late - oc.id
                    if (play == oc.id) play = null
                } else selected = selected + oc.id
            }
        }
        if (play == null) TextField(author, { author = it.take(80) }, Modifier.fillMaxWidth(),
            label = tr(R.string.gp_author), singleLine = true)
        Hint(tr(R.string.gp_authorize))
        if (grantsChanged) Hint(tr(R.string.gp_refresh))
        for (id in selected) key(id) {
            HorizontalDivider()
            val versions = pair?.get(id)
            val active = cast[id]
            Text(people.find { it.id == id }?.name.orEmpty() + suffixes[id].orEmpty(), style = MaterialTheme.typography.titleMedium)
            if (versions != null) {
                val left = versions.first
                val right = versions.second
                val old = left?.options.orEmpty().filter { left?.permits(it, Identity()) == true }
                val new = right?.options.orEmpty().filter { right?.permits(it, Identity()) == true }
                var diff by remember { mutableStateOf(false) }
                TextButton(tr(R.string.gp_compare), { diff = !diff })
                if (diff) {
                    for ((label, snapshot, delta) in listOf(Triple(R.string.gp_before, left, old - new.toSet()),
                        Triple(R.string.gp_after, right, new - old.toSet()))) {
                        val side = if (eventPoint == null) tr(label) else pointSide(label == R.string.gp_before)
                        Hint(side + " · " + (snapshot?.name ?: tr(R.string.gp_blocked)) + suffixes[id].orEmpty() + " " + (snapshot?.age ?: ""))
                        delta.forEach { DetailText(it) }
                    }
                }
            }
            if (active == null) {
                val conflict = remember(axis, clock, id) {
                    clock != null && "name" in DayIndex(axis).disputedFields(clock::includes)[id].orEmpty()
                }
                Hint(tr(when {
                    anchor == null -> R.string.rp_choose
                    pair == null -> R.string.slice_loading
                    conflict -> R.string.point_name_dispute
                    else -> R.string.gp_blocked
                }))
            } else {
                Text(active.name + suffixes[id].orEmpty() + " · " + (active.age ?: "—"))
                GroupChoice(id == play, tr(R.string.gp_play)) { play = id.takeUnless { it == play }; late = late - id }
                if (id != play) {
                    GroupChoice(id in late, tr(R.string.gp_late)) { late = if (id in late) late - id else late + id }
                    val chosen = grants[id].orEmpty()
                    sizes[id]?.let { size ->
                        Hint(tr(R.string.gp_length, size, RoleplayPrompt.MAX_SYSTEM))
                        if (size > RoleplayPrompt.MAX_SYSTEM) Hint(tr(R.string.gp_long, active.name + suffixes[id].orEmpty()))
                    }
                    var details by remember { mutableStateOf(false) }
                    TextButton(tr(R.string.gp_material, chosen.size), { details = !details })
                    if (details) for ((i, item) in active.options.withIndex()) {
                        if (!active.permits(item, Identity())) continue
                        val grantKey = requireNotNull(keys[id])
                        val toggle = { checked: Boolean ->
                            grantsChanged = false
                            val next = if (checked) chosen + i else chosen - i
                            savedGrants = if (next.isEmpty()) savedGrants - grantKey else savedGrants + (grantKey to next)
                        }
                        Row(Modifier.fillMaxWidth().toggleable(i in chosen, role = Role.Checkbox, onValueChange = toggle)
                            .padding(vertical = Spacing.sm), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Checkbox(i in chosen, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics { })
                            Column(Modifier.weight(1f)) { DetailText(item) }
                        }
                    }
                }
            }
        }
        TextButton(tr(if (stored) R.string.gp_saved else R.string.gp_save_cast), {
            if (presets.any { it.title == template.title }) overwrite = template else savePreset(template)
        }, enabled = !stored && title.isNotBlank() && selected.size >= 2)
        if (failed) Hint(tr(R.string.gp_changed))
        TextButton(tr(R.string.gp_open), {
            if (draft != null && ready && !saving) {
                val room = draft.copy(id = newId(), createdAt = nowMs())
                saving = true
                scope.launch {
                    failed = !runCatching { vm.groups.create(room) }.getOrDefault(false)
                    saving = false
                    if (!failed) created(room.id)
                }
            }
        }, enabled = ready && !saving)
        Spacer(Modifier.height(Spacing.sectionGap))
    }
}

@Composable
internal fun GroupChoice(selected: Boolean, label: String, click: () -> Unit) {
    OcFilterChip(selected, click, { Text(label) })
}
