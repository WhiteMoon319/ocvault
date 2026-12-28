package com.whitemoon319.ocvault.ui.project

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.padding
import com.whitemoon319.ocvault.ui.design.OcDialog
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.ui.VaultViewModel
import androidx.compose.ui.platform.testTag
import com.whitemoon319.ocvault.BuildConfig
import com.whitemoon319.ocvault.data.time.Treaty

/** Both themes use the same shelf, cover picker and project operations. */
@Composable
fun ProjectScreen(
    vm: VaultViewModel,
    onOpenProject: () -> Unit,
    onOpenSettings: () -> Unit,
    /** 从下拉进来时才有；作为起始页的那一版传 null，顶栏不出现返回箭头 */
    onBack: (() -> Unit)? = null,
    onTimeline: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onResumeArticle: (String) -> Unit = {},
    onSearch: () -> Unit = {},
) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    /* 卡片上要标「当前」—— 从下拉切进来的时候，得能一眼看出自己在哪个企划里 */
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()

    var pickPhoto by rememberSaveable { mutableStateOf(false) }
    var cover by rememberSaveable { mutableStateOf(Binding.Hills) }
    var custom by remember { mutableStateOf("") }
    var editingCover by remember { mutableStateOf<Project?>(null) }
    var importing by remember { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var originalName by rememberSaveable { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }

    /*
     * 每个企划的条目数先算成 Map，不在每张卡片里 count 一遍。
     *
     * 原来写的是 allOcs.count { it.projectId == p.id }，那是在 composable
     * 里对全表做线性扫描 —— 企划越多、角色越多就是 O(企划 × 角色)，而且
     * 每次重组都重算。分组统计只需 O(角色)。
     */
    val ocCount = remember(allOcs) { allOcs.groupingBy { it.projectId }.eachCount() }
    val worldCount = remember(allWorlds) { allWorlds.groupingBy { it.projectId }.eachCount() }
    val relationCount = remember(allRelations) { allRelations.groupingBy { it.projectId }.eachCount() }

    val articles by vm.allArticles.collectAsStateWithLifecycle()
    val lastBook = remember(projects, current) {
        if (current?.id?.startsWith("folio-demo-") == true) projects.find { it.id == vm.personalBookId } ?: current
        else current
    }
    val recent = remember(lastBook?.id, articles) {
        articles.asSequence().filter { it.projectId == lastBook?.id }.maxByOrNull { it.updatedAt }
    }
    Library(
        projects = projects, active = current, recent = recent, lastBook = lastBook,
        counts = { id -> Triple(ocCount[id] ?: 0, worldCount[id] ?: 0, relationCount[id] ?: 0) },
        back = onBack, settings = onOpenSettings,
        search = onSearch,
        photo = { pickPhoto = true; cover = Binding.Hills; custom = ""; showCreate = true },
        sample = { index, done -> vm.addExample(index, done, onOpenProject) },
        create = { pickPhoto = false; cover = it; custom = ""; showCreate = true },
        rebind = { cover = Binding.forColor(it.colorArgb); custom = it.coverImage; editingCover = it },
        open = { vm.openInProject(it.id, onOpenProject) },
        resume = { article -> vm.openInProject(article.projectId) { onResumeArticle(article.id) } },
        timeline = { vm.openInProject(it.id, onTimeline) },
        activate = { vm.setCurrentProject(it.id) },
        rename = { renameId = it.id; originalName = it.name },
        remove = { pendingDelete = it },
        trial = {
            if (BuildConfig.TIME_TRIAL) PreviousTrial(vm, projects.none { it.id == Treaty.project }, onTimeline, onPrevious)
        },
    )

    editingCover?.let { original ->
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val close = { if (!importing && !saving) editingCover = null }
        OcDialog(
            onDismissRequest = close,
            title = { Text(tr(R.string.paper_rebind)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    CoverChooser(cover, custom, { selected, image -> cover = selected; custom = image }, { importing = it })
                    if (failed) Text(tr(R.string.work_changed), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(tr(R.string.action_save), enabled = !importing && !saving, onClick = {
                    saving = true
                    val color = if (custom.isNotEmpty()) original.colorArgb else cover.color
                    vm.bindProject(original, color, custom) { ok ->
                        saving = false
                        failed = !ok
                        if (ok) editingCover = null
                    }
                })
            },
            dismissButton = { TextButton(tr(R.string.label_cancel), close, enabled = !importing && !saving) },
        )
    }

    val targetId = renameId
    if (showCreate || targetId != null) {
        var newName by rememberSaveable(targetId) { mutableStateOf(if (targetId == null) "" else originalName) }
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val dismiss = {
            if (!saving && !importing) {
                showCreate = false
                renameId = null
            }
        }
        OpaqueTheme {
            OcDialog(
                /* 键盘弹起时对话框要浮上去，否则单行输入框会被盖住 */
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = dismiss,
                title = { Text(if (targetId == null) tr(R.string.proj_new) else tr(R.string.proj_rename)) },
                text = {
                    Column(Modifier.imePadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(
                            value = newName,
                            onValueChange = { newName = it },
                            enabled = !saving,
                            label = tr(R.string.proj_name_hint),
                            modifier = Modifier.testTag("project-title"),
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        if (targetId == null) {
                            CoverChooser(cover, custom, { selected, image -> cover = selected; custom = image },
                                { importing = it }, pickPhoto) { pickPhoto = false }
                        }
                        if (failed) {
                            Text(tr(R.string.work_changed), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    if (targetId == null) {
                        TextButton(tr(R.string.proj_create), enabled = !importing, onClick = {
                            showCreate = false
                            vm.createProject(newName, cover.color, custom) { onOpenProject() }
                        })
                    } else {
                        TextButton(
                            tr(R.string.action_save),
                            enabled = !saving && newName.isNotBlank() && newName.trim() != originalName,
                            onClick = {
                                saving = true
                                vm.renameProject(targetId, originalName, newName) { saved ->
                                    saving = false
                                    failed = !saved
                                    if (saved) renameId = null
                                }
                            },
                        )
                    }
                },
                dismissButton = {
                    TextButton(tr(R.string.label_cancel), onClick = dismiss, enabled = !saving && !importing)
                },
            )
        }
    }

    pendingDelete?.let { p ->
        val ocs = ocCount[p.id] ?: 0
        val worlds = worldCount[p.id] ?: 0
        OpaqueTheme {
            OcDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(tr(R.string.proj_delete_title, displayName(p))) },
                text = {
                    Text(tr(R.string.proj_delete_body, ocs, worlds))
                },
                confirmButton = {
                    OcTextButtonEx(tr(R.string.label_delete), onClick = {
                        pendingDelete = null
                        vm.deleteProject(p.id)
                    }, contentColor = MaterialTheme.colorScheme.error)
                },
                dismissButton = {
                    TextButton(tr(R.string.proj_nevermind), onClick = { pendingDelete = null })
                },
            )
        }
    }
}

@Composable
private fun PreviousTrial(vm: VaultViewModel, canCopy: Boolean, timeline: () -> Unit, previous: () -> Unit) {
    var copying by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(tr(R.string.lines_local), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary)
        if (canCopy) Text(tr(R.string.lines_sample_note), style = MaterialTheme.typography.bodyMedium)
        com.whitemoon319.ocvault.ui.design.Actions {
            if (canCopy) com.whitemoon319.ocvault.ui.design.Button(onClick = {
                copying = true
                vm.projectLines.sample { ok ->
                    copying = false
                    failed = !ok
                    if (ok) vm.openInProject(Treaty.project, timeline)
                }
            }, enabled = !copying, modifier = Modifier.testTag("lines-sample")) { Text(tr(R.string.lines_sample)) }
            TextButton(tr(R.string.lines_old), previous, Modifier.testTag("lines-previous"), enabled = !copying)
        }
        if (!copying) com.whitemoon319.ocvault.ui.time.ImportProject(vm, timeline)
        if (failed) Text(tr(R.string.lines_sample_failed), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun displayName(p: Project): String = p.name.ifBlank { tr(R.string.label_untitled) }
