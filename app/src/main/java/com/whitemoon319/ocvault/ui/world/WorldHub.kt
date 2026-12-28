package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.data.time.mainCauses
import com.whitemoon319.ocvault.data.roleplay.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.stampText
import kotlinx.coroutines.launch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.ui.roleplay.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class Pane(val title: Int) {
    Overview(R.string.hub_overview), Entries(R.string.hub_catalog), People(R.string.hub_people),
    Links(R.string.hub_links), History(R.string.hub_history), Notes(R.string.hub_notes),
    Check(R.string.hub_check), AI(R.string.hub_ai)
}

// Keep the selection across tabs, applying it only where that kind of item can be shown.
internal class HubSelection(private val index: WorldIndex, private val id: String?) {
    private val type = when {
        id == null -> null
        id in index.entries -> TargetKind.World
        id in index.cast -> TargetKind.Oc
        id in index.articles -> TargetKind.Article
        index.events[id]?.let(index::foreign) == false -> TargetKind.Event
        else -> null
    }
    val owner = when {
        id == null -> index.root.id
        type == TargetKind.World -> id
        type == null -> null // A deleted or moved selection must never redirect writes to the root.
        else -> index.root.id
    }

    fun focus(pane: Pane): String? = when (pane) {
        Pane.Entries -> id.takeIf { type == TargetKind.World }
        Pane.People -> id.takeIf { type == TargetKind.Oc }
        Pane.Links, Pane.Notes, Pane.History -> id
        else -> null
    }

    fun newNote(kind: NoteKind): WorldNote? {
        val target = if (kind == NoteKind.Link) type ?: TargetKind.World else null
        return WorldNote(projectId = index.project, rootId = index.root.id, ownerId = owner ?: return null,
            kind = kind, target = target, targetId = id.takeIf { target != null && target != TargetKind.World },
            label = "")
    }
}

@Composable
internal fun WorldHub(vm: VaultViewModel, rootId: String, initial: String, encoded: String?, back: () -> Unit, open: (String) -> Unit) {
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val notes by vm.worldNotes.collectAsStateWithLifecycle()
    val people by vm.ocs.collectAsStateWithLifecycle()
    val docs by vm.articles.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val pid by vm.currentProjectId.collectAsStateWithLifecycle()
    val root = worlds.firstOrNull { it.id == rootId && it.projectId == pid && it.parentId == null }
    val axis = timeline
    val lineState by vm.projectLines.state.collectAsStateWithLifecycle()
    val book = lineState.book
    val index by produceState<WorldIndex?>(null, worlds, people, docs, notes, axis, root, book) {
        if (root == null || axis.projectId != root.projectId) value = null
        else {
            val w = worlds; val c = people; val a = docs; val n = notes
            value = withContext(Dispatchers.Default) { WorldIndex(root, w, c, a, axis, n, book?.mainCauses(axis).orEmpty()) }
        }
    }
    Scaffold(topBar = { DialogueBar(root?.title.orEmpty().ifBlank { tr(R.string.hub_open) },
        tr(R.string.hub_open), back) }) { pad ->
        val data = index
        Box(Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding()) {
            if (data == null || data.root != root || data.project != pid)
                Text(tr(if (root == null) R.string.hub_missing else R.string.slice_loading), Modifier.padding(20.dp))
            else key(rootId) { HubBody(vm, data, initial, encoded, open) }
        }
    }
}

