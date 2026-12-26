package com.whitemoon319.ocvault.ui.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.data.model.*
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.design.*
import com.whitemoon319.ocvault.ui.roleplay.guardedExit
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import java.time.LocalDate

@Composable
fun ArticleScreen(vm: VaultViewModel, onOpen: (String) -> Unit, onWork: (String, String?) -> Unit) {
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val pid by vm.currentProjectId.collectAsStateWithLifecycle()
    val project = current?.takeIf { it.id == pid } ?: return
    val all by vm.articles.collectAsStateWithLifecycle()
    val articles = remember(all, pid) { all.filter { it.projectId == pid } }
    key(pid) { WorkShelf(vm, project, articles, onSelect = { onWork(pid, it) }, onOpen = onOpen) }
}

@Composable
internal fun WorkScreen(
    vm: VaultViewModel, pid: String, workId: String?, onOpen: (String) -> Unit,
    onOc: (String) -> Unit, onTrash: () -> Unit, onBack: () -> Unit,
) {
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val active by vm.currentProjectId.collectAsStateWithLifecycle()
    LaunchedEffect(active) { if (active.isNotBlank() && active != pid) onBack() }
    val project = current?.takeIf { it.id == pid && active == pid } ?: return
    val all by vm.articles.collectAsStateWithLifecycle()
    val work = project.work(workId)
    val articles = remember(all, pid, workId) { all.filter { it.projectId == pid && it.workId == workId } }
    val volumes = remember(project, articles) { project.directory(workId, articles) }
    val manuscript = remember(articles, volumes) { articles.inManuscriptOrder(volumes) }
    val ocs by vm.ocs.collectAsStateWithLifecycle()
    val people = remember(ocs, pid) { ocs.filter { it.projectId == pid }.sortedBy { it.name } }
    val names = people.ocOptions().toMap()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    if (timeline.projectId != pid) return
    val links = remember(timeline) { ChapterTimeline(timeline) }
    val sources = remember(work, manuscript, timeline) { WorkSources(work, manuscript, timeline, workId) }
    var page by rememberSaveable { mutableStateOf(WorkTab.Chapters) }
    val tab = if (work == null && (page == WorkTab.Clues || workId != null)) WorkTab.Chapters else page
    val dialogs = writingDialogs(pid)
    val clueEditor = work?.let { writingDialogs(it.id) }
    var editWork by dialogs.details
    var seed by dialogs.seed
    var editing by dialogs.editing
    var newVolume by rememberSaveable { mutableStateOf(false) }
    var showVolumes by rememberSaveable { mutableStateOf(false) }
    var checking by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<ExportSelection?>(null) }
    var outlineChapter by dialogs.outlineChapter
    var adding by remember { mutableStateOf(false) }
    var reverse by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var actor by rememberSaveable { mutableStateOf<String?>(null) }
    val activeOc = actor?.takeIf { tab == WorkTab.Cast && it in sources.ocIds }
    val shown = remember(manuscript, query, cat, tag, names, links) {
        manuscript.filter { a ->
            (cat == null || a.category.trim() == cat) && (tag == null || tag in a.allTags) &&
                (query.isBlank() || a.matchesChapter(query.trim(), names, links))
        }
    }
    val exportList = when {
        tab == WorkTab.Chapters && searching -> shown
        activeOc != null -> manuscript.filter { activeOc in it.linkedOcIds }
        else -> manuscript
    }
    val missing = workId != null && work == null
    val write: (String) -> Unit = { volume ->
        seed = Article(projectId = pid, workId = workId, book = volume)
    }
    val failed = saveFailure()
    var saving by dialogs.saving
    val update: WorkUpdate = { expected, saved, edit ->
        if (!saving) {
            saving = true
            vm.editWork(pid, expected, edit) { ok ->
                saving = false
                if (ok) saved() else failed()
            }
        }
    }
    val holder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        WorkHeader(
            title = work?.title ?: tr(if (workId == null) R.string.chapter_independent else R.string.chapter_missing_work),
            words = remember(articles) { articles.sumOf { it.wordCount } },
            hasWork = work != null, missing = missing, tab = tab, select = { page = it }, onBack = onBack,
            add = { if (tab == WorkTab.Chapters) write("") else adding = true },
            search = { page = WorkTab.Chapters; searching = true }, manage = { showVolumes = true },
            details = { editWork = work }, filtered = exportList.size != articles.size,
            export = if (exportList.isEmpty()) null else { { selection = ExportSelection(activeOc, exportList, manuscript) } },
            trash = onTrash, reverse = reverse, reverseOrder = { reverse = !reverse }, proof = { checking = true },
        )
        if (missing) WorkCaption(tr(R.string.chapter_missing_work))
        holder.SaveableStateProvider(tab.name) {
            when (tab) {
                WorkTab.Chapters -> {
                    if (searching) ChapterSearch(articles, query, cat, tag, { q, c, t ->
                        query = q; cat = c; tag = t
                    }) { searching = false; query = ""; cat = null; tag = null }
                    WorkChapters(shown, volumes, names, timeline, links, reverse, searching, !missing, write,
                        { newVolume = true }, onOpen, { editing = it }) { expected, ids ->
                        vm.reorderArticles(expected, ids, failed)
                    }
                }
                WorkTab.Outline -> WorkOutlines(work, manuscript, people, timeline, adding, { adding = false },
                    update, { outlineChapter = it to false }, { outlineChapter = Article(projectId = pid, workId = work?.id) to true }, onOpen)
                WorkTab.Cast, WorkTab.Plot -> WorkConnections(vm, tab == WorkTab.Plot, work, manuscript,
                    people, timeline, sources, activeOc, { actor = it }, adding, { adding = false },
                    update, onOpen, onOc, { seed = it }, { editing = it })
                WorkTab.Clues -> if (work != null) WorkClues(work, manuscript, adding, { adding = false }, saving, update, onOpen)
            }
        }
    }

    if (checking && !missing) ManuscriptDialog(vm, work, manuscript, timeline, names, { checking = false }, onOpen) { clue ->
        if (work != null) {
            page = WorkTab.Clues
            clueEditor?.clue?.value = work to clue
        }
    }
    seed?.let { NewChapterDialog(vm, it, { seed = null }, onOpen) }
    editWork?.let { original ->
        WorkDialog(project, original, { editWork = null }, saving) { next ->
            update(original, { editWork = null }) { it.copy(title = next.title, synopsis = next.synopsis) }
        }
    }
    editing?.let { original ->
        ChapterDialog(original, project, all, timeline, people, false, { editing = null }) { next ->
            if (!saving) {
                saving = true
                vm.updateChapter(original, next) { ok ->
                    saving = false
                    if (ok) {
                        dialogs.form.value = null
                        editing = null
                    } else failed()
                }
            }
        }
    }
    outlineChapter?.let { (chapter, creating) ->
        ChapterOutlineEditor(chapter, creating, { outlineChapter = null }, saving) { next ->
            if (!saving) {
                saving = true
                val done: (Boolean) -> Unit = { ok ->
                    saving = false
                    if (ok) outlineChapter = null else failed()
                }
                if (creating) vm.createArticle(next, done) else vm.updateChapter(chapter, next, done)
            }
        }
    }
    if (newVolume) {
        var name by rememberSaveable { mutableStateOf("") }
        val exit = guardedExit(name.isNotEmpty(), saving) { newVolume = false }
        OcDialog(onDismissRequest = exit, title = { Text(tr(R.string.work_new_volume)) },
            text = { TextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !saving, label = tr(R.string.vol_new), singleLine = true) },
            confirmButton = { TextButton(tr(R.string.vol_add), enabled = !saving && !missing && name.isNotBlank() && volumes.none { it.name == name.trim() },
                onClick = {
                    saving = true
                    vm.saveVolumes(project, workId, volumes + Volume(name.trim()), { saving = false; failed() }) {
                        saving = false
                        newVolume = false
                    }
                }) },
            dismissButton = { TextButton(tr(R.string.cancel), onClick = exit) })
    }
    if (showVolumes) {
        /*
         * 篇数按卷名现算。卷表里可能有还没放文章的卷（先建卷再写），
         * 也可能有文章挂在没登记的卷上 —— 删除时核对确认框打开时的章节集合。
         */
        val members = remember(articles) {
            articles.groupBy { it.book.trim() }.mapValues { (_, chapters) -> chapters.map { it.id }.toSet() }
        }
        var removing by dialogs.removingVolume
        fun changeVolume(from: String, to: String, expected: Set<String>) {
            if (saving) return
            saving = true
            vm.renameVolume(project.id, workId, from, to, expected) { ok ->
                saving = false
                removing = null
                if (!ok) failed()
            }
        }
        VolumeDialog(
            volumes = volumes,
            members = members,
            removing = removing,
            confirmRemoval = { removing = it },
            onRename = { from, to -> changeVolume(from, to, members[from].orEmpty()) },
            onMove = { from, to ->
                val list = volumes.toMutableList()
                if (!saving && from in list.indices && to in list.indices) {
                    saving = true
                    list.add(to, list.removeAt(from))
                    vm.saveVolumes(project, workId, list, { saving = false; failed() }) { saving = false }
                }
            },
            onRemove = { (name, ids) -> changeVolume(name, "", ids) },
            saving = saving,
            onAdd = { name, done ->
                saving = true
                vm.saveVolumes(project, workId, volumes + Volume(name.trim()), { saving = false; failed() }) {
                    saving = false
                    done()
                }
            },
            onDismiss = { if (!saving) showVolumes = false },
        )
    }

    val send = articleExporter(vm.articleExport, safeName(work?.title.orEmpty(), "尺素寸心-文章合集") + "-${System.currentTimeMillis()}",
        selection?.selected.orEmpty())
    selection?.let { original ->
        val changed = !original.matches(activeOc, exportList, manuscript)
        if (changed) OpaqueTheme {
            OcDialog(onDismissRequest = { selection = null }, text = { Text(tr(R.string.export_changed)) },
                confirmButton = { TextButton(tr(R.string.label_close), onClick = { selection = null }) })
        } else ExportPreview(original, { selection = it }, { selection = null }, vm.articleExport.busy, send)
    }
}

