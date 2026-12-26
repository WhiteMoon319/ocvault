package com.whitemoon319.ocvault.ui.world

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcAssistChip
import com.whitemoon319.ocvault.ui.design.OcFilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.Actions
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.WorldEntry
import com.whitemoon319.ocvault.data.model.Article
import com.whitemoon319.ocvault.data.model.Stamp
import com.whitemoon319.ocvault.ui.VaultViewModel
import kotlinx.coroutines.delay
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.CountryDialog
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.data.model.TimelineMath
import com.whitemoon319.ocvault.data.model.chronological
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.whitemoon319.ocvault.data.model.WorldTree
import com.whitemoon319.ocvault.data.model.describedText
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.profile.VersionHistoryDialog

private val worldHistoryJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

@Composable
internal fun WorldEntryActions(
    isRoot: Boolean,
    hubEnabled: Boolean,
    onReigns: (() -> Unit)?,
    onHub: () -> Unit,
) {
    Actions {
        if (onReigns != null) TextButton(tr(R.string.reign_title), onReigns)
        val hub = tr(R.string.hub_open)
        val label = if (isRoot) hub else "$hub · ${tr(R.string.hub_links)}"
        TextButton(label, onHub, enabled = hubEnabled)
    }
}

@Composable
fun WorldEditScreen(vm: VaultViewModel, id: String, onBack: () -> Unit, onOpenArticle: (String) -> Unit = {}, onHub: (String, String) -> Unit = { _, _ -> }) {
    /* 建立 / 灭亡、国祚都按当前企划的纪元表换算 */
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    /* 反查用：哪些文章把这个条目挂进了 linkedWorldIds */
    val articles by vm.articles.collectAsStateWithLifecycle()
    var draft by remember(id) { mutableStateOf<WorldEntry?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    /* 历史版本（备份）。世界条目的每次保存本来就在记版本，这里只是露出入口 */
    var showHistory by remember { mutableStateOf(false) }
    var currentPayload by remember(id) { mutableStateOf("") }

    /*
     * 时间点模式，和角色页同一套。
     * `atStamp == null` = 基线；否则显示「那一刻的它」，改动只写覆盖层。
     */
    var base by remember(id) { mutableStateOf<WorldEntry?>(null) }
    var atStamp by remember(id) { mutableStateOf<Stamp?>(null) }
    var showMomentPicker by remember { mutableStateOf(false) }
    var showReigns by rememberSaveable(id) { mutableStateOf(false) }
    /* 删掉当前这个时刻（只摘掉这个条目那一份覆盖）要确认一次 */
    var confirmClearMoment by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var versionList by remember(id) {
        mutableStateOf(emptyList<com.whitemoon319.ocvault.data.repo.VersionHistory.VersionInfo>())
    }
    /* 「移到…」选择器开没开 */
    var picking by remember { mutableStateOf(false) }
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    /* 同级的世界条目：挑上级时要列出来 */
    val worlds by vm.worlds.collectAsStateWithLifecycle()

    val notes by vm.worldNotes.collectAsStateWithLifecycle()
    val files by vm.worldFiles.files.collectAsStateWithLifecycle(emptyList())
    val root = remember(worlds, id) { WorldTree(worlds).rootById[id] }
    val templates = remember(notes, root) { notes.filter { it.rootId == root &&
        it.kind == com.whitemoon319.ocvault.data.model.NoteKind.Template } }

    var momentTimeline by remember(id) { mutableStateOf(vm.timeline.value) }
    var recovered by remember(id) { mutableStateOf(vm.retainedWorld(id)) }
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val changed = tr(R.string.world_changed)
    fun retain(value: WorldEntry, moment: Stamp?) {
        val unsaved = VaultViewModel.WorldDraft(value, moment)
        vm.retainWorld(unsaved)
        recovered = unsaved
    }

    var submitted by remember(id) { mutableStateOf<WorldEntry?>(null) }

    fun resetBaseline(value: WorldEntry?) {
        atStamp = null
        base = value
        submitted = value
        draft = value
    }

    LaunchedEffect(id) {
        resetBaseline(vm.loadWorld(id))
        loaded = true
    }

    fun persistDraft(d: WorldEntry) {
        if (d == submitted) return
        val b = base ?: return
        val st = atStamp
        if (st == null) {
            if (b.founded != d.founded || b.ended != d.ended) {
                val calendar = com.whitemoon319.ocvault.data.roleplay.SliceClock(timeline.eras,
                    com.whitemoon319.ocvault.data.roleplay.SliceAnchor(Stamp(year=1)))
                if (!calendar.valid(d.founded,d.ended)) return retain(d,null)
            }
            base = d
            vm.editWorld(b, d) { ok -> if (!ok) retain(d, null) }
        } else {
            val tl = momentTimeline
            val k = TimelineMath.orderKey(tl.eras, st) ?: return retain(d, st)
            val others = tl.chronological().filterNot { TimelineMath.orderKey(tl.eras, it.stamp) == k }
            val prev = TimelineMath.overridesAt(tl.eras, others, st, id, chronological = true)
            vm.timelineEditor.editWorldMoment(b, tl, st, TimelineMath.overlayDiff(b, prev, d)) { retain(d, st) }
            momentTimeline = vm.timeline.value
        }
        submitted = d
    }

    // Save against the old stamp before projecting the next one.
    fun selectMoment(next: Stamp?, discard: Boolean = false) {
        if (!discard) draft?.let { persistDraft(it) }
        val b = base ?: return
        val tl = vm.timeline.value
        val projected = if (next == null) b else TimelineMath.applyOverrides(
            b, TimelineMath.overridesAt(tl.eras, tl.chronological(), next, id, chronological = true),
        )
        momentTimeline = tl
        atStamp = next
        submitted = projected
        draft = projected
    }

    val latestPersist by rememberUpdatedState<(WorldEntry) -> Unit> { d -> persistDraft(d) }

    LaunchedEffect(draft, atStamp) {
        val d = draft
        if (!loaded || d == null || d == submitted) return@LaunchedEffect
        delay(500)
        if (draft == d) persistDraft(d)
    }

    /*
     * 删除标记。删除确认后立刻 onBack()，onDispose 里那道「离开前保存」
     * 会把已打墓碑的记录再写一次 —— 写回 deleted=false 就复活了。
     * Repo 层已经拦了（write 拒绝写墓碑），这里是第二道，让它压根不发。
     */
    val deletedNow = remember { mutableStateOf(false) }

    com.whitemoon319.ocvault.ui.SaveOnExit(id) {
        if (!deletedNow.value) draft?.let { latestPersist(it) }
    }

    recovered?.let { pending ->
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { recovered = null },
                title = { Text(changed) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(tr(R.string.world_draft_retained))
                        pending.at?.let { Text(stampText(timeline.eras, it)) }
                        SelectionContainer {
                            Text(listOf(pending.entry.title, pending.entry.category, pending.entry.describedText())
                                .joinToString("\n"))
                        }
                    }
                },
                confirmButton = {
                    TextButton(tr(R.string.world_reload), onClick = {
                        scope.launch {
                            resetBaseline(vm.reloadWorld(id))
                            vm.forgetWorld(id)
                            recovered = null
                        }
                    })
                },
                dismissButton = { TextButton(tr(R.string.label_cancel), onClick = { recovered = null }) },
            )
        }
    }

    val entry = draft
    if (entry == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (loaded) tr(R.string.ed_gone) else tr(R.string.ed_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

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
                title = entry.title.ifBlank { tr(R.string.world_entry_new) },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            versionList = vm.loadVersions(id)
                            currentPayload = vm.currentPayload(id).orEmpty()
                            showHistory = true
                        }
                    }) {
                        Icon(Icons.Outlined.History, contentDescription = tr(R.string.label_history))
                    }
                    IconButton(onClick = { confirmDelete = true }) {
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
                start = Spacing.listHorizontal, end = Spacing.listHorizontal, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            /*
             * 时间点选择器。和角色页一致：基线 + 这个条目出现过的每个时刻 + 新增。
             */
            item {
                val moments = TimelineMath.momentsOf(timeline.eras, timeline.events, id)
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OcFilterChip(
                            selected = atStamp == null,
                            onClick = { selectMoment(null) },
                            label = { Text(tr(R.string.tl_at_base)) },
                        )
                        atStamp?.takeIf { st -> moments.none { it.stamp == st } }?.let { st ->
                            OcFilterChip(true, { selectMoment(null) }, { Text(stampText(timeline.eras, st)) })
                        }
                        moments.forEach { ev ->
                            OcFilterChip(
                                selected = atStamp == ev.stamp,
                                onClick = {
                                    selectMoment(if (atStamp == ev.stamp) null else ev.stamp)
                                },
                                label = {
                                    val shown = if (ev.title.isBlank()) {
                                        stampText(timeline.eras, ev.stamp)
                                    } else {
                                        ev.title
                                    }
                                    Text(shown)
                                },
                            )
                        }
                        OcAssistChip(
                            onClick = { showMomentPicker = true },
                            label = { Text(tr(R.string.tl_add_moment)) },
                        )
                    }
                    if (atStamp != null) {
                        Spacer(Modifier.height(Spacing.xs))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tr(R.string.tl_at_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            /*
                             * 删除入口必须显眼。
                             *
                             * 「新增时间点」是个按钮，一眼看得见；而建错了想删的时候
                             * 原来无处可点 —— 只能让它一直挂在时间轴上。加和删要一样
                             * 容易找。
                             */
                            OcTextButtonEx(tr(R.string.tl_clear_moment), onClick = { confirmClearMoment = true }, contentColor = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            item {
                /*
                 * miuix 的 TextField 没有 placeholder 参数：空态文案走 label，
                 * 由 useLabelAsPlaceholder 决定是否在空态显示为占位符。
                 * 这跟 M3 的「浮动 label + 独立 placeholder」是两套不同的做法。
                 */
                TextField(
                    value = entry.title,
                    onValueChange = { draft = entry.copy(title = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.world_entry_title),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
            }

            if (root != null) item {
                WorldEntryActions(
                    isRoot = id == root,
                    // Wait for moves to reach the tree before routing to the owning world.
                    hubEnabled = worlds.firstOrNull { it.id == id }?.parentId == entry.parentId,
                    onReigns = if (atStamp == null) ({ showReigns = true }) else null,
                    onHub = { persistDraft(entry); onHub(root, id) },
                )
            }
            item {
                TextField(
                    value = entry.category,
                    onValueChange = { draft = entry.copy(category = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(R.string.world_entry_kind),
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    tr(R.string.world_entry_kind_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.tight))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(WorldEntry.SUGGESTED) { word ->
                        OcAssistChip(
                            onClick = { draft = entry.copy(category = word) },
                            label = { Text(word) },
                        )
                    }
                }
            }

            item {
                /*
                 * 所属上级。
                 *
                 * 加条目最常见的失误是「建完才发现它没挂在那一项下面」——
                 * 从顶层的那个按钮新建、或者先随手建一堆再整理，都会留下
                 * 这种平铺的孤儿。原来的出口只有「删了重建」，而重建会丢掉
                 * 内容和已关联的角色。
                 */
                if (atStamp != null) Text(tr(R.string.world_moment_read_only), style = MaterialTheme.typography.bodySmall)
                val parentTitle = entry.parentId?.let { pid ->
                    worlds.firstOrNull { it.id == pid }
                        ?.title?.ifBlank { tr(R.string.ed_untitled) }
                        ?: tr(R.string.ed_untitled)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .clickable(enabled = atStamp == null) { picking = true }
                        .padding(horizontal = 14.dp, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr(R.string.world_parent),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            parentTitle ?: tr(R.string.world_parent_none),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                    )
                }
                Spacer(Modifier.height(Spacing.tight))
                Text(
                    tr(R.string.world_parent_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                TextField(
                    value = entry.content,
                    onValueChange = { draft = entry.copy(content = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = tr(if (entry.sections.isEmpty()) R.string.world_entry_body else R.string.section_intro),
                    useLabelAsPlaceholder = true,
                    minLines = if (entry.sections.isEmpty()) 6 else 3,
                    maxLines = 20,
                )
            }
            if (atStamp == null) item {
                var rawTags by remember(id) { mutableStateOf(entry.tags.joinToString("、")) }
                LaunchedEffect(entry.tags) {
                    if (rawTags.split('、', ',', '，').map(String::trim).filter(String::isNotBlank).distinct() != entry.tags)
                        rawTags = entry.tags.joinToString("、")
                }
                TextField(rawTags, { value ->
                    rawTags = value
                    val tags = value.split('、', ',', '，').map(String::trim).filter(String::isNotBlank).distinct()
                    if (tags != entry.tags) draft = entry.copy(tags = tags)
                }, Modifier.fillMaxWidth(), label = tr(R.string.hub_tags), singleLine = true)
            }
            worldSections(entry, atStamp == null, timeline, vm, root, templates) { draft = it }
            item {
                /*
                 * 建立 / 灭亡。两个都填 → 国祚；只填建立 → 不算（没有「现在」这个
                 * 参照点，硬算成「至今 N 年」要么用系统时间、要么用时间轴最后一个
                 * 时间点，两种都对用户没有意义，所以干脆不显示）。
                 */
                val span = entry.founded?.let { f ->
                    entry.ended?.let { e -> TimelineMath.yearsBetween(timeline.eras, f, e) }
                }
                Column(Modifier.fillMaxWidth()) {
                    StampField(
                        label = tr(R.string.wd_founded),
                        stamp = entry.founded,
                        eras = timeline.eras,
                        enabled = atStamp == null,
                        onPick = { draft = entry.copy(founded = it) },
                    )
                    StampField(
                        label = tr(R.string.wd_ended),
                        stamp = entry.ended,
                        eras = timeline.eras,
                        enabled = atStamp == null,
                        onPick = { draft = entry.copy(ended = it) },
                    )
                    if (span != null && span > 0) {
                        Text(
                            tr(R.string.tl_span, span),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 72.dp, bottom = Spacing.sm),
                        )
                    }
                }
            }

            if (ocs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(tr(R.string.world_entry_links), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        tr(R.string.world_entry_links_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Spacing.sm))
                }
                item {
                    Actions {
                        ocs.forEach { oc ->
                            val on = oc.id in entry.linkedOcIds
                            OcAssistChip(
                                enabled = atStamp == null,
                                onClick = {
                                    draft = entry.copy(
                                        linkedOcIds = if (on) entry.linkedOcIds - oc.id
                                        else entry.linkedOcIds + oc.id
                                    )
                                },
                                label = {
                                    Text(oc.name.ifBlank { tr(R.string.ed_untitled) } + if (on) " ✓" else "")
                                },
                            )
                        }
                    }
                }
            }

            item {
                /*
                 * 反查：哪些文章把这个世界挂进了 linkedWorldIds。
                 *
                 * 和角色页的「他被写进哪几篇文章」同一个道理 —— 关联是双向的，
                 * 只在文章那边能看等于只能单向找。
                 */
                val related = articles.filter { entry.id in it.linkedWorldIds }
                Spacer(Modifier.height(Spacing.lg))
                Text(
                    tr(R.string.world_articles),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(Spacing.tight))
                if (related.isEmpty()) {
                    Text(
                        tr(R.string.world_articles_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        related.forEach { a ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArticle(a.id) }
                                    .padding(vertical = Spacing.tight),
                            ) {
                                Text(
                                    a.title.ifBlank { tr(R.string.art_untitled) },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    tr(R.string.art_words_n, a.wordCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(Spacing.xxl))
                Text(
                    tr(R.string.world_autosave_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showReigns && atStamp == null && root != null) {
        CountryDialog(vm, entry, dismiss = { showReigns = false })
    }
    if (showMomentPicker) {
        StampDialog(
            initial = null,
            eras = timeline.eras,
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showMomentPicker = false },
            onConfirm = { st ->
                showMomentPicker = false
                selectMoment(st)
            },
        )
    }

    /*
     * 删掉当前时刻。
     *
     * 只摘掉**这个条目**那一份覆盖，不删整条事件 —— 同一个时刻可能还挂着别的
     * 世界条目和角色，那些不在这一屏上，误删了也看不见。
     */
    val momentToClear = atStamp
    if (confirmClearMoment && momentToClear != null) {
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { confirmClearMoment = false },
                title = {
                    Text(
                        tr(
                            R.string.tl_clear_moment_title,
                            stampText(timeline.eras, momentToClear),
                        ),
                    )
                },
                text = { Text(tr(R.string.tl_clear_moment_body)) },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.tl_clear_moment_ok), onClick = {
                        confirmClearMoment = false
                        base?.let { b ->
                            vm.timelineEditor.editWorldMoment(b, momentTimeline, momentToClear, emptyMap()) {
                                android.widget.Toast.makeText(context, changed, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                        selectMoment(null, discard = true)
                    }, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = {
                    TextButton(tr(R.string.ed_nevermind), onClick = { confirmClearMoment = false })
                },
            )
        }
    }

    if (showHistory) {
        VersionHistoryDialog(
            versions = versionList,
            currentPayload = currentPayload,
            loadPayload = { seq -> vm.payloadAt(id, seq) },
            previewNotice = { raw ->
                val previous = remember(raw) {
                    runCatching {
                        worldHistoryJson.decodeFromString(WorldEntry.serializer(), raw)
                    }.getOrNull()
                }
                if (previous != null && previous.parentId != entry.parentId) {
                    val tree = remember(worlds) { WorldTree(worlds) }
                    val parent = previous.parentId
                    val label = if (parent == null) tr(R.string.world_parent_top)
                        else worlds.firstOrNull { it.id == parent }?.title ?: tr(R.string.hub_missing)
                    Text(tr(R.string.hub_impact, label, tree.descendants(listOf(id)).size),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            onRestore = restore@{ seq ->
                if (draft != submitted) return@restore false
                if (!vm.restoreWorldVersion(id, seq, currentPayload)) return@restore false
                val restored = vm.reloadWorld(id) ?: return@restore false
                resetBaseline(restored)
                versionList = vm.loadVersions(id)
                currentPayload = vm.currentPayload(id).orEmpty()
                true
            },
            onDismiss = { showHistory = false },
        )
    }

    if (confirmDelete) {
        val ids = remember(worlds, id) { WorldTree(worlds).descendants(listOf(id)) }
        val articleCount = articles.count { a -> a.linkedWorldIds.any { it in ids } }
        val eventCount = timeline.events.count { ev -> ev.overrides.keys.any { it in ids } }
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr(R.string.world_delete_title, entry.title.ifBlank { tr(R.string.ed_untitled) })) },
                text = {
                    Column {
                        Text(tr(R.string.world_delete_body))
                        Text(tr(R.string.world_delete_impact, ids.size, articleCount, eventCount))
                        Text(tr(R.string.hub_retain, notes.count { it.ownerId in ids || it.targetId in ids },
                            files.count { it.ownerId in ids }))
                        val count = notes.count { it.ownerId in ids || it.targetId in ids }
                        if (count > 0) Text(tr(R.string.hub_delete_impact, count))
                    }
                },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.ed_delete), onClick = {
                        confirmDelete = false
                        deletedNow.value = true
                        /*
                         * 级联：它下面的子条目也一起打墓碑，否则会留下指向
                         * 已删节点的孤儿。删完才 onBack —— 列表不会闪，
                         * 也不会和 onDispose 保存抢同一个 id。
                         */
                        vm.deleteWorldCascade(entry.id, ids) { ok ->
                            if (ok) onBack() else {
                                deletedNow.value = false
                                android.widget.Toast.makeText(context, changed, android.widget.Toast.LENGTH_LONG).show()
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

    val moveBlocked = tr(R.string.hub_move_blocked)
    if (picking) {
        WorldMoveDialog(
            entry = entry,
            all = worlds,
            onDismiss = { picking = false },
            onPick = { parentId ->
                picking = false
                val tree = WorldTree(worlds)
                if (tree.leavesRoot(id, parentId) && tree.hasLinkedMaterial(id, notes, files)) {
                    android.widget.Toast.makeText(context, moveBlocked, android.widget.Toast.LENGTH_LONG).show()
                } else draft = entry.copy(parentId = parentId)
            },
        )
    }
}
