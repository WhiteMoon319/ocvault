package com.whitemoon319.ocvault.ui.timeline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.whitemoon319.ocvault.data.time.castBase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.ChapterTimeline
import com.whitemoon319.ocvault.data.model.DayIndex
import com.whitemoon319.ocvault.data.model.DurationIndex
import com.whitemoon319.ocvault.data.model.Progress
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.atEvent
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.time.nextStamp
import com.whitemoon319.ocvault.data.time.lanesHere
import com.whitemoon319.ocvault.ui.time.LaneFilter
import com.whitemoon319.ocvault.ui.time.ParentNotice
import com.whitemoon319.ocvault.ui.time.ForkDialog
import com.whitemoon319.ocvault.ui.time.label
import com.whitemoon319.ocvault.ui.time.StudioDialog
import com.whitemoon319.ocvault.ui.time.LineHeader
import com.whitemoon319.ocvault.ui.time.LineNotices
import com.whitemoon319.ocvault.ui.time.LineState
import com.whitemoon319.ocvault.ui.time.LoadingLines
import com.whitemoon319.ocvault.ui.article.NewChapterDialog
import com.whitemoon319.ocvault.ui.article.writingDialogs
import com.whitemoon319.ocvault.ui.design.Card
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.roleplay.formValue
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing

/**
 * 时间轴。
 *
 * 结构上只有两层：一条竖线（时间），线上若干节点（事件点）。点开一个节点就能改
 * 「这一刻谁变了」——改的是覆盖，不是角色本体。
 *
 * 为什么不用横向时间线：手机上没有横向滚动的耐心，而且事件带的文字（谁变成了什么）
 * 一横排就挤成一团。竖排 + 卡片能好好写字。
 */
@Composable
fun TimelineScreen(vm: VaultViewModel, onHub: (String) -> Unit = {}, onOpenArticle: (String) -> Unit = {}) {
    val main by vm.timeline.collectAsStateWithLifecycle()
    val state by vm.projectLines.state.collectAsStateWithLifecycle()
    val project by vm.currentProjectId.collectAsStateWithLifecycle()
    if (project.isBlank() || project != main.projectId) return
    if (BuildConfig.MULTI_TIMELINE && (state.project != project || state.book == null)) {
        LoadingLines(vm.projectLines, state)
        return
    }
    // The branch picker switches to the main line before opening the fork dialog.
    // Keep its event across that change, while other editors stay scoped to one line.
    val forkEvent = rememberSaveable(project) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.key(project, state.book?.selected) {
        TimelineContent(vm, main, state, forkEvent, onHub, onOpenArticle)
    }
}

