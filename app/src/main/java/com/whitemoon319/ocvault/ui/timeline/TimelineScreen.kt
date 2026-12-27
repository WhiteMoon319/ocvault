package com.whitemoon319.ocvault.ui.timeline

import com.whitemoon319.ocvault.data.roleplay.actorLabels

import androidx.compose.foundation.background
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.repo.EraChange
import com.whitemoon319.ocvault.data.model.DurationIndex
import com.whitemoon319.ocvault.data.model.DayIndex
import com.whitemoon319.ocvault.data.model.EventPeriod
import com.whitemoon319.ocvault.data.model.Progress
import com.whitemoon319.ocvault.ui.roleplay.formValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.Card
import androidx.compose.material3.CardDefaults
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.HorizontalDivider
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.CountryReigns
import com.whitemoon319.ocvault.data.model.ChapterTimeline
import com.whitemoon319.ocvault.data.model.atEvent
import com.whitemoon319.ocvault.data.model.pathIn
import com.whitemoon319.ocvault.ui.article.NewChapterDialog
import com.whitemoon319.ocvault.ui.article.writingDialogs
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.Oc
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Timeline
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.WorldSection
import com.whitemoon319.ocvault.data.model.newId
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.text.tr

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
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val worlds by vm.worlds.collectAsStateWithLifecycle()
    val articles by vm.articles.collectAsStateWithLifecycle()
    val project by vm.currentProject.collectAsStateWithLifecycle()
    val hubIndex = com.whitemoon319.ocvault.ui.world.rememberBacklinks(vm)
    val articlesByEvent = remember(articles, timeline) { ChapterTimeline(timeline).byEvent(articles) }
    var writing by writingDialogs(timeline.projectId).seed
    val writeHere: (TimelineEvent) -> Unit = { event ->
        writing = Article(projectId = timeline.projectId).atEvent(event)
    }
    val dialogs = com.whitemoon319.ocvault.ui.article.writingDialogs(timeline.projectId)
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
    val display = rememberReignDisplay(vm, timeline, worlds, chooseCountries, { chooseCountries = false }) {
        editing = it to false
    }
    /*
     * 双指缩放。
     *
     * 宏观和微观是同一份内容的两端视图：缩到 0.55 看得到整个纪元的骨架，
     * 放到 1 以上读得清每一行。所以不做「两种模式切换」，做连续缩放。
     *
     * 只认**两指**（下面 pointerInput 里判 pressed.size >= 2）：单指仍然交给
     * LazyColumn 滚动。用现成的 transformable 会把单指拖拽一并吃掉，
     * 那样列表就滚不动了。
     */
    var scale by remember { mutableFloatStateOf(1f) }

    val ocById = remember(ocs) { ocs.associateBy { it.id } }
    val worldById = remember(worlds) { worlds.associateBy { it.id } }
    val dayIndex = remember(timeline) { DayIndex(timeline) }
    val events = remember(dayIndex) { dayIndex.sorted() }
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
    var onDate by androidx.compose.runtime.key(timeline.projectId) { formValue<Stamp?> { null } }
    val periods = remember(timeline) {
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
    var expandedGroups by remember { mutableStateOf(emptySet<String>()) }

    Scaffold(
        topBar = {
            OcTopAppBar(
                title = tr(R.string.tab_timeline),
                actions = {
                    IconButton(onClick = { pendingDesk = true }, enabled = timeline.projectId.isNotBlank()) {
                        Icon(Icons.Outlined.Schedule, contentDescription = tr(R.string.plan_pending))
                    }
                    TextButton(tr(R.string.reign_display), { chooseCountries = true })
                    IconButton(onClick = { showEras = true }) {
                        Icon(Icons.Outlined.DateRange, contentDescription = tr(R.string.tl_eras))
                    }
                    IconButton(onClick = {
                        editing = TimelineEvent(
                            stamp = Stamp(eraId = timeline.eras.firstOrNull()?.id.orEmpty(), year = 1)
                        ) to true
                    }) {
                        Icon(Icons.Outlined.Add, contentDescription = tr(R.string.tl_add))
                    }
                },
            )
        },
    ) { pad ->
        if (events.isEmpty() && unresolved.isEmpty() && timeline.dateRevisions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    tr(R.string.tl_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.changes.all { !it.pressed }) break
                                val pressed = e.changes.filter { it.pressed }
                                if (pressed.size < 2) continue
                                val a = pressed[0]
                                val b = pressed[1]
                                val before = (a.previousPosition - b.previousPosition).getDistance()
                                val now = (a.position - b.position).getDistance()
                                if (before > 1f && now > 1f) {
                                    scale = (scale * (now / before)).coerceIn(0.55f, 2.2f)
                                }
                                /* 两指时把手势吃掉，别让它同时滚列表 */
                                e.changes.forEach { it.consume() }
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        transformOrigin = TransformOrigin(0f, 0f),
                    ),
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.listHorizontal, end = Spacing.listHorizontal, top = Spacing.sm,
                    bottom = 32.dp + com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (timeline.dateRevisions.isNotEmpty()) item("date-revisions") {
                    TextButton(tr(R.string.rev_log) + " · ${timeline.dateRevisions.size}", { history = true })
                }
                items(unresolved, key = { "lost:" + com.whitemoon319.ocvault.ui.roleplay.encodeStamp(it) }) { day ->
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
                    when (block) {
                        is Block.Single -> EventCard(
                            event = block.event, index = dayIndex, display = display, period = periods[block.event.id],
                            progress = matches?.get(block.event.id),
                            prev = block.prev,
                            events = events,
                            eras = timeline.eras,
                            articles = articlesByEvent[block.event.id].orEmpty(),
                            project = project, onWrite = writeHere,
                            onOpenArticle = onOpenArticle, onHub = onHub, hubIndex = hubIndex,
                            ocById = ocById,
                            worldById = worldById,
                            onPoint = { dayEvent = block.event.id },
                            onTrial = { trying = block.event.id },
                            onEdit = { editing = block.event to false },
                        )

                        is Block.Group -> {
                            val open = block.name in expandedGroups
                            GroupCard(
                                name = block.name,
                                count = block.items.size,
                                expanded = open,
                                onToggle = {
                                    expandedGroups = if (open) {
                                        expandedGroups - block.name
                                    } else {
                                        expandedGroups + block.name
                                    }
                                },
                            )
                            if (open) {
                                block.items.forEachIndexed { j, ev ->
                                    EventCard(
                                        event = ev, index = dayIndex, display = display, period = periods[ev.id],
                                        prev = if (j == 0) block.prev else block.items[j - 1],
                                        events = events,
                                        eras = timeline.eras,
                                        articles = articlesByEvent[ev.id].orEmpty(),
                                        project = project, onWrite = writeHere,
                                        onOpenArticle = onOpenArticle, onHub = onHub, hubIndex = hubIndex,
                                        ocById = ocById,
                                        worldById = worldById,
                                        onPoint = { dayEvent = ev.id },
                                        onTrial = { trying = ev.id },
                                        onEdit = { editing = ev to false },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    writing?.let { NewChapterDialog(vm, it, { writing = null }, onOpenArticle) }
    if (showEras) {
        val relations by vm.relations.collectAsStateWithLifecycle()
        EraDialog(
            worlds = worlds, tables = tables, timeline = timeline, relations = relations, people = ocs,
            onDismiss = { showEras = false }, onSave = vm.timelineEditor::saveEra,
        )
    }

    editing?.let { (ev, creating) ->
        val relations by vm.relations.collectAsStateWithLifecycle()
        fun persist(next: TimelineEvent?) {
            if (dialogs.saving.value) return
            dialogs.saving.value = true
            vm.timelineEditor.saveWorkEvent(timeline, ev.takeUnless { creating }, next, null, relations, tables) { ok ->
                dialogs.saving.value = false
                if (ok) editing = null else failed()
            }
        }
        TimelineEditDialog(
            pendingEvents = timeline.pendingEvents, tables = tables, relations = relations.filter { it.projectId == timeline.projectId },
            initial = ev,
            eras = timeline.eras,
            ocs = ocs,
            events = timeline.events,
            worlds = worlds,
            onDismiss = { editing = null },
            saving = dialogs.saving.value,
            onSave = ::persist,
            onDelete = if (creating) null else { { persist(null) } },
        )
    }
}

/* ------------------------------ 一个事件 ------------------------------ */

/**
 * 国祚文案。
 *
 * 抽成一个 @Composable 小函数是因为 `tr()` 只能在 composable 作用域里调用，
 * 而它在 `buildString` 的 lambda 内部会被拒绝（calculation block）。
 * 提前算成字符串再拼，比在 lambda 里赌编译器宽容可靠。
 */
@Composable
private fun EventCard(
    display: ReignDisplay,
    period: EventPeriod?,
    progress: Progress? = null,
    event: TimelineEvent,
    prev: TimelineEvent?,
    index: DayIndex,
    events: List<TimelineEvent>,
    eras: List<Era>,
    articles: List<Article>,
    project: com.whitemoon319.ocvault.data.model.Project?,
    onWrite: (TimelineEvent) -> Unit,
    onOpenArticle: (String) -> Unit,
    hubIndex: com.whitemoon319.ocvault.ui.world.WorldBacklinkIndex,
    onHub: (String) -> Unit,
    ocById: Map<String, Oc>,
    worldById: Map<String, WorldEntry>,
    onPoint: () -> Unit,
    onTrial: () -> Unit,
    onEdit: () -> Unit,
) {
    /*
     * 这一刻相对「它之前」的变化。
     *
     * 这是整个页面的重点：用户不该在这里填任何东西，而应该一眼看出
     * 「谁变了、变成什么」。原始数据在角色页 / 世界页按时间点录入。
     */
    val prior = remember(index, event) { index.boundary(event.stamp, event.id, before = true) }
    val changes = remember(event, events, eras, prior) {
        TimelineMath.changesBefore(eras, events, event, prior)
            /* `_free` 是没有归属的自由补充（老数据），它不对应任何条目，不参与摘要 */
            .filter { it.targetId != "_free" }
    }
    val gap = remember(event, prev, eras) {
        if (prev == null) null else TimelineMath.yearsBetween(eras, prev.stamp, event.stamp)
    }
    val ink = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    val dim = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable { onEdit() },
    ) {
        /*
         * 轴上的一段：竖线 + 节点。
         *
         * 每张卡各画自己那一段，相邻卡片的线段首尾相接 —— 比在页面级画一条
         * 定高的长线省事，也不会因为列表项高度不同而断掉。
         */
        Canvas(Modifier.width(26.dp).fillMaxHeight()) {
            val cx = size.width / 2f
            drawLine(
                color = line,
                start = Offset(cx, 0f),
                end = Offset(cx, size.height),
                strokeWidth = 2f * density,
            )
            drawCircle(color = ink, radius = 5f * density, center = Offset(cx, 14f * density))
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = Spacing.xs, top = 2.dp, bottom = Spacing.snug),
        ) {
            if (gap != null && gap > 0) {
                Text(
                    tr(R.string.tl_gap, gap),
                    style = MaterialTheme.typography.labelSmall,
                    color = dim,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                stampText(eras, event.stamp),
                style = MaterialTheme.typography.labelMedium,
                color = ink,
            )
            EventReigns(display, event.stamp)
            if (progress != null) Text(tr(when (progress) {
                Progress.Active -> R.string.period_match
                Progress.Uncertain -> R.string.period_uncertain
                else -> R.string.period_review
            }), style = MaterialTheme.typography.titleSmall)
            if (period != null) PeriodSummary(eras, period)
            if (event.title.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            /*
             * 谁干了什么。
             *
             * 和下面的「谁变了」并列：上面是动作（这几个人做了这件事），
             * 下面是状态（这几个字段从旧值变成新值）。两件事都记，不互相替代。
             */
            if (event.actorIds.isNotEmpty() || event.action.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                val who = remember(index, event, ocById, events) { index.actorLabels(event, ocById, events) }
                Text(
                    buildString {
                        if (who.isNotEmpty()) append(who.joinToString("、"))
                        if (event.action.isNotBlank()) {
                            if (who.isNotEmpty()) append(" · ")
                            append(event.action)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
            }
            /*
             * 因果：这一件事是什么引起的。
             *
             * 只写名字不画箭头 —— 时间轴上事件本来就是一条线，再加因果箭头，
             * 三五个事件就成蜘蛛网了。
             */
            if (event.causeIds.isNotEmpty()) {
                val causeNames = event.causeIds.mapNotNull { id ->
                    events.firstOrNull { it.id == id }?.let { c ->
                        c.title.ifBlank { TimelineMath.timelineStampLabel(eras, c.stamp) }
                    }
                }
                if (causeNames.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr(R.string.tl_cause_of, causeNames.joinToString("、")),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            changes.take(8).forEach { ch ->
                val who = ocById[ch.targetId]?.name?.ifBlank { null }
                    ?: worldById[ch.targetId]?.title?.ifBlank { null }
                    ?: tr(R.string.ed_untitled)
                val label = when {
                    ch.key == "name" -> tr(R.string.tl_ch_name)
                    ch.key == "subtitle" -> tr(R.string.tl_ch_subtitle)
                    ch.key == "role" -> tr(R.string.tl_ch_role)
                    ch.key == "title" -> tr(R.string.tl_ch_title)
                    ch.key == "content" -> tr(R.string.tl_ch_content)
                    ch.key == "category" -> tr(R.string.tl_ch_category)
                    ch.key.startsWith(WorldSection.PREFIX) -> worldById[ch.targetId]?.sections
                        ?.firstOrNull { it.key == ch.key }?.title ?: tr(R.string.tl_ch_removed)
                    ch.key.startsWith("f:") ->
                        ocById[ch.targetId]?.fields
                            ?.firstOrNull { "f:" + it.id == ch.key }?.name
                            ?: tr(R.string.tl_ch_field)
                    ch.key.startsWith("+") -> ch.key.removePrefix("+")
                    ch.key.startsWith("-") -> tr(R.string.tl_ch_removed)
                    else -> ch.key
                }
                val from = ch.from.take(24)
                val to = ch.to.take(24)
                Text(
                    if (from.isBlank()) {
                        tr(R.string.tl_ch_set, who, label, to)
                    } else {
                        tr(R.string.tl_ch_from_to, who, label, from, to)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = dim,
                )
            }
            if (changes.size > 8) {
                Text(
                    tr(R.string.tl_ch_more, changes.size - 8),
                    style = MaterialTheme.typography.labelSmall,
                    color = dim,
                )
            }
            if (event.note.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    event.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = dim,
                )
            }
            /*
             * 这一刻的文章：只给标题和涉及的角色。
             *
             * 不放正文摘要 —— 时间轴是「看全局」的地方，把正文塞进来会让每张
             * 事件卡拉成三屏，一眼扫不出这条线上发生过什么。
             */
            Column(Modifier.padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                com.whitemoon319.ocvault.ui.world.BacklinkRows(hubIndex, event.id, event.stamp,
                    event.overrides.keys.toList() + articles.flatMap { it.linkedWorldIds }, onHub)
                Actions {
                    TextButton(tr(R.string.point_title), onClick = onPoint)
                    TextButton(tr(R.string.rev_try), onClick = onTrial)
                    TextButton(tr(R.string.chapter_write_event), onClick = { onWrite(event) })
                    val pair = event.actorIds.distinct().filter { it in ocById }
                    if (project != null && pair.size == 2) TextButton(tr(R.string.bond_log), {
                        onHub(com.whitemoon319.ocvault.ui.relation.pairRoute(project.id, pair[0], pair[1], event.stamp))
                    })
                    if (project != null) TextButton(tr(R.string.gp_new), {
                        onHub(com.whitemoon319.ocvault.ui.roleplay.groupRoute(project.id, event.id,
                            date = event.stamp, point = event.id.takeIf { index.groups(event.stamp) != null }))
                    })
                }
            }
            if (articles.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.tight),
                )
                articles.forEach { a ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenArticle(a.id) }
                            .padding(vertical = Spacing.xs),
                    ) {
                        Text(
                            listOf(a.pathIn(project), a.title.ifBlank { tr(R.string.art_untitled) })
                                .filter { it.isNotBlank() }.joinToString(" › "),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val names = a.linkedOcIds.mapNotNull { ocById[it]?.name?.ifBlank { null } }
                        if (names.isNotEmpty()) {
                            Text(
                                names.joinToString("、"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EraDialog(
    worlds: List<WorldEntry>,
    tables: List<CountryReigns>,
    timeline: Timeline,
    relations: List<Relation>,
    people: List<Oc>,
    onDismiss: () -> Unit,
    onSave: (EraChange, (Boolean) -> Unit) -> Unit,
) {
    val eras = timeline.eras
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Era?>(null) }
    var editing by remember { mutableStateOf<Era?>(null) }
    // A stale editor must never recreate a deleted era or overwrite a concurrent edit.
    val base = remember(editing, pending) { timeline }
    val stale = (editing != null || pending != null) && base != timeline
    fun save(change: EraChange) {
        if (saving || stale) return
        saving = true
        onSave(change) { ok ->
            saving = false
            failed = !ok
            if (ok) { pending = null; editing = null }
        }
    }
    @Composable fun showProblems(problems: EraChange.Problems?) {
        if (problems == null || problems.empty) return
        ReignHint(tr(R.string.period_era_blocked), true)
        for (event in problems.events) Text(event.title.ifBlank { stampText(eras, event.stamp) })
        val names = remember(people) { people.associate { it.id to it.name } }
        for (r in problems.relations) {
            Text(tr(R.string.bond_pair, names[r.fromId].orEmpty(), names[r.toId].orEmpty()) + " · " + r.type)
        }
    }
    fun affected(era: Era) = tables.flatMap { table ->
        val country = worlds.find { it.id == table.countryId && it.projectId == table.projectId }
        table.periods.filter { row ->
            listOfNotNull(row.start, row.until).any { TimelineMath.eraOf(eras, it.eraId)?.id == era.id }
        }.map { country?.title.orEmpty() to it }
    }
    @Composable fun affectedRows(rows: List<Pair<String, com.whitemoon319.ocvault.data.model.ReignPeriod>>) {
        for ((country, row) in rows) {
            val kind = tr(if (row.office) R.string.reign_office else R.string.reign_name)
            Text(listOf(country.ifBlank { tr(R.string.ed_untitled) }, kind, row.name,
                periodLabel(eras, row)).joinToString(" · "))
        }
    }
    pending?.let { era ->
        val rows = affected(era)
        val change = remember(base, era) { EraChange.remove(base, era.id) }
        val problems = remember(change, relations) { change?.problems(relations) }
        OcDialog(onDismissRequest = { if (!saving) pending = null }, title = { Text(era.name) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr(R.string.tl_era_move))
                if (rows.isNotEmpty()) Text(tr(R.string.reign_review, rows.size))
                if (rows.isNotEmpty()) ReignHint(tr(R.string.reign_era_loss), true)
                affectedRows(rows)
                if (failed || stale) ReignHint(tr(R.string.tl_era_failed), true)
                showProblems(problems)
            } },
            confirmButton = { TextButton(tr(R.string.tl_delete), { save(requireNotNull(change)) },
                enabled = !saving && !stale && problems?.empty == true) },
            dismissButton = { TextButton(tr(R.string.tl_cancel), { pending = null }, enabled = !saving) })
        return
    }

    OcDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(tr(R.string.tl_eras)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (eras.size > 1) Text(tr(R.string.tl_era_move))
                if (failed || stale) Text(tr(R.string.tl_era_failed), color = MaterialTheme.colorScheme.error)
                eras.forEach { era ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.tight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(era.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${tr(R.string.tl_era_start)}: ${era.startAbsolute}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(enabled = !saving && editing == null, onClick = { failed = false; editing = era }) {
                            Icon(Icons.Outlined.Edit, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                failed = false; pending = era
                            },
                            /* 只剩一个时按钮不出现 —— 而不是点了弹个「不能删」。能点却没用最烦人 */
                            enabled = eras.size > 1 && !saving && editing == null,
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = tr(R.string.tl_delete))
                        }
                    }
                }
                if (editing == null) {
                    TextButton("+ " + tr(R.string.tl_eras), onClick = { failed = false; editing = Era(id = newId()) })
                } else {
                    val draft = editing!!
                    var name by remember(draft.id) { mutableStateOf(draft.name) }
                    var start by remember(draft.id) { mutableStateOf(draft.startAbsolute.toString()) }
                    Column(Modifier.fillMaxWidth()) {
                        TextField(
                            value = name, enabled = !saving,
                            onValueChange = { name = it },
                            label = tr(R.string.tl_era_name),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        TextField(
                            value = start, enabled = !saving,
                            onValueChange = { start = it.filter { c -> c.isDigit() || c == '-' } },
                            label = tr(R.string.tl_era_start),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            tr(R.string.tl_era_start_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val impacted = affected(draft)
                        if (impacted.isNotEmpty() && draft.startAbsolute.toString() != start) {
                            ReignHint(tr(R.string.reign_review, impacted.size), true)
                            affectedRows(impacted)
                        }
                        val change = remember(base, draft, name, start) {
                            start.toLongOrNull()?.let { year ->
                                EraChange.edit(base, draft.copy(name = name.trim().ifBlank { "…" }, startAbsolute = year))
                            }
                        }
                        val problems = remember(change, relations) { change?.problems(relations) }
                        showProblems(problems)
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            TextButton(tr(R.string.tl_cancel), { editing = null }, enabled = !saving)
                            TextButton(tr(R.string.tl_save), { save(requireNotNull(change)) },
                                enabled = !saving && !stale && problems?.empty == true)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(tr(R.string.label_close), enabled = !saving, onClick = onDismiss) },
    )
}

/* ------------------------------ 工具 ------------------------------ */

/**
 * 时间点的显示文本。月日为 0 时不显示那一段。
 *
 * 标 @Composable 是必须的：它内部调 `tr()`（本身是 @Composable，要读文风开关和
 * Locale）。少了这个标注就是「Composable calls are not allowed」的经典报错。
 */
@Composable
internal fun stampText(eras: List<Era>, stamp: Stamp): String {
    val era = TimelineMath.eraOf(eras, stamp.eraId) ?: return stamp.year.toString()
    return when {
        stamp.day > 0 -> tr(R.string.tl_d_ymd, era.name, stamp.year, stamp.month, stamp.day)
        stamp.month > 0 -> tr(R.string.tl_d_ym, era.name, stamp.year, stamp.month)
        else -> tr(R.string.tl_d_y, era.name, stamp.year)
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
