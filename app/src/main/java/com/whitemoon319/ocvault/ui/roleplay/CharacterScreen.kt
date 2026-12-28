package com.whitemoon319.ocvault.ui.roleplay

import android.net.Uri
import com.whitemoon319.ocvault.data.time.mainCauses
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.theme.Radius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.ai.AiConfig
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.OcAvatar
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal fun encodeStamp(stamp: Stamp?) = stamp?.let { Json.encodeToString(Stamp.serializer(), it) } ?: "base"
internal fun decodeStamp(encoded: String) =
    if (encoded == "base") null else Json.decodeFromString(Stamp.serializer(), encoded)

internal fun sliceRoute(project: String, id: String, stamp: Stamp?) =
    "slice/${Uri.encode(project)}/${Uri.encode(id)}/${Uri.encode(encodeStamp(stamp))}"

internal fun pointRoute(project: String, id: String, anchor: SliceAnchor) =
    sliceRoute(project, id, anchor.stamp) + "?tool=" + (if (anchor.before) "before" else "after") +
        (anchor.eventId?.let { "&event=" + Uri.encode(it) } ?: "")

internal enum class Panel(val label: Int) {
    Profile(R.string.slice_tab_profile), Knowledge(R.string.slice_tab_knowledge),
    Play(R.string.rp_tab), Review(R.string.slice_tab_lint)
}

@Composable
internal fun CharacterScreen(
    vm: VaultViewModel, projectId: String, id: String, initial: String,
    onSetup: (SliceAnchor) -> Unit, onChat: (String) -> Unit, startPanel: Panel = Panel.Profile, initialBefore: Boolean = false,
    initialEvent: String? = null, onBack: () -> Unit,
) = if (com.whitemoon319.ocvault.ui.time.showHistoryIfActive(vm, com.whitemoon319.ocvault.ui.time.Shelf.Cast, onBack)) {
    Unit
} else key(projectId, id) {
    val savedContent = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val source = remember { vm.characters.observe(projectId, id) }
    val read by source.collectAsStateWithLifecycle(ArchiveRead.Loading)
    val archive = (read as? ArchiveRead.Ready)?.archive
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = tr(R.string.slice_title),
                subtitle = archive?.project?.name?.takeIf(String::isNotBlank),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(R.string.label_back))
                    }
                },
            )
        },
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).navigationBarsPadding().imePadding()
        if (archive == null) {
            Text(tr(when (read) {
                ArchiveRead.Loading -> R.string.slice_loading
                ArchiveRead.TimelineError -> R.string.slice_invalid
                ArchiveRead.Conflict -> R.string.slice_conflict
                else -> R.string.slice_missing
            }), modifier.padding(Spacing.listHorizontal))
        } else {
            savedContent.SaveableStateProvider(id) {
                CharacterContent(vm, archive, initial, modifier, onSetup, onChat, startPanel, initialBefore, initialEvent)
            }
        }
    }
}