/**
 * 选导出格式。
 *
 * ── 为什么是三个而不是一个 ──────────────────────────────────
 *
 * md 只对「发到自己的博客/GitHub」有用。作者的日常是发给朋友看、贴进投稿
 * 系统、丢进群里 —— 那些场合要 txt 或 docx。之前只有 md 一个出口，等于
 * 成品出不去。
 */
@Composable
internal fun ExportDialog(
    scopeLabel: String? = null,
    busy: Boolean,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) = OpaqueTheme {
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.exp_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (scopeLabel != null) Text(scopeLabel, style = MaterialTheme.typography.bodySmall)
                if (busy) Text(tr(R.string.export_previous))
                listOf(
                    Triple("txt", R.string.exp_txt, R.string.exp_txt_hint),
                    Triple("docx", R.string.exp_docx, R.string.exp_docx_hint),
                    Triple("md", R.string.exp_md, R.string.exp_md_hint),
                ).forEach { (kind, label, hint) ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { onPick(kind) }
                            .padding(vertical = Spacing.snug),
                    ) {
                        Text(tr(label), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            tr(hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.cancel), onClick = onDismiss)
        },
    )
}

/**
 * 卷管理：改名、排序、删除、新建。
 *
 * ── 为什么改名要点「确定」而不是边打边改 ────────────────────
 *
 * 改名是一次批量操作：这一卷下的每一篇文章都要重写 `book` 并进同步队列。
 * 边打边改的话，「第十二卷」打到「第十」的那一刻就已经批量改过一次 ——
 * 中间每个前缀都是一次全量写库加一次推送。
 *
 * ── 为什么删除要单独确认 ────────────────────────────────────
 *
 * 卷里的文章不会跟着删，只是变成「未归类」。但用户点删除时想的是「这个
 * 分组不要了」，不一定想到「那 8 篇文章会散到未归类里」。所以把篇数写在
 * 确认框里。
 */
