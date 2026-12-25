package com.whitemoon319.ocvault.ui.relation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Slider
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.ui.platform.LocalContext
import com.whitemoon319.ocvault.data.model.BondIndex
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.timeline.ReignHint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.RELATION_COLOR_TOKENS
import com.whitemoon319.ocvault.data.model.RELATION_LINE_STYLES
import com.whitemoon319.ocvault.data.model.Relation
import com.whitemoon319.ocvault.data.model.RelationDirection
import com.whitemoon319.ocvault.data.model.relationTypeStyle
import com.whitemoon319.ocvault.data.model.TypeCatalog
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.data.model.Era
import com.whitemoon319.ocvault.data.model.TimelineEvent
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.VaultViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.whitemoon319.ocvault.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.profile.VersionHistoryDialog

@Composable
fun RelationEditScreen(vm: VaultViewModel, id: String, onBack: () -> Unit) {
    val writer = remember(id) { vm.RelationWriter() }
    var stale by remember(id) { mutableStateOf(false) }
    var reload by remember(id) { mutableStateOf(false) }
    val context = LocalContext.current
    val rejected = tr(R.string.bond_save_rejected)
    var submitted by remember(id) { mutableStateOf<Relation?>(null) }
    var draft by remember(id) { mutableStateOf<Relation?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    /* 历史面板（备份）。和角色编辑页共用同一个 VersionHistoryDialog */
    var showHistory by remember { mutableStateOf(false) }
    var currentPayload by remember(id) { mutableStateOf("") }
    /* 「自定义类型」的输入 */
    var showAddType by rememberSaveable(id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var versionList by remember(id) {
        mutableStateOf(emptyList<com.whitemoon319.ocvault.data.repo.VersionHistory.VersionInfo>())
    }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val isDarkTheme = com.whitemoon319.ocvault.ui.theme.LocalDarkTheme.current
    /* 生效区间要用当前企划的纪元表换算 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val relations by vm.relations.collectAsStateWithLifecycle()
    val views by vm.relationViews.collectAsStateWithLifecycle()
    val catalog = remember(projectId, settings, relations, views) { TypeCatalog(projectId, settings, relations, views) }

    LaunchedEffect(id) {
        val latest = writer.load(id)
        val pending = vm.pendingRelation(id)?.takeIf { latest != null && it.projectId == latest.projectId }
        draft = pending ?: latest
        submitted = latest
        stale = pending != null
        loaded = true
    }

    val deletedNow = remember(id) { mutableStateOf(false) }
    fun submit(d: Relation) {
        if (deletedNow.value) return
        if (stale) {
            vm.retainRelation(d)
            return
        }
        if (d == submitted) return
        submitted = d
        writer.save(d, timeline) { ok ->
            if (!ok && !stale) {
                stale = true
                draft?.let(vm::retainRelation)
                android.widget.Toast.makeText(context, rejected, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null || d == submitted) return@LaunchedEffect
        delay(500)
        if (draft != d || submitted == d) return@LaunchedEffect
        submit(d)
    }

    /*
     * 删除标记。删除确认后立刻 onBack()，onDispose 里那道「离开前保存」
     * 会把已打墓碑的记录再写一次 —— 写回 deleted=false 就复活了。
     * Repo 层已经拦了（write 拒绝写墓碑），这里是第二道，让它压根不发。
     */

    com.whitemoon319.ocvault.ui.SaveOnExit(id) {
        if (!deletedNow.value) draft?.let(::submit)
    }

    val rel = draft
    if (rel == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) tr(R.string.red_gone) else tr(R.string.ed_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val index = remember(timeline) { BondIndex(timeline) }
    val history = remember(index, rel) { index.history(rel) }
    val span = history.span
    val boundaryError = tr(R.string.bond_reverse)
    val phaseError = tr(R.string.bond_outside)
    fun boundary(next: Relation) {
        val check = index.history(next)
        val from = index.key(check.span.since)
        val until = index.key(check.span.until)
        when {
            from != null && until != null && until <= from ->
                android.widget.Toast.makeText(context, boundaryError, android.widget.Toast.LENGTH_LONG).show()
            check.issue != null && history.issue == null ->
                android.widget.Toast.makeText(context, phaseError, android.widget.Toast.LENGTH_LONG).show()
            else -> draft = next
        }
    }
    var spanMenu by remember { mutableStateOf<String?>(null) }

    val fromName = ocs.firstOrNull { it.id == rel.fromId }?.name ?: "？"
    val toName = ocs.firstOrNull { it.id == rel.toId }?.name ?: "？"

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
                    }
                },
                title = "$fromName ↔ $toName",
                actions = {
                    /*
                     * 历史 = 备份。关系的每次保存都会记一版（Repo.write 对
                     * 所有 kind 一视同仁），所以这里只是把已有的东西露出来，
                     * 不是新造一份备份。
                     */
                    IconButton(onClick = {
                        scope.launch {
                            versionList = vm.loadVersions(id)
                            currentPayload = vm.currentPayload(id).orEmpty()
                            showHistory = true
                        }
                    }) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = tr(R.string.label_history),
                        )
                    }
                    IconButton(enabled = !stale && !deletedNow.value, onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = tr(R.string.ed_delete),
                            tint = MaterialTheme.colorScheme.error)
                    }
                },
                color = MaterialTheme.colorScheme.background,
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (stale) item(key = "stale") {
                ReignHint(rejected, true)
                TextButton(tr(R.string.world_reload), { reload = true })
            }
            item {
                Text(tr(R.string.red_kinds), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    tr(R.string.red_kinds_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.height(Spacing.tight))
            }
            item {
                /*
                 * 两行 chips，避免一行塞不下。选中态来自 typeList 而不是
                 * types：老记录只有 type 没有 types，直接读 types 会让它
                 * 显示成「一个都没选」，作者一碰就把它清空了。
                 */
                val pickedTypes = rel.typeList
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                    Actions {
                        catalog.options(pickedTypes).forEach { type ->
                            OcFilterChip(
                                selected = type in pickedTypes,
                                onClick = {
                                    /*
                                     * 切换而不只是「设为」。取消掉最后一个也算
                                     * 合法状态（type 变空串），关系图上就不画
                                     * 标签 —— 比逼用户至少选一个要诚实。
                                     */
                                    val next = if (type in pickedTypes) {
                                        pickedTypes - type
                                    } else {
                                        pickedTypes + type
                                    }
                                    draft = rel.withTypes(next)
                                },
                                label = { Text(if (type in catalog.archived) tr(R.string.rt_archived, type) else type) },
                            )
                        }
                    }
                    /* 自己起的类型。放在网格内部，视觉上属于「类型」这一块 */
                    OcTextButtonEx(tr(R.string.rel_type_add), onClick = { showAddType = true })
                }
                /*
                 * 类型样式：给选中的第一个类型调颜色令牌与线型。
                 * 颜色按主题令牌存，深浅与纯黑主题都跟着走；线型是颜色之外的第二通道。
                 */
                val styleTarget = pickedTypes.firstOrNull()
                if (styleTarget != null) {
                    val currentStyle = settings.relationTypeStyle(projectId, styleTarget)
                    Column(
                        modifier = Modifier.padding(top = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.tight),
                    ) {
                        Text(
                            tr(R.string.rel_style_for, styleTarget),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RELATION_COLOR_TOKENS.forEach { token ->
                                val selected = currentStyle.colorToken == token
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(relationTokenColor(token, isDarkTheme))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape,
                                        )
                                        .clickable {
                                            vm.setRelationTypeStyle(
                                                projectId,
                                                styleTarget,
                                                currentStyle.copy(
                                                    colorToken = if (selected) "" else token,
                                                ),
                                            )
                                        },
                                )
                            }
                        }
                        Actions {
                            RELATION_LINE_STYLES.forEach { style ->
                                OcFilterChip(
                                    selected = currentStyle.lineStyle == style,
                                    onClick = {
                                        vm.setRelationTypeStyle(
                                            projectId,
                                            styleTarget,
                                            currentStyle.copy(
                                                lineStyle = if (currentStyle.lineStyle == style) "" else style,
                                            ),
                                        )
                                    },
                                    label = {
                                        Text(
                                            tr(
                                                when (style) {
                                                    "dashed" -> R.string.rel_line_dashed
                                                    "dotted" -> R.string.rel_line_dotted
                                                    else -> R.string.rel_line_solid
                                                },
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                if (pickedTypes.isEmpty()) {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        tr(R.string.red_kinds_empty),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            item {
                Text(
                    tr(R.string.rel_direction),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Actions {
                    listOf(
                        RelationDirection.Directed to R.string.rel_direction_directed,
                        RelationDirection.Mutual to R.string.rel_direction_mutual,
                        RelationDirection.Undirected to R.string.rel_direction_undirected,
                    ).forEach { (direction, label) ->
                        OcFilterChip(
                            selected = rel.direction == direction,
                            onClick = { draft = rel.copy(direction = direction) },
                            label = { Text(tr(label)) },
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
            }

            item {
                Text(
                    tr(R.string.red_intensity, rel.intensity),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = rel.intensity.toFloat(),
                    onValueChange = {
                        val v = it.roundToInt().coerceIn(1, 5)
                        if (v != rel.intensity) draft = rel.copy(intensity = v)
                    },
                    valueRange = 1f..5f,
                    steps = 3,
                )
            }

            item {
                Text(tr(R.string.bond_baseline), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Spacing.sm))
                TextField(rel.fromAddress, { draft = rel.copy(fromAddress = it) }, Modifier.fillMaxWidth(),
                    tr(R.string.bond_address, fromName, toName), singleLine = true)
            }
            item {
                TextField(
                    value = rel.fromView,
                    onValueChange = { draft = rel.copy(fromView = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.red_view_how, fromName, toName),
                    useLabelAsPlaceholder = true,
                    minLines = 3,
                    maxLines = 10,
                )
            }

            item {
                TextField(rel.toAddress, { draft = rel.copy(toAddress = it) }, Modifier.fillMaxWidth(),
                    tr(R.string.bond_address, toName, fromName), singleLine = true)
            }
            item {
                TextField(
                    value = rel.toView,
                    onValueChange = { draft = rel.copy(toView = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.red_view_how, toName, fromName),
                    useLabelAsPlaceholder = true,
                    minLines = 3,
                    maxLines = 10,
                )
            }

            /*
             * 生效区间。
             *
             * 这是「朋友会变」的实现方式：不是删掉旧关系，而是它在那之前还不存在。
             * 两端都可空 —— 大多数关系确实从头到尾都在，逼用户填只会让他们瞎填。
             *
             * 每一端可以填时刻，也可以绑一个时间轴事件（二选一）：绑事件后事件改期，
             * 关系自动跟着走；事件被删则标为「待确认」，不静默当成一直有效。
             */
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    StampField(
                        label = tr(R.string.red_since),
                        stamp = if (rel.startEventId == null) rel.since else span.since,
                        eras = timeline.eras,
                        onPick = { boundary(rel.copy(since = it, startEventId = null)) },
                    )
                    SpanEventRow(
                        eventId = rel.startEventId,
                        title = span.startEventTitle,
                        stale = span.staleStart,
                        label = tr(R.string.red_since_event),
                        onClick = { spanMenu = "start" },
                    )
                    if (span.staleStart) SpanStaleHint()
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    StampField(
                        label = tr(R.string.red_until),
                        stamp = if (rel.endEventId == null) rel.until else span.until,
                        eras = timeline.eras,
                        onPick = { boundary(rel.copy(until = it, endEventId = null)) },
                    )
                    SpanEventRow(
                        eventId = rel.endEventId,
                        title = span.endEventTitle,
                        stale = span.staleEnd,
                        label = tr(R.string.red_until_event),
                        onClick = { spanMenu = "end" },
                    )
                    if (span.staleEnd) SpanStaleHint()
                }
            }
            item {
                Text(
                    tr(R.string.red_span_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "phases") {
                PhaseList(rel, timeline, fromName, toName, catalog) { draft = it }
            }
            item {
                TextField(
                    value = rel.note,
                    onValueChange = { draft = rel.copy(note = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.red_note),
                    useLabelAsPlaceholder = true,
                    minLines = 3,
                    maxLines = 8,
                )
            }

            item {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    tr(R.string.world_autosave_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showAddType && rel.projectId == projectId) androidx.compose.runtime.key(projectId, id) {
        AddRelationType(vm, catalog, { showAddType = false }) { name ->
            draft = rel.withTypes((rel.typeList + name).distinct())
        }
    }

    if (reload) OcDialog(onDismissRequest = { reload = false },
        title = { Text(tr(R.string.slice_discard_question)) },
        confirmButton = { TextButton(tr(R.string.world_reload), {
            reload = false
            scope.launch {
                val latest = writer.load(id)
                vm.forgetRelation(id)
                submitted = latest; draft = latest; stale = false
            }
        }) }, dismissButton = { TextButton(tr(R.string.tl_cancel), { reload = false }) })

    if (showHistory) {
        VersionHistoryDialog(
            versions = versionList,
            currentPayload = currentPayload,
            loadPayload = { seq -> vm.payloadAt(id, seq) },
            previewNotice = { Text(tr(R.string.dq_version)) },
            onRestore = restore@{ seq ->
                if (stale || draft != submitted) return@restore false
                val restored = writer.restore(seq, currentPayload, timeline) ?: return@restore false
                submitted = restored; draft = restored
                versionList = vm.loadVersions(id)
                currentPayload = vm.currentPayload(id).orEmpty()
                true
            },
            onDismiss = { showHistory = false },
        )
    }

    if (confirmDelete) {
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr(R.string.red_delete_title)) },
                text = {
                    val title = rel.type.ifBlank { tr(R.string.ed_untitled) }
                    val pair = tr(R.string.bond_pair, fromName.ifBlank { rel.fromId }, toName.ifBlank { rel.toId })
                    Text(tr(R.string.red_delete_body, "$pair · $title · #${rel.id.take(8)}",
                        rel.phases.size, rel.dialogueLinks.size), Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
                },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.ed_delete), onClick = {
                        confirmDelete = false
                        deletedNow.value = true
                        writer.delete { ok ->
                            if (ok) onBack() else {
                                deletedNow.value = false
                                stale = true
                                draft?.let(vm::retainRelation)
                                android.widget.Toast.makeText(context, rejected, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = {
                    TextButton(tr(R.string.ed_nevermind), onClick = { confirmDelete = false })
                },
            )
        }
    }

    spanMenu?.let { which ->
        SpanEventPicker(
            events = timeline.events,
            eras = timeline.eras,
            onDismiss = { spanMenu = null },
            onPick = { id ->
                if (which == "start" && rel.startEventId != id) boundary(rel.copy(startEventId = id, since = null))
                if (which == "end" && rel.endEventId != id) boundary(rel.copy(endEventId = id, until = null))
                spanMenu = null
            },
        )
    }
}

/** 绑定事件的入口行：未绑定时显示「绑到事件…」，绑定后显示事件名，可点开重选或解绑。 */
@Composable
private fun SpanEventRow(
    eventId: String?,
    title: String?,
    stale: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    val text = when {
        eventId == null -> label
        stale -> tr(R.string.red_span_stale) + " · " + label
        else -> tr(R.string.red_span_event_bound, title ?: tr(R.string.ed_untitled))
    }
    OcTextButtonEx(
        text = text,
        onClick = onClick,
        contentColor = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SpanStaleHint() {
    Text(
        tr(R.string.red_span_stale_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
    )
}

/** 选一个时间轴事件绑定到关系区间的一端；也可以选「不绑事件」。 */
@Composable
internal fun SpanEventPicker(
    events: List<TimelineEvent>,
    eras: List<Era>,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val sorted = remember(events, eras) { TimelineMath.sorted(eras, events) }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.red_span_event_pick)) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
            ) {
                item {
                    OcTextButtonEx(tr(R.string.red_span_event_none), onClick = { onPick(null) })
                }
                items(sorted, key = { it.id }) { event ->
                    val title = event.title.ifBlank { tr(R.string.art_moment_untitled) }
                    OcTextButtonEx(
                        text = com.whitemoon319.ocvault.ui.timeline.stampText(eras, event.stamp) + " · " + title,
                        onClick = { onPick(event.id) },
                    )
                }
            }
        },
        confirmButton = { TextButton(tr(R.string.label_close), onClick = onDismiss) },
    )

}