@Composable
private fun CharacterContent(
    vm: VaultViewModel, archive: CharacterArchive, initial: String, modifier: Modifier,
    onSetup: (SliceAnchor) -> Unit, onChat: (String) -> Unit, startPanel: Panel, initialBefore: Boolean, initialEvent: String?,
) {
    var panel by rememberSaveable { mutableStateOf(startPanel) }
    var encoded by rememberSaveable { mutableStateOf(initial) }
    var before by rememberSaveable { mutableStateOf(initialBefore) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var managing by rememberSaveable { mutableStateOf(false) }
    // Keep the original revision for the repository's concurrent edit check.
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    val at = remember(encoded) { decodeStamp(encoded) }
    var event by rememberSaveable { mutableStateOf(initialEvent) }
    var chooseEvent by rememberSaveable { mutableStateOf(false) }
    var tryDay by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val anchor = at?.let { SliceAnchor(it, before, event) }
    val timeline = archive.timeline
    val index = remember(timeline) { DayIndex(timeline) }
    val dateEvents = remember(index, at) { at?.let(index::sameDay).orEmpty() }
    val exact = anchor?.eventId != null
    val between = remember(anchor, index) { anchor?.eventId?.let { index.boundary(anchor.stamp, it, before)?.between } == true }
    val disputes = remember(index, anchor, archive.subject.id) {
        if (anchor == null) emptyMap() else index.disputes(archive.subject.id, SliceClock(timeline, anchor)::includes)
    }
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    if (chooseEvent) MomentPicker(timeline, anchor, { chooseEvent = false }, tables, archive.worldData) {
        encoded = encodeStamp(it.stamp)
        event = it.eventId
        before = it.before
        chooseEvent = false
    }
    source?.let { com.whitemoon319.ocvault.ui.timeline.EventDetails(timeline, archive.cast.values.toList(), it) { source = null } }
    tryDay?.let { id -> key(timeline.projectId, id) {
        com.whitemoon319.ocvault.ui.timeline.DayOrderDialog(vm, timeline, id, archive.cast.values.toList(),
            { tryDay = null }, preferredPerson = archive.subject.id)
    } }
    var comparing by rememberSaveable { mutableStateOf(false) }
    if (comparing) {
        CompareMoments(archive, tables, anchor, { comparing = false }) { note ->
            comparing = false
            panel = Panel.Knowledge
            managing = true
            draft = Json.encodeToString(KnowledgeNote.serializer(), note)
        }
    }
    val reviewTab = panel == Panel.Review
    val play = panel == Panel.Play
    var visibility by rememberSaveable { mutableStateOf(false) }
    val history = if (play) remember(archive.project.id, archive.subject.id) {
        vm.roleplay.sessions(archive.project.id, archive.subject.id)
    }.collectAsStateWithLifecycle(initialValue = null).value else null
    val generating = if (play) vm.dialogue.active.collectAsStateWithLifecycle().value else null
    val busyId = generating?.takeIf { it.busy }?.sessionId
    var editing by rememberSaveable { mutableStateOf<SessionEdit?>(null) }
    var removing by remember { mutableStateOf<RoleplaySession?>(null) }
    val allNotes = panel == Panel.Knowledge && managing && archive.knowledge.isNotEmpty()
    val result = if (reviewTab || allNotes) null else key(archive, anchor) {
        produceState<SliceResult?>(null) {
            value = withContext(Dispatchers.Default) { archive.resolve(anchor) }
        }.value
    }
    val slice = (result as? SliceResult.Ready)?.value
    val author = remember(play, visibility, archive, anchor, slice) {
        if (!play || !visibility || anchor == null || slice == null) null
        else TimelineMath.eraOf(archive.timeline.eras, anchor.stamp.eraId)?.let { era ->
            slice.casting(archive.project.id, archive.subject.id, anchor, era)
        }
    }
    val visibilityState = rememberVisibilityState(archive, author)
    // Avatars stay local to the header. The archive used for review contains no images.
    val characters by vm.allOcs.collectAsStateWithLifecycle()
    val avatar = characters.firstOrNull {
        it.id == archive.subject.id && it.projectId == archive.project.id
    }?.avatar.orEmpty()
    val controller = vm.archiveLint
    val active by controller.review.collectAsStateWithLifecycle()
    val config by AiConfig.state.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val account = session?.userId
    val lineState by vm.projectLines.state.collectAsStateWithLifecycle()
    val book = lineState.book
    var confirming by remember(archive, config, account, panel, book) { mutableStateOf(false) }
    val plan = if (confirming) key(archive, book) {
        produceState<ArchiveLintPlan?>(null) {
            value = withContext(Dispatchers.Default) { archive.lintPlan(book?.mainCauses(archive.timeline).orEmpty()) }
        }.value
    } else null

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = Spacing.listHorizontal, vertical = Spacing.sectionGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.listItemVertical),
    ) {
        item("identity") {
            CharacterHeader(archive.subject.copy(avatar = avatar), slice)
        }
        item("tabs") {
            PanelTabs(panel) { option ->
                if (panel != option) managing = false
                panel = option
            }
        }
        if (reviewTab) {
            archiveReview(archive, active, config, account, confirming, plan,
                onConfirm = { confirming = it },
                onSend = {
                    if (plan != null && confirming) {
                        confirming = false
                        controller.start(archive.project.id, archive.subject.id, plan, config, account)
                    }
                },
                onClear = controller::clear, onStop = controller::stop)
            return@LazyColumn
        }
        if (!allNotes) item("moment") {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Actions {
                    OcFilterChip(at == null, { encoded = "base"; before = false; event = null }, { Text(tr(R.string.slice_baseline)) })
                    OcFilterChip(at != null, onClick = { picking = true }, label = {
                        Text(if (at == null) tr(R.string.slice_choose) else stampText(timeline.eras, at))
                    }, leadingIcon = { Icon(Icons.Outlined.DateRange, contentDescription = null) })
                }
                if (exact) {
                    Text(pointLabel(timeline, anchor), style = MaterialTheme.typography.titleSmall)
                    if (between) Hint(tr(R.string.point_mid))
                }
                if (at != null) Actions {
                    for (side in listOf(true, false)) OcFilterChip(before == side, { before = side }, {
                        Text(if (exact) pointSide(side) else tr(if (side) R.string.slice_before else R.string.slice_through))
                    })
                    if (exact) TextButton(tr(R.string.point_whole), { event = null })
                }
                Actions {
                    TextButton(tr(R.string.point_pick), { chooseEvent = true })
                    TextButton(tr(R.string.point_compare), { comparing = true })
                    if (dateEvents.size > 1) TextButton(tr(R.string.point_test), { tryDay = event ?: dateEvents.first().id })
                }
            }
        }
        if (!allNotes && disputes.isNotEmpty()) item("disputes") {
            Column {
                Hint(tr(if ("name" in disputes) R.string.point_name_dispute else R.string.point_dispute))
                for ((slot, entries) in disputes) {
                    val field = when (slot) {
                        "name" -> tr(R.string.ed_name)
                        "role" -> tr(R.string.point_role)
                        "subtitle" -> tr(R.string.ed_subtitle)
                        else -> slice?.fields?.firstOrNull { "f:" + it.id == slot }?.name ?: slot.removePrefix("f:")
                    }
                    Text(field + " · " + entries.joinToString { it.pointLabel() })
                    entries.firstOrNull()?.let { first ->
                        TextButton(tr(R.string.point_test) + " · " + stampText(timeline.eras, first.stamp), { tryDay = first.id })
                    }
                }
            }
        }
        if (allNotes && archive.incomplete) item { Text(tr(R.string.slice_partial), color = MaterialTheme.colorScheme.error) }
        if (!allNotes) when (result) {
            null -> item { Hint(tr(R.string.slice_loading)) }
            is SliceResult.Blocked -> item {
                Text(tr(when (result.reason) {
                    SliceError.INVALID_TIME -> if (exact) R.string.point_lost else R.string.slice_invalid
                    SliceError.BEFORE_BIRTH -> R.string.slice_unborn
                    SliceError.DECEASED -> R.string.slice_dead
                }), color = MaterialTheme.colorScheme.error)
            }
            is SliceResult.Ready -> if (result.value.incomplete) item {
                Text(tr(R.string.slice_partial), color = MaterialTheme.colorScheme.error)
            }
        }
        if (play) {
            item("visibility") {
                if (exact) Hint(tr(R.string.point_chat))
                OcTextButtonEx(tr(if (author != null) R.string.rp_vis_close else R.string.rp_visibility),
                    { visibility = author == null }, enabled = anchor != null && slice != null)
            }
            if (author != null) visibilityRows(archive, author, visibilityState)
            else sessions(history, anchor, slice != null && "name" !in disputes && (!exact || !archive.incomplete), busyId, { anchor?.let(onSetup) }, onChat,
                { editing = SessionEdit(it) }, { removing = it })
        } else if (panel == Panel.Knowledge) {
            knowledge(archive, at, slice?.known, allNotes, { managing = !allNotes }) { note ->
                draft = note?.let { Json.encodeToString(KnowledgeNote.serializer(), it) }.orEmpty()
            }
        } else if (slice != null) {
            profile(archive, slice, at) { source = it }
        }
    }
    editing?.let { draft ->
        val target = history?.firstOrNull { it.id == draft.id }
        ManageSessionDialog(vm, draft, target, target?.id == busyId) { editing = null }
    }
    removing?.let { DeleteSessionDialog(vm, it, busyId) { removing = null } }
    VisibilityDraft(vm, archive, author, visibilityState)
    if (picking) StampDialog(
        initial = at, eras = timeline.eras,
        suggestions = remember(timeline) { timeline.chronological() },
        onDismiss = { picking = false }, onConfirm = { encoded = encodeStamp(it); event = null; picking = false },
    )
    draft?.let { saved ->
        val old = remember(saved) {
            saved.takeIf(String::isNotEmpty)?.let { Json.decodeFromString(KnowledgeNote.serializer(), it) }
        }
        KnowledgeEditor(archive, old, if (allNotes) null else at, onSubmit = vm::changeKnowledge, close = { draft = null })
    }
}