@Composable
private fun TimelineContent(vm: VaultViewModel, main: Timeline, state: LineState,
    forkEvent: androidx.compose.runtime.MutableState<String?>,
    onHub: (String) -> Unit, onOpenArticle: (String) -> Unit) {
    val book = state.book
    val active = book?.active
    val timeline = remember(main, active) { active?.axis(main) ?: main }
    val cut = !active?.clips.isNullOrEmpty()
    val branch = active?.takeIf { it.base != null }
    val locked = branch != null && !state.canWrite
    val forkLine = branch != null && !branch.independent && branch.round == null
    var studioEvent by rememberSaveable { mutableStateOf<String?>(null) }
    val destination by vm.projectLines.destination.collectAsStateWithLifecycle()
    val bookmark = remember(active?.history) { vm.projectLines.bookmark(active?.history) }
    var missing by remember { mutableStateOf(false) }
    val studioHere: ((TimelineEvent) -> Unit)? = if (book == null) null else ({ studioEvent = it.id })
    if (book != null && studioEvent != null) StudioDialog(vm, book, main, focus = studioEvent) { studioEvent = null }
    val owner = if (branch == null) main.projectId else "line/${main.projectId}/${branch.id}"
    var fork by forkEvent
    val forkHere: ((TimelineEvent) -> Unit)? = if (book != null && state.canWrite) ({ fork = it.id }) else null
    if (book != null) {
        LineNotices(vm.projectLines, state)
        timeline.events.firstOrNull { it.id == fork }?.let { event ->
            ForkDialog(vm.projectLines, book, main, event, !state.canWrite) { fork = null }
        }
    }
    val liveCast by vm.ocs.collectAsStateWithLifecycle()
    val liveWorld by vm.worlds.collectAsStateWithLifecycle()
    val ocs = remember(branch, liveCast) { branch?.castBase(liveCast) ?: liveCast }
    val worlds = if (branch != null) branch.base?.facts?.worlds.orEmpty() else liveWorld
    val articles by vm.articles.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val hubIndex = com.whitemoon319.ocvault.ui.world.rememberBacklinks(vm)
    val articlesByEvent = remember(articles, timeline, branch, book?.studio?.scenes) {
        val legacy = if (branch == null) ChapterTimeline(timeline).byEvent(articles) else emptyMap()
        val here = book?.studio?.scenes.orEmpty().filter { it.at.line == active?.id && it.at.event in timeline.events }
        val links = here.groupBy { it.at.event.id }
        (legacy.keys + links.keys).associateWith { id ->
            val chapters = links[id].orEmpty().map { it.article }.toSet()
            (legacy[id].orEmpty() + articles.filter { it.projectId == timeline.projectId && it.id in chapters }).distinctBy { it.id }
        }
    }
    var writing by writingDialogs(owner).seed
    val writeHere: (TimelineEvent) -> Unit = { event ->
        writing = Article(projectId = timeline.projectId).atEvent(event)
    }
    val dialogs = com.whitemoon319.ocvault.ui.article.writingDialogs(owner)
    var editing by dialogs.event
    var trying by rememberSaveable(timeline.projectId) { mutableStateOf<String?>(null) }
    var history by rememberSaveable(timeline.projectId) { mutableStateOf(false) }
    var undoId by rememberSaveable(timeline.projectId) { mutableStateOf<String?>(null) }
    if (history) DateHistoryDialog(timeline, { history = false }) { record ->
        history = false
        undoId = record.id
        trying = record.eventId
    }
    trying?.let { id -> androidx.compose.runtime.key(timeline.projectId, id, undoId) {
        DateReviewDialog(vm.dateReviews, timeline, id, ocs, worlds, vm.timelineEditor, undoId) {
            trying = null
            undoId = null
        }
    } }
    var dayEvent by rememberSaveable(timeline.projectId) { mutableStateOf<String?>(null) }
    dayEvent?.let { id -> androidx.compose.runtime.key(timeline.projectId, id) {
        DayOrderDialog(vm, timeline, id, ocs, { dayEvent = null }) { source ->
            dayEvent = null
            editing = source to false
        }
    } }
    val failed = com.whitemoon319.ocvault.ui.article.saveFailure()
    var pendingDesk by rememberSaveable(timeline.projectId) { mutableStateOf(false) }
    if (pendingDesk) PendingDesk(vm, timeline, { pendingDesk = false })
    var showEras by remember(timeline.projectId) { mutableStateOf(false) }
    var chooseCountries by remember(timeline.projectId) { mutableStateOf(false) }
    val tables by vm.countryReigns.collectAsStateWithLifecycle()
    val display = if (branch != null) ReignDisplay(emptyList()) {}
    else rememberReignDisplay(vm, timeline, worlds, chooseCountries, { chooseCountries = false }) {
        editing = it to false
    }
    val zoom = rememberTimelineZoom(rememberLazyListState())
    val ocById = remember(ocs) { ocs.associateBy { it.id } }
    val worldById = remember(worlds) { worlds.associateBy { it.id } }
    val dayIndex = remember(timeline) { DayIndex(timeline) }
    val lanes = remember(book) { book?.lanesHere().orEmpty() }
    var filter by remember(active?.id) { mutableStateOf(bookmark?.lanes.orEmpty()) }
    val chosen = filter.intersect(lanes.map { it.id }.toSet())
    // A lane changes list membership, never the source of names, prior values or causes.
    val historyEvents = dayIndex.orderedEvents
    val events = remember(historyEvents, lanes, chosen) {
        val all = historyEvents
        if (chosen.isEmpty()) all else {
            val ids = lanes.filter { it.id in chosen }.flatMapTo(hashSetOf()) { it.occurrenceIds }
            all.filter { it.id in ids }
        }
    }
    // Keep declarations reachable even if the last event on the old date was moved or deleted.
    val unresolved = remember(dayIndex) {
        timeline.dayOrders.map { it.day }.distinct().filter { dayIndex.groups(it) == null }
    }
    var clearing by remember(timeline.projectId) { mutableStateOf<com.whitemoon319.ocvault.data.model.DayOrderChange?>(null) }
    clearing?.let { change ->
        DayOrderConfirmation(timeline, change, { clearing = null }, { clearing = null }) { result ->
            vm.timelineEditor.saveDayOrder(change, result)
        }
    }
    /*
     * 连续的同名事件折叠成一块。
     *
     * 只折叠**相邻**的：跨事件重组会让时间顺序看不出来，而时间轴的全部价值
     * 就是那个顺序。
     */
    var onDate by androidx.compose.runtime.key(timeline.projectId) { formValue<Stamp?> { bookmark?.day } }
    val periods = remember(timeline, events) {
        val index = DurationIndex(timeline)
        events.mapNotNull { event -> index.period(event)?.let { event.id to it } }.toMap()
    }
    val matches = remember(onDate, periods) {
        onDate?.let { day -> periods.mapValues { it.value.progress(day) } }
    }
    val blocks = remember(events, matches) {
        if (matches == null) buildBlocks(events) else events.mapNotNull { event ->
            val match = matches[event.id]
            if (match == null || match == Progress.Outside) null else Block.Single(event, null)
        }.sortedBy { matches[it.event.id]?.ordinal }
    }
    var expandedGroups by remember { mutableStateOf(bookmark?.groups.orEmpty()) }
    val latestBlocks by androidx.compose.runtime.rememberUpdatedState(blocks)
    androidx.compose.runtime.DisposableEffect(active?.history,zoom) {
        onDispose {
            if (active != null) {
                val first = zoom.list.layoutInfo.visibleItemsInfo.firstOrNull()
                val row = latestBlocks.find { it.key == first?.key }
                val id = when (row) {
                    is Block.Single -> row.event.id
                    is Block.Group -> row.items.first().id
                    null -> null
                }
                vm.projectLines.rememberPosition(active.history,com.whitemoon319.ocvault.ui.time.TimelinePosition(
                    id,zoom.list.firstVisibleItemScrollOffset,expandedGroups,filter,onDate))
            }
        }
    }
    var restoring by remember { mutableStateOf(bookmark?.first) }
    androidx.compose.runtime.LaunchedEffect(destination,active?.id,blocks,restoring) {
        val requested = destination
        val id = requested?.event?.id ?: restoring ?: return@LaunchedEffect
        if (requested != null && (active?.id != requested.line || requested.event !in timeline.events)) {
            missing = true
            restoring = null
            vm.projectLines.arrived(requested)
            return@LaunchedEffect
        }
        val index = blocks.indexOfFirst { row -> when(row) {
            is Block.Single -> row.event.id == id
            is Block.Group -> row.items.any { it.id == id }
        } }
        if (index < 0) {
            if (requested != null && (filter.isNotEmpty() || onDate != null)) {
                filter=emptySet(); onDate=null
                return@LaunchedEffect
            }
            restoring=null
            if (requested != null) { missing=true; vm.projectLines.arrived(requested) }
            return@LaunchedEffect
        }
        val row = blocks[index]
        if (requested != null && row is Block.Group) expandedGroups = expandedGroups + row.key
        androidx.compose.runtime.withFrameNanos { }
        val count = zoom.list.layoutInfo.totalItemsCount
        val offset = if (requested == null) bookmark?.offset ?: 0 else 0
        zoom.list.scrollToItem((count - blocks.size).coerceAtLeast(0)+index,offset)
        restoring=null
        if (requested != null) {
            missing=false
            studioEvent=id
            vm.projectLines.arrived(requested)
        }
    }

    val rows: LazyListScope.() -> Unit = {
        if (missing) item("missing-target") { TextButton(tr(R.string.mt_changed), { missing=false }) }
        if (book != null && forkLine) item("parent-review") { ParentNotice(vm.projectLines, book, main, state) }
        if (branch != null && timeline.pendingEvents.isNotEmpty()) item("inherited-drafts") {
            Column { Text(tr(R.string.plan_pending) + " · " + tr(R.string.lines_fixed))
                for (draft in timeline.pendingEvents) Text("· " + draft.title) }
        }
        if (lanes.isNotEmpty()) item("lanes") { LaneFilter(lanes, chosen) { filter = it } }
        if (timeline.dateRevisions.isNotEmpty()) item("date-revisions") {
            TextButton(tr(R.string.rev_log) + " · ${timeline.dateRevisions.size}", { history = true })
        }
        if (!cut && branch == null) items(unresolved, key = { "lost:" + com.whitemoon319.ocvault.ui.roleplay.encodeStamp(it) }) { day ->
            Column {
                ReignHint(tr(R.string.point_unresolved) + " · " + stampText(timeline.eras, day), true)
                TextButton(tr(R.string.point_remove), {
                    clearing = com.whitemoon319.ocvault.data.model.DayOrderChange(timeline, day, null)
                })
            }
        }
        if (periods.isNotEmpty() || onDate != null) item {
            Column {
                StampField(tr(R.string.period_filter), onDate, timeline.eras) { onDate = it }
                if (matches != null && Progress.Active !in matches.values) ReignHint(tr(R.string.period_none))
            }
        }
        items(blocks, key = { it.key }) { block ->
            ScaledEvent(zoom) {
                when (block) {
                    is Block.Single -> EventCard(
                        event = block.event, index = dayIndex, display = display, period = periods[block.event.id],
                        progress = matches?.get(block.event.id),
                        prev = block.prev,
                        eras = timeline.eras,
                        articles = articlesByEvent[block.event.id].orEmpty(),
                        project = project, onWrite = writeHere,
                        onOpenArticle = onOpenArticle, onHub = onHub, hubIndex = hubIndex,
                        ocById = ocById,
                        worldById = worldById,
                        onPoint = { dayEvent = block.event.id },
                        onTrial = { trying = block.event.id },
                        onFork = forkHere, onStudio = studioHere, active = active,
                        onEdit = if (cut || locked || branch != null && block.event !in branch.added) null
                            else ({ editing = block.event to false }),
                    )

                    is Block.Group -> {
                        val open = block.key in expandedGroups
                        GroupCard(
                            name = block.name,
                            count = block.items.size,
                            expanded = open,
                            onToggle = {
                                expandedGroups = if (open) {
                                    expandedGroups - block.key
                                } else {
                                    expandedGroups + block.key
                                }
                            },
                        )
                        if (open) {
                            block.items.forEachIndexed { j, ev ->
                                EventCard(
                                    event = ev, index = dayIndex, display = display, period = periods[ev.id],
                                    prev = if (j == 0) block.prev else block.items[j - 1],
                                    eras = timeline.eras,
                                    articles = articlesByEvent[ev.id].orEmpty(),
                                    project = project, onWrite = writeHere,
                                    onOpenArticle = onOpenArticle, onHub = onHub, hubIndex = hubIndex,
                                    ocById = ocById,
                                    worldById = worldById,
                                    onPoint = { dayEvent = ev.id },
                                    onTrial = { trying = ev.id },
                                    onFork = forkHere, onStudio = studioHere, active = active,
                                    onEdit = if (cut || locked || branch != null && ev !in branch.added) null
                                        else ({ editing = ev to false }),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    val leaf = com.whitemoon319.ocvault.ui.folio.LocalLeaf.current
    if (leaf != null) {
        com.whitemoon319.ocvault.ui.folio.Chronicle(leaf, main, state, zoom, events, cut, chosen.isNotEmpty(),
            create = { editing = TimelineEvent(stamp = branch?.nextStamp() ?: Stamp(eraId = timeline.eras.firstOrNull()?.id.orEmpty(), year = 1)) to true },
            fromMain = if (book != null && forkLine && book.main.clips.isEmpty() && state.canWrite) ({ event ->
                vm.projectLines.run(book, done = { fork = event.id }) { it.select(book, book.main.id) }
            }) else null, options = {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (branch == null && !cut) {
                        TextButton(tr(R.string.tl_eras), { showEras = true }, Modifier.testTag("timeline-eras"))
                        TextButton(tr(R.string.reign_display), { chooseCountries = true })
                        TextButton(tr(R.string.plan_pending), { pendingDesk = true })
                    }
                    if (book != null && branch != null) {
                        com.whitemoon319.ocvault.ui.time.StudioEntry(vm, com.whitemoon319.ocvault.ui.time.Desk.Scene)
                    }
                }
            }, rows = rows)
    } else Scaffold(
        topBar = {
            OcTopAppBar(
                title = tr(R.string.tab_timeline),
                subtitle = active?.label(),
                actions = {
                    if (branch == null && !cut) {
                        IconButton(onClick = { pendingDesk = true }, enabled = timeline.projectId.isNotBlank()) {
                            Icon(Icons.Outlined.Schedule, contentDescription = tr(R.string.plan_pending))
                        }
                        TextButton(tr(R.string.reign_display), { chooseCountries = true })
                        IconButton(onClick = { showEras = true }) {
                            Icon(Icons.Outlined.DateRange, contentDescription = tr(R.string.tl_eras))
                        }
                    }
                    if (!cut && !locked) IconButton(onClick = {
                        editing = TimelineEvent(
                            stamp = branch?.nextStamp() ?: Stamp(eraId = timeline.eras.firstOrNull()?.id.orEmpty(), year = 1)
                        ) to true
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = tr(R.string.tl_add))
                    }
                },
            )
        },
    ) { pad ->
        if (book == null && events.isEmpty() && unresolved.isEmpty() && timeline.dateRevisions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    tr(R.string.tl_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(pad).testTag("timeline-events").timelinePinch(zoom),
                state = zoom.list,
                contentPadding = PaddingValues(start = Spacing.listHorizontal, end = Spacing.listHorizontal,
                    top = Spacing.sm, bottom = 32.dp + com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (book != null) item { LineHeader(vm, state, book, main) }
                rows()
            }
        }
    }

    writing?.let { NewChapterDialog(vm, it, { writing = null }, onOpenArticle) }
    if (showEras) {
        val relations by vm.relations.collectAsStateWithLifecycle()
        EraDialog(
            worlds = worlds, tables = tables, timeline = timeline, relations = relations, people = ocs,
            book = book, articles = articles,
            onDismiss = { showEras = false }, onSave = vm.timelineEditor::saveEra,
        )
    }

    editing?.let { (ev, creating) ->
        val relations by vm.relations.collectAsStateWithLifecycle()
        fun persist(next: TimelineEvent?) {
            if (dialogs.saving.value) return
            if (branch != null) {
                vm.projectLines.run(book, { editing = null }) { it.event(book, ev.takeUnless { creating }, next) }
                return
            }
            dialogs.saving.value = true
            vm.timelineEditor.saveWorkEvent(timeline, ev.takeUnless { creating }, next, null, relations, tables) { ok ->
                dialogs.saving.value = false
                if (ok) editing = null else failed()
            }
        }
        TimelineEditDialog(
            dayOrders = timeline.dayOrders, pendingEvents = timeline.pendingEvents, tables = if (branch == null) tables else emptyList(),
            relations = relations.filter { branch == null && it.projectId == timeline.projectId },
            initial = ev,
            eras = timeline.eras,
            ocs = ocs,
            events = timeline.events,
            worlds = worlds,
            onDismiss = { editing = null },
            saving = dialogs.saving.value || state.busy || locked,
            onSave = ::persist,
            onDelete = if (creating) null else { { persist(null) } },
        )
    }
}

/* ═════════════════════ 时间轴的「块」 ═════════════════════ */

/** 渲染单位：一个独立事件，或者一折「大事件」 */
private sealed class Block {
    abstract val key: String

    data class Single(val event: TimelineEvent, val prev: TimelineEvent?) : Block() {
        override val key: String get() = event.id
    }

    data class Group(
        val name: String,
        val items: List<TimelineEvent>,
        val prev: TimelineEvent?,
    ) : Block() {
        /* key 带上首事件 id：同名的两段不连续会被拆成两个块，各自独立折叠 */
        override val key: String get() = "group:$name:${items.first().id}"
    }
}

/**
 * 把线性的事件列表切成块。
 *
 * 只合并**相邻**的同名事件。用户如果先写「大乱」、中间插了一条无关的、
 * 又写「大乱」，那是两个块 —— 时间轴的意义是顺序，为了合并而打乱顺序
 * 是本末倒置。
 */
private fun buildBlocks(events: List<TimelineEvent>): List<Block> {
    val out = ArrayList<Block>()
    var prev: TimelineEvent? = null
    var i = 0
    while (i < events.size) {
        val e = events[i]
        val g = e.group.trim()
        if (g.isEmpty()) {
            out += Block.Single(e, prev)
            prev = e
            i++
        } else {
            val run = ArrayList<TimelineEvent>()
            var j = i
            while (j < events.size && events[j].group.trim() == g) {
                run += events[j]
                j++
            }
            out += Block.Group(g, run, prev)
            prev = run.last()
            i = j
        }
    }
    return out
}

/** 折起来的大事件：一行标题 + 数量，点一下展开里面的事件 */
@Composable
private fun GroupCard(name: String, count: Int, expanded: Boolean, onToggle: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                tr(R.string.tl_group_n, name, count),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