@Composable
private fun HubBody(vm: VaultViewModel, current: WorldIndex, initial: String, encoded: String?, open: (String) -> Unit) {
    val root = current.root
    var pane by rememberSaveable { mutableStateOf(if (initial == root.id) Pane.Overview else Pane.Links) }
    var selected by rememberSaveable { mutableStateOf(initial.takeUnless { it == root.id }) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(encoded ?: "base") }
    var comparison by rememberSaveable { mutableStateOf("base") }
    var before by rememberSaveable { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Pair<WorldNote,WorldNote?>?>(null) }
    var point by rememberSaveable { mutableStateOf<String?>(null) }
    val at = remember(date, before, point) { decodeStamp(date)?.let { SliceAnchor(it, before, point) } }
    val dayIndex = remember(current.timeline) { DayIndex(current.timeline) }
    val other = remember(comparison) { decodeStamp(comparison)?.let { SliceAnchor(it) } }
    val snapshot by produceState<WorldSnapshot?>(null, current, at) {
        value = withContext(Dispatchers.Default) { WorldSnapshot(current, at) }
    }
    val s = snapshot?.takeIf { it.at == at } ?: run {
        Text(tr(R.string.slice_loading)); return
    }
    // Keep one coherent generation while the next snapshot is built.
    val index = s.index
    val eras = index.timeline.eras
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val error = tr(R.string.hub_changed)
    val list = rememberLazyListState()
    var export by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val text = export
        export = null
        if (uri != null && text != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) } }
            }
            if (result.isFailure) android.widget.Toast.makeText(context, error, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun select(next: Pane, id: String? = selected) {
        pane = next
        selected = id
        query = ""
        filter = null
        scope.launch { list.scrollToItem(0) }
    }
    val selection = remember(index, selected) { HubSelection(index, selected) }
    val focus = selection.focus(pane)
    val owner = selection.owner
    fun create(kind: NoteKind) {
        selection.newNote(kind)?.let { edit = it to null }
    }
    val heading = s.entries[root.id] ?: root.copy(title = "", content = "")
    val q = query.trim()
    var related by rememberSaveable { mutableStateOf(true) }
    val searchQuery = q.takeIf { pane == Pane.Overview }.orEmpty()
    val engine by key(s, searchQuery.isEmpty()) { produceState<WorldSearch?>(null) {
        value = if (searchQuery.isEmpty()) null else withContext(Dispatchers.Default) { WorldSearch(s) }
    } }
    val search = engine
    val hits by key(search, searchQuery, related) { produceState<List<WorldHit>?>(null) {
        value = null
        if (search != null && searchQuery.isNotEmpty()) {
            val expand = related
            kotlinx.coroutines.delay(140)
            value = withContext(Dispatchers.Default) { search.search(searchQuery, expand) }
        }
    } }
    val linked = focus?.let { s.adjacent[it].orEmpty() } ?: s.notes
    val files by vm.worldFiles.files.collectAsStateWithLifecycle(emptyList())
    val available by vm.worldFiles.availableParts.collectAsStateWithLifecycle(hashSetOf())
    val shotCast = remember(s) { s.cast.associateBy { it.id } }
    val issues by produceState(emptyList<Pair<WorldIssue,String>>(), index) {
        value = withContext(Dispatchers.Default) { index.diagnostics() }
    }
    val changes by key(s,other) { produceState(emptyList<Pair<String,String>>()) {
        value = if (other == null) emptyList() else withContext(Dispatchers.Default) {
            s.changes(WorldSnapshot(index, other))
        }
    } }
    val tabs = rememberLazyListState()
    LaunchedEffect(pane) {
        val layout = tabs.layoutInfo
        val tab = layout.visibleItemsInfo.find { it.index == pane.ordinal }
        if (tab == null || tab.offset < 0 || tab.offset + tab.size > layout.viewportEndOffset - layout.afterContentPadding)
            tabs.scrollToItem(pane.ordinal)
    }
    Column {
        LazyRow(state = tabs, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs)) {
            items(Pane.entries) { p ->
                OcFilterChip(p == pane, { if (p != pane) select(p) }, { Text(tr(p.title) + if (p == Pane.Check) " · ${issues.size}" else "") })
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    StampField(tr(R.string.hub_now), at?.stamp, eras) {
                        date = encodeStamp(it)
                        point = null
                        if (it == null) before = false
                    }
                    if (at?.eventId != null) {
                        Text(pointLabel(index.timeline, at))
                        if (dayIndex.boundary(at.stamp, at.eventId, before) == null) Hint(tr(R.string.point_lost))
                    }
                    if (at != null) Actions {
                        OcFilterChip(before, { before = true }, { Text(if (point == null) tr(R.string.hub_before) else pointSide(true)) })
                        OcFilterChip(!before, { before = false }, { Text(if (point == null) tr(R.string.hub_after) else pointSide(false)) })
                        if (point != null) TextButton(tr(R.string.point_whole), { point = null })
                        TextButton(tr(R.string.hub_resume), { date = "base"; before = false; point = null })
                    }
                    if (pane == Pane.Overview) Hint(tr(R.string.hub_scope))
                    if (at == null && (pane == Pane.Overview || pane == Pane.Links)) {
                        val country = if (focus == null) root else s.entries[focus]
                        if (country != null) com.whitemoon319.ocvault.ui.timeline.CountryButton(vm, country) { id, stamp ->
                            open(sliceRoute(index.project, id, stamp))
                        }
                    }
                    if (pane !in listOf(Pane.Check, Pane.AI))
                        TextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(),
                            label = tr(if (pane == Pane.Overview) R.string.hub_global else R.string.hub_search), singleLine = true)
                    if (searchQuery.isNotEmpty()) OcFilterChip(related, { related = !related }, { Text(tr(R.string.hub_expand_links)) })
                    if (focus != null) {
                        val name = s.entries[focus]?.title ?: shotCast[focus]?.name ?: s.eventNames[focus] ?:
                            s.docs.firstOrNull { it.id == focus }?.title
                        val caption = if (owner == null) tr(R.string.hub_missing)
                            else name?.ifBlank { tr(R.string.ed_untitled) } ?: focus.take(8)
                        TextButton("$caption · " + tr(R.string.hub_clear), { selected = null })
                    }
                }
            }
            when (pane) {
                Pane.Overview -> if (q.isNotEmpty()) {
                    val results = hits
                    if (results == null) item { Hint(tr(R.string.slice_loading)) }
                    else if (results.isEmpty()) emptyHub()
                    else items(results) { hit ->
                        val section = when (hit.type) {
                            HitType.Entry -> Pane.Entries
                            HitType.Person -> Pane.People
                            HitType.Event -> Pane.History
                            HitType.Document, HitType.Note -> Pane.Notes
                            HitType.Link -> Pane.Links
                        }
                        HubCard(hit.title, tr(section.title) + if (hit.related) " · " + tr(R.string.hub_related) else "") {
                            Text(hit.snippet, maxLines = 4)
                            TextButton(tr(R.string.hub_read), {
                                when (hit.type) {
                                    HitType.Document -> open("article/${hit.id}")
                                    else -> select(section,hit.id)
                                }
                            })
                        }
                    }
                } else {
                    item {
                        s.notes.singleOrNull { it.cover }?.let { n -> n.image?.let { WorldPicture(it, n.label) } }
                        HubCard(heading.title, tr(R.string.hub_count, s.entries.size, s.cast.size, s.history.size)) {
                            Text(if (root.id in s.entries) heading.content else tr(R.string.hub_empty), maxLines = 6)
                            Actions {
                                TextButton(tr(R.string.hub_read), { open("world/${root.id}") })
                                if (at == null) TextButton(tr(R.string.hub_new_entry), {
                                    vm.createWorld(root.id, "") { if (it != null) open("world/$it") }
                                })
                                TextButton(tr(R.string.hub_export), {
                                    scope.launch {
                                        export = withContext(Dispatchers.Default) { s.guide() }
                                        launcher.launch(heading.title.take(60).replace('/', '-') + ".md")
                                    }
                                })
                            }
                        }
                    }
                    item { SectionTitle(tr(R.string.hub_latest)) }
                    items(s.entries.values.sortedByDescending { it.updatedAt }.take(5)) { w ->
                        TextButton(w.title.ifBlank { tr(R.string.ed_untitled) } + " · " + w.category, { open("world/${w.id}") })
                    }
                    item { Hint(tr(R.string.hub_sync)) }
                }
                Pane.Entries -> {
                    val rows = s.entries.values.filter { w -> (focus == null || w.id == focus) && (filter == null || filter == w.category) &&
                        (q.isEmpty() || w.title.contains(q,true) || w.content.contains(q,true) || w.matchingSection(q) != null ||
                            w.tags.any { it.contains(q,true) } || s.adjacent[w.id].orEmpty().any { it.label.contains(q,true) }) }
                    item {
                        val types = s.entries.values.map { it.category }.distinct().associateWith { it }
                        HubPicker(tr(R.string.hub_filter), types, filter, true) { filter = it }
                    }
                    if (rows.isEmpty()) emptyHub()
                    items(rows) { w ->
                        HubCard(w.title, listOfNotNull(s.entries[w.parentId]?.title, w.category).joinToString(" / ")) {
                            Text(w.describedText(), maxLines = 8)
                            Actions {
                                TextButton(tr(R.string.hub_read), { open("world/${w.id}") })
                                TextButton(tr(R.string.hub_links), { select(Pane.Links, w.id) })
                                TextButton(tr(R.string.hub_history), { select(Pane.History, w.id) })
                                TextButton(tr(R.string.hub_notes), { select(Pane.Notes, w.id) })
                            }
                        }
                    }
                }
                Pane.People -> {
                    val rows = s.cast.filter { (focus == null || it.id == focus) && (it.name.contains(q, true) || it.role.contains(q,true)) }
                    if (rows.isEmpty()) emptyHub()
                    items(rows) { oc ->
                        HubCard(oc.name, oc.role) {
                            Actions {
                                TextButton(tr(R.string.hub_person), { open("oc/${oc.id}") })
                                TextButton(tr(R.string.hub_links), { select(Pane.Links, oc.id) })
                                TextButton(tr(R.string.hub_history), { select(Pane.History, oc.id) })
                                TextButton(tr(R.string.hub_know), {
                                    val tool = if (before) "knowledge-before" else "knowledge"
                                    open(sliceRoute(index.project, oc.id, at?.stamp) + "?tool=$tool" +
                                        (point?.let { "&event=" + android.net.Uri.encode(it) } ?: ""))
                                })
                                if (at != null && oc.id !in s.ambiguous && (s.entries.values.any { oc.id in it.linkedOcIds } ||
                                    s.adjacent[oc.id].orEmpty().any { it.confirmed && it.target == TargetKind.Oc }))
                                    TextButton(tr(R.string.hub_play), {
                                    open(setupRoute(index.project, oc.id, at, root.id))
                                })
                            }
                        }
                    }
                }
                Pane.Links, Pane.Notes -> {
                    val links = pane == Pane.Links
                    if (at == null && owner != null) item {
                        TextButton(tr(if (links) R.string.hub_add_link else R.string.hub_add),
                            { create(if (links) NoteKind.Link else NoteKind.Fact) })
                    }
                    if (!links && at == null && owner != null) item {
                        AddPicture(index, owner) { edit = it to null }
                    }
                    val rows = linked.filter { (it.kind == NoteKind.Link) == links &&
                        (q.isEmpty() || s.heading(it).contains(q,true) || it.text.contains(q,true)) }
                    if (links) {
                        val chosen = focus
                        if (q.isEmpty()) item {
                            val start = chosen ?: root.id.takeIf { id -> s.adjacent[id].orEmpty().any { it.kind == NoteKind.Link } }
                                ?: rows.firstOrNull()?.ownerId ?: root.id
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                WorldNetwork(s, start) { select(Pane.Links, it) }
                            }
                        }
                        val backlinks = if (chosen == null) emptyList() else
                            (index.articles[chosen]?.linkedWorldIds.orEmpty() +
                                index.events[chosen]?.overrides.orEmpty().keys +
                                s.adjacent[chosen].orEmpty().map { it.ownerId })
                                .distinct().mapNotNull(s.entries::get).filter { it.id != chosen && it.title.contains(q,true) }
                        items(backlinks) { w ->
                            TextButton(w.title + " · " + tr(R.string.hub_related), { select(Pane.Notes, w.id) })
                        }
                        val direct = s.entries.values.flatMap { w -> w.linkedOcIds.mapNotNull { id ->
                            if (focus == null || focus == id || focus == w.id) shotCast[id]?.let { w to it } else null
                        } }.filter { (w, oc) -> (w.title.contains(q,true) || oc.name.contains(q,true)) }
                        items(direct) { (w, oc) ->
                            TextButton(w.title + " · " + oc.name, { open("world/${w.id}") })
                        }
                        if (direct.isEmpty() && rows.isEmpty() && backlinks.isEmpty()) emptyHub()
                    }
                    items(rows) { n ->
                        val range = listOfNotNull(n.starts(index.events)?.let { stampText(eras,it) },
                            n.until?.let { "→ < " + stampText(eras,it) })
                        HubCard(s.heading(n), (listOf(tr(n.kind.word)) + range).joinToString(" · ")) {
                            if (!n.confirmed && n.kind != NoteKind.Template) Hint(tr(R.string.hub_unconfirmed))
                            n.image?.let { WorldPicture(it, n.label) }
                            if (n.text.isNotBlank()) Text(n.text)
                            if (at == null && n.evidence.isNotEmpty()) {
                                var show by remember(n.id) { mutableStateOf(false) }
                                TextButton(tr(R.string.hub_origin), { show = !show })
                                if (show) n.evidence.forEach { Hint(it) }
                            }
                            Actions {
                                if (at == null) TextButton(tr(R.string.hub_manage), { edit = n to n })
                                if (links) TextButton(tr(R.string.hub_explicit), { select(Pane.Links, n.ownerId) })
                                TextButton(tr(R.string.hub_owners), { open("world/${n.ownerId}") })
                                n.targetId?.let { id ->
                                    TextButton(tr(R.string.hub_target), {
                                        when(n.target) {
                                            TargetKind.World -> open("world/$id")
                                            TargetKind.Article -> open("article/$id")
                                            TargetKind.Oc -> open("oc/$id")
                                            TargetKind.Event -> select(Pane.History, id)
                                            null -> Unit
                                        }
                                    })
                                }
                                n.sourceId?.let { id ->
                                    TextButton(tr(R.string.hub_source) + " · " + index.articles[id]?.title, { open("article/$id") })
                                }
                            }
                        }
                    }
                    if (!links) {
                        val attachments = if (at != null) emptyList() else files.filter { it.projectId == index.project && it.rootId == root.id &&
                            it.ownerId in s.entries && (focus == null || focus == it.ownerId) && it.name.contains(q, true) }
                        if (at == null && owner != null) item(key = "world-import") {
                            ImportAttachment(vm, root, owner)
                        }
                        items(attachments, key = { "file-" + it.id }) { file ->
                            AttachmentCard(vm, file, s.entries.getValue(file.ownerId).title,
                                (0 until file.count).count { file.partId(it) in available })
                        }
                        val docs = s.docs.filter { a ->
                            (focus == null || focus == a.id || focus in a.linkedWorldIds ||
                                linked.any { it.sourceId == a.id || it.targetId == a.id }) &&
                                (a.title.contains(q,true) || a.body.contains(q,true))
                        }
                        if (docs.isEmpty() && rows.isEmpty() && attachments.isEmpty()) emptyHub()
                        items(docs) { a ->
                            HubCard(a.title, a.category) {
                                Text(a.body, maxLines = 3)
                                Actions {
                                    TextButton(tr(R.string.hub_read), { open("article/${a.id}") })
                                    TextButton(tr(R.string.hub_related), { select(Pane.Links, a.id) })
                                }
                            }
                        }
                    }
                }
                Pane.History -> {
                    item {
                        StampField(tr(R.string.hub_compare), other?.stamp, eras) { comparison = encodeStamp(it) }
                    }
                    item {
                        TextButton(tr(R.string.label_timeline), { open("timeline") })
                    }
                    if (other != null) {
                        item { SectionTitle(tr(R.string.hub_changes) + " · " + changes.size) }
                        items(changes) { (title, diff) -> HubCard(title, "") { Text(diff) } }
                    }
                    val targets = linked.flatMap { listOfNotNull(it.eventId, it.targetId) }.toSet()
                    val rows = s.history.filter { e -> (focus == null || e.id == focus || e.id in targets ||
                        focus in e.actorIds || e.overrides.containsKey(focus)) &&
                        (e.title.contains(q,true) || e.action.contains(q,true) || e.group.contains(q,true)) }
                    if (rows.isEmpty()) emptyHub()
                    items(rows) { e ->
                        HubCard(e.title.ifBlank { e.group }, stampText(eras, e.stamp)) {
                            if (e.id !in index.eventIds && e.overrides.keys.none { it in index.ids })
                                Hint(tr(R.string.hub_people_history))
                            Text(e.action)
                            val story = s.story[e.id].orEmpty()
                            if (story.isNotEmpty()) Hint(tr(R.string.mt_story_cause) + " · " + story.mapNotNull(s.eventNames::get).joinToString())
                            val causes = e.causeIds.filterNot { it in story }.mapNotNull(s.eventNames::get)
                            val effects = s.effects[e.id].orEmpty().mapNotNull(s.eventNames::get)
                            if (causes.isNotEmpty()) Hint(tr(R.string.hub_cause) + " · " + causes.joinToString())
                            if (effects.isNotEmpty()) Hint(tr(R.string.hub_effect) + " · " + effects.joinToString())
                            Actions {
                                val precise = dayIndex.groups(e.stamp) != null
                                for (side in listOf(true, false)) {
                                    val label = if (precise) pointSide(side) else tr(if (side) R.string.gp_before else R.string.gp_after)
                                    TextButton(label, {
                                        date = encodeStamp(e.stamp)
                                        point = e.id.takeIf { precise }
                                        before = side
                                    })
                                }
                                TextButton(tr(R.string.hub_links), { select(Pane.Links, e.id) })
                                e.overrides.keys.filter { it in index.ids }.forEach { id ->
                                    s.entries[id]?.let { w -> TextButton(w.title, { open("world/$id") }) }
                                }
                            }
                        }
                    }
                }
                Pane.Check -> {
                    if (at == null && issues.isEmpty()) emptyHub()
                    if (at == null) items(issues) { (issue,id) ->
                        val n = index.notes.firstOrNull { it.id == id }
                        HubCard(tr(issue.word), n?.label ?: index.entries[id]?.title ?: index.events[id]?.title ?: index.articles[id]?.title.orEmpty()) {
                            TextButton(tr(R.string.hub_manage), {
                                when {
                                    n != null -> edit = n to n
                                    id in index.entries -> open("world/$id")
                                    id in index.articles -> open("article/$id")
                                    else -> open("timeline")
                                }
                            })
                        }
                    }
                }
                Pane.AI -> item {
                    if (owner == null) TextButton(tr(R.string.hub_missing) + " · " + tr(R.string.hub_clear), { selected = null })
                    else WorldAssistant(vm, s, owner)
                }
            }
        }
    }
    edit?.let { (n,old) -> WorldNoteEditor(vm, index, n, old, { edit = null }) }
}

private fun LazyListScope.emptyHub() = item { Hint(tr(R.string.hub_empty)) }

@Composable
internal fun HubCard(title: String, subtitle: String, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow,
        MaterialTheme.shapes.large).padding(16.dp), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title.ifBlank { tr(R.string.ed_untitled) }, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotBlank()) Hint(subtitle)
        body()
    }
}