@Composable
private fun CharacterHeader(subject: Oc, slice: CharacterSlice?) {
    val name = slice?.name ?: subject.name
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        OcAvatar(subject.copy(name = name))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(name.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.headlineSmall)
            if (slice != null) {
                val detail = listOf(slice.role, slice.subtitle).filter(String::isNotBlank).joinToString(" · ")
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium)
                slice.age?.let { Hint(tr(R.string.slice_age, it)) }
            }
        }
    }
}

internal fun LazyListScope.profile(archive: CharacterArchive, slice: CharacterSlice, at: Stamp?, inspect: (String) -> Unit) {
    item { Hint(tr(if (at == null) R.string.slice_base_hint else R.string.slice_hint)) }
    val fields = slice.fields.filter { it.value.isNotBlank() }
    section(R.string.slice_profile, fields) { Entry(it.name, it.value) }
    section(R.string.slice_relations, slice.relations) {
        val address = if (it.address.isBlank()) "" else tr(R.string.bond_as, it.address)
        Entry(listOf(it.name, it.types.joinToString(" · ")).filter(String::isNotBlank).joinToString(" · "),
            listOf(address, it.view).filter(String::isNotBlank).joinToString("\n"))
    }
    section(R.string.slice_world, slice.worlds) { world ->
        Entry(world.title, world.content)
        world.sections.forEach { Entry(it.title, it.body) }
    }
    if (at != null) section(R.string.slice_events, slice.experiences) {
        com.whitemoon319.ocvault.ui.timeline.ReignLink(stampText(archive.timeline.eras, it.stamp) + " · " +
            it.title.ifBlank { "#" + it.id.take(8) }) { inspect(it.id) }
        if (it.action.isNotBlank()) Text(it.action)
    }
    section(R.string.slice_articles, slice.articleTitles) { Text(it.ifBlank { tr(R.string.label_untitled) }) }
    if (fields.isEmpty() && slice.relations.isEmpty() && slice.worlds.isEmpty() &&
        slice.experiences.isEmpty() && slice.articleTitles.isEmpty()) item { Hint(tr(R.string.slice_empty)) }
    if (at != null && (archive.answers.isNotEmpty() || archive.articles.any { it.stamp == null && it.eventId == null })) item {
        Hint(tr(R.string.slice_unplaced, archive.articles.count { it.stamp == null && it.eventId == null }, archive.answers.size))
    }
}

