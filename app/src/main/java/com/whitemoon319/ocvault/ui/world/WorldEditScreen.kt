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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.timeline.StampField
import com.whitemoon319.ocvault.ui.timeline.StampDialog
import com.whitemoon319.ocvault.ui.timeline.stampText
import com.whitemoon319.ocvault.data.model.TimelineMath
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.launch
import com.whitemoon319.ocvault.ui.profile.VersionHistoryDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldEditScreen(vm: VaultViewModel, id: String, onBack: () -> Unit, onOpenArticle: (String) -> Unit = {}) {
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
    /* 删掉当前这个时刻（只摘掉这个条目那一份覆盖）要确认一次 */
    var confirmClearMoment by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val versionList by vm.versionList.collectAsStateWithLifecycle()
    /* 「移到…」选择器开没开 */
    var picking by remember { mutableStateOf(false) }
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    /* 同级的世界条目：挑上级时要列出来 */
    val worlds by vm.worlds.collectAsStateWithLifecycle()

    LaunchedEffect(id) {
        val b = vm.loadWorld(id)
        base = b
        draft = b
        loaded = true
    }
    LaunchedEffect(atStamp) {
        val b = base ?: return@LaunchedEffect
        val st = atStamp ?: return@LaunchedEffect
        draft = TimelineMath.applyOverrides(
            b,
            TimelineMath.overridesAt(timeline.eras, timeline.events, st, id),
        )
    }

    /*
     * 保存草稿：基线写库，时间点写覆盖层。差异算的是「这一刻之前」，
     * 所以排除本刻事件 —— 否则自己跟自己比，永远是空。
     */
    fun persistDraft(d: WorldEntry) {
        val b = base
        val st = atStamp
        if (b == null || st == null) {
            vm.saveWorld(d)
            return
        }
        val tl = vm.timeline.value
        val k = TimelineMath.orderKey(tl.eras, st) ?: run {
            vm.saveWorld(d)
            return
        }
        val others = tl.events.filterNot { TimelineMath.orderKey(tl.eras, it.stamp) == k }
        val prev = TimelineMath.overridesAt(tl.eras, others, st, id)
        vm.setOverlayAt(id, st, TimelineMath.overlayDiff(b, prev, d))
    }
    val latestPersist by rememberUpdatedState<(WorldEntry) -> Unit> { d -> persistDraft(d) }

    LaunchedEffect(draft) {
        val d = draft
        if (!loaded || d == null) return@LaunchedEffect
        delay(500)
        persistDraft(d)
    }

    /*
     * 删除标记。删除确认后立刻 onBack()，onDispose 里那道「离开前保存」
     * 会把已打墓碑的记录再写一次 —— 写回 deleted=false 就复活了。
     * Repo 层已经拦了（write 拒绝写墓碑），这里是第二道，让它压根不发。
     */
    val deletedNow = remember { mutableStateOf(false) }

    DisposableEffect(id) {
        onDispose { if (!deletedNow.value) draft?.let { latestPersist(it) } }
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
                        Icon(Icons.Outlined.ArrowBack, contentDescription = tr(R.string.ed_back))
                    }
                },
                title = { Text(entry.title.ifBlank { tr(R.string.world_entry_new) }, style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            vm.loadVersions(id)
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = atStamp == null,
                            onClick = { atStamp = null },
                            label = { Text(tr(R.string.tl_at_base)) },
                        )
                        moments.forEach { ev ->
                            FilterChip(
                                selected = atStamp == ev.stamp,
                                onClick = {
                                    atStamp = if (atStamp == ev.stamp) null else ev.stamp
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
                        AssistChip(
                            onClick = { showMomentPicker = true },
                            label = { Text(tr(R.string.tl_add_moment)) },
                        )
                    }
                    if (atStamp != null) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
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
                            TextButton(onClick = { confirmClearMoment = true }) {
                                Text(
                                    tr(R.string.tl_clear_moment),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = entry.title,
                    onValueChange = { draft = entry.copy(title = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.world_entry_title)) },
                    placeholder = { Text(tr(R.string.world_entry_title_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
            }

            item {
                OutlinedTextField(
                    value = entry.category,
                    onValueChange = { draft = entry.copy(category = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.world_entry_kind)) },
                    placeholder = { Text(tr(R.string.world_entry_kind_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    tr(R.string.world_entry_kind_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WorldEntry.SUGGESTED) { word ->
                        AssistChip(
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
                        .clickable { picking = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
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
                Spacer(Modifier.height(6.dp))
                Text(
                    tr(R.string.world_parent_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                OutlinedTextField(
                    value = entry.content,
                    onValueChange = { draft = entry.copy(content = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr(R.string.world_entry_body)) },
                    placeholder = { Text(tr(R.string.world_entry_body_hint)) },
                    minLines = 6,
                    maxLines = 20,
                    shape = MaterialTheme.shapes.medium,
                )
            }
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
                            modifier = Modifier.padding(start = 72.dp, bottom = 8.dp),
                        )
                    }
                }
            }

            if (ocs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(tr(R.string.world_entry_links), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr(R.string.world_entry_links_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                item {
                    Column {
                        ocs.forEach { oc ->
                            val on = oc.id in entry.linkedOcIds
                            AssistChip(
                                onClick = {
                                    draft = entry.copy(
                                        linkedOcIds = if (on) entry.linkedOcIds - oc.id
                                        else entry.linkedOcIds + oc.id
                                    )
                                },
                                label = {
                                    Text(oc.name.ifBlank { tr(R.string.ed_untitled) } + if (on) " ✓" else "")
                                },
                                modifier = Modifier.padding(end = 8.dp, bottom = 4.dp),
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
                Spacer(Modifier.height(16.dp))
                Text(
                    tr(R.string.world_articles),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                if (related.isEmpty()) {
                    Text(
                        tr(R.string.world_articles_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column {
                        related.forEach { a ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArticle(a.id) }
                                    .padding(vertical = 6.dp),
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
                Spacer(Modifier.height(24.dp))
                Text(
                    tr(R.string.world_autosave_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showMomentPicker) {
        StampDialog(
            initial = null,
            eras = timeline.eras,
            suggestions = TimelineMath.sorted(timeline.eras, timeline.events),
            onDismiss = { showMomentPicker = false },
            onConfirm = { st ->
                showMomentPicker = false
                vm.ensureMoment(st)
                atStamp = st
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
            AlertDialog(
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
                    TextButton(onClick = {
                        confirmClearMoment = false
                        vm.clearMoment(id, momentToClear)
                        atStamp = null
                    }) {
                        Text(
                            tr(R.string.tl_clear_moment_ok),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClearMoment = false }) {
                        Text(tr(R.string.ed_nevermind))
                    }
                },
            )
        }
    }

    if (showHistory) {
        VersionHistoryDialog(
            versions = versionList,
            currentPayload = currentPayload,
            loadPayload = { seq -> vm.payloadAt(id, seq) },
            onRestore = { seq ->
                vm.restoreVersion(id, seq)
                scope.launch {
                    vm.reloadWorld(id)?.let {
                        base = it
                        draft = it
                    }
                    currentPayload = vm.currentPayload(id).orEmpty()
                }
            },
            onDismiss = { showHistory = false },
        )
    }

    if (confirmDelete) {
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr(R.string.world_delete_title, entry.title.ifBlank { tr(R.string.ed_untitled) })) },
                text = { Text(tr(R.string.world_delete_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        deletedNow.value = true
                        /*
                         * 级联：它下面的子条目也一起打墓碑，否则会留下指向
                         * 已删节点的孤儿。删完才 onBack —— 列表不会闪，
                         * 也不会和 onDispose 保存抢同一个 id。
                         */
                        vm.deleteWorldCascade(entry.id) { onBack() }
                    }) { Text(tr(R.string.ed_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text(tr(R.string.ed_nevermind)) }
                },
            )
        }
    }

    if (picking) {
        WorldMoveDialog(
            entry = entry,
            all = worlds,
            onDismiss = { picking = false },
            onPick = { parentId ->
                picking = false
                draft = entry.copy(parentId = parentId)
            },
        )
    }
}