@Composable
private fun VolumeDialog(
    volumes: List<Volume>,
    members: Map<String, Set<String>>,
    removing: Pair<String, Set<String>>?,
    confirmRemoval: (Pair<String, Set<String>>?) -> Unit,
    onRename: (String, String) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Pair<String, Set<String>>) -> Unit,
    saving: Boolean,
    onAdd: (String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }

    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.vol_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (volumes.isEmpty()) {
                    Text(
                        tr(R.string.vol_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        itemsIndexed(volumes, key = { _, v -> v.name }) { i, v ->
                            VolumeRow(
                                name = v.name,
                                count = members[v.name].orEmpty().size,
                                saving = saving,
                                first = i == 0,
                                last = i == volumes.lastIndex,
                                onRename = { to -> onRename(v.name, to) },
                                canRename = { candidate -> volumes.none { it.name == candidate } },
                                onMove = { delta -> onMove(i, i + delta) },
                                onRemove = { confirmRemoval(v.name to members[v.name].orEmpty()) },
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = newName, enabled = !saving,
                        onValueChange = { newName = it },
                        label = tr(R.string.vol_new),

                        useLabelAsPlaceholder = true,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(tr(R.string.vol_add), onClick = {
                            onAdd(newName) { newName = "" }
                        },
                        enabled = !saving && newName.isNotBlank() && volumes.none { it.name == newName.trim() },)
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = onDismiss)
        },
    )

    if (removing != null) {
        OcDialog(
            onDismissRequest = { if (!saving) confirmRemoval(null) },
            title = { Text(tr(R.string.vol_delete)) },
            text = { Text(tr(R.string.vol_delete_confirm, removing.first, removing.second.size)) },
            confirmButton = {
                OcTextButtonEx(tr(R.string.vol_delete), enabled = !saving, onClick = {
                    onRemove(removing)
                }, contentColor = MaterialTheme.colorScheme.error)
            },
            dismissButton = {
                TextButton(tr(R.string.cancel), enabled = !saving, onClick = { confirmRemoval(null) })
            },
        )
    }
}

@Composable
private fun VolumeRow(
    name: String,
    count: Int,
    saving: Boolean,
    first: Boolean,
    last: Boolean,
    onRename: (String) -> Unit,
    canRename: (String) -> Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var draft by rememberSaveable(name) { mutableStateOf(name) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = draft, enabled = !saving,
                onValueChange = { draft = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            /* 只有真的改了才出现「改」，否则每行常驻一个按钮，看着像操作栏 */
            if (draft.trim() != name && draft.isNotBlank()) {
                TextButton(tr(R.string.vol_rename), onClick = { onRename(draft.trim()) },
                    enabled = !saving && canRename(draft.trim()))
            }
        }
        Actions {
            Text(
                tr(R.string.vol_count, count),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(vertical = Spacing.md),
            )
            IconButton({ onMove(-1) }, enabled = !saving && !first) {
                Icon(Icons.Outlined.KeyboardArrowUp, tr(R.string.ed_move_up))
            }
            IconButton({ onMove(1) }, enabled = !saving && !last) {
                Icon(Icons.Outlined.KeyboardArrowDown, tr(R.string.ed_move_down))
            }
            OcTextButtonEx(tr(R.string.vol_delete), enabled = !saving, onClick = onRemove, contentColor = MaterialTheme.colorScheme.error)
        }
    }
}

/* ------------------------- 写作统计 ------------------------- */

/**
 * 今日字数 + 连续天数 + 近七日。
 *
 * ── 为什么放在文章列表顶上 ──────────────────────────────────
 *
 * 写作软件里这一行是「每天都想打开」的全部理由：数字涨了，人就想再涨一点。
 * 放进设置页等于让它再也被人看见。
 */
@Composable
internal fun WritingSummary(logs: List<WritingLog>, onClick: () -> Unit) {
    val byDay = logs.associate { it.day to it.words }
    val today = LocalDate.now()
    val streak = streakOf(byDay, today)
    val parts = buildList {
        add(tr(R.string.stat_today, byDay[today.toString()] ?: 0))
        if (streak > 0) add(tr(R.string.stat_streak, streak))
        add(tr(R.string.stat_week, sumBetween(byDay, today.minusDays(6), today)))
    }
    Text(
        parts.joinToString("  ·  "),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.snug),
    )
}