private fun <T> LazyListScope.section(title: Int, entries: List<T>, content: @Composable (T) -> Unit) {
    if (entries.isEmpty()) return
    item { SectionTitle(tr(title)) }
    items(entries) { content(it) }
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, Modifier.padding(top = Spacing.snug), style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Entry(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title.ifBlank { tr(R.string.label_untitled) }, style = MaterialTheme.typography.titleSmall)
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelTabs(panel: Panel, select: (Panel) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(Radius.menu), color = colors.surfaceVariant) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 416.dp * LocalDensity.current.fontScale) 2 else 4
            FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(Spacing.xs), maxItemsInEachRow = columns,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Panel.entries.forEach { option ->
                    val chosen = panel == option
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(Radius.button),
                        color = if (chosen) colors.primary else colors.surfaceVariant,
                        contentColor = if (chosen) colors.onPrimary else colors.onSurfaceVariant) {
                        androidx.compose.foundation.layout.Box(
                            Modifier.selectable(chosen, role = Role.Tab) { select(option) }
                                .heightIn(min = 48.dp).padding(horizontal = Spacing.sm, vertical = Spacing.tight),
                            contentAlignment = Alignment.Center,
                        ) { Text(tr(option.label), style = MaterialTheme.typography.titleSmall) }
                    }
                }
            }
        }
    }
}