/**
 * 连续写了多少天。
 *
 * 今天还没写不算断 —— 一天才刚开始。早上一打开就看到「连续 0 天」，
 * 那是在惩罚还没坐下来的人。
 */
private fun streakOf(byDay: Map<String, Int>, today: LocalDate): Int {
    var d = if ((byDay[today.toString()] ?: 0) > 0) today else today.minusDays(1)
    var n = 0
    while ((byDay[d.toString()] ?: 0) > 0) {
        n++
        d = d.minusDays(1)
    }
    return n
}

private fun sumBetween(byDay: Map<String, Int>, from: LocalDate, to: LocalDate): Int {
    var d = from
    var sum = 0
    while (!d.isAfter(to)) {
        sum += byDay[d.toString()] ?: 0
        d = d.plusDays(1)
    }
    return sum
}

/**
 * 最近两周的逐日明细。
 *
 * 没写的那天也列出来（0 字）：只列有记录的天，看不出「断更断在哪一段」——
 * 而那正是作者想确认的事。
 */
@Composable
internal fun WritingStatsDialog(logs: List<WritingLog>, onDismiss: () -> Unit) {
    val byDay = logs.associate { it.day to it.words }
    val today = LocalDate.now()
    val days = remember(today) { (0..13).map { today.minusDays(it.toLong()) } }
    OcDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.stat_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                Text(
                    tr(R.string.stat_total, logs.sumOf { it.words }),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(days) { _, d ->
                        val w = byDay[d.toString()] ?: 0
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                d.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                tr(R.string.stat_words, w),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (w > 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = onDismiss)
        },
    )
}
