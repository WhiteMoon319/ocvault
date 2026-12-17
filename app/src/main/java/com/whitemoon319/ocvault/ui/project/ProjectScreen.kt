package com.whitemoon319.ocvault.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Settings
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcExtendedFab
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.TextField
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.OcTextButtonEx
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.data.model.normalizedAccent
import com.whitemoon319.ocvault.ui.VaultViewModel
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.MoreVert
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Surface
import androidx.compose.ui.draw.clip

/**
 * 企划列表 —— 整个 App 的第一屏。
 *
 * 一个企划 = 一个世界群：「角色 + 若干个世界 + 它们之间的所有关系」。
 * 点进去之后，档案 / 世界 / 关系三个 Tab 都只显示这个企划里的东西。
 *
 * ── 这一页只放企划 ──────────────────────────────────────────────
 *
 * 设置、统计、关于已经搬到独立的 SettingsScreen，由右上角齿轮进入。
 * 企划是内容（可以有很多个、可以删），设置是 App 全局的，两者层级不同，
 * 不该平铺在同一屏里。
 */
@Composable
fun ProjectScreen(
    vm: VaultViewModel,
    onOpenProject: () -> Unit,
    onOpenSettings: () -> Unit,
    /** 从下拉进来时才有；作为起始页的那一版传 null，顶栏不出现返回箭头 */
    onBack: (() -> Unit)? = null,
) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    /* 卡片上要标「当前」—— 从下拉切进来的时候，得能一眼看出自己在哪个企划里 */
    val current by vm.currentProject.collectAsStateWithLifecycle()
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()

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

    /*
     * 悬浮底栏压在内容上的高度，交给 Scaffold 的 contentWindowInsets。
     *
     * FAB 的位置是按「内容区底部」算的，content 不让位，FAB 就会贴到屏幕底、
     * 直接压在胶囊上（盖住右侧两个图标）。而 content 自身**不消费**这个 bottom
     * —— 列表要一路铺到屏幕底，玻璃才有东西可透。
     */
    val barInset = com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset.current
    val barInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { barInset.roundToPx() }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, barInsetPx),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = tr(R.string.ed_back),
                            )
                        }
                    }
                },
                title = tr(R.string.tab_projects),
                subtitle = if (projects.isEmpty()) tr(R.string.proj_empty)
                else tr(R.string.proj_subtitle_count, projects.size, allOcs.size),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = tr(R.string.label_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            OcExtendedFab(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.proj_new), style = MaterialTheme.typography.titleSmall) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier
            .padding(
                start = pad.calculateStartPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
                top = pad.calculateTopPadding(),
                end = pad.calculateEndPadding(androidx.compose.ui.platform.LocalLayoutDirection.current),
            )
            .fillMaxSize(),
            contentPadding = PaddingValues(bottom = Spacing.fabClearance),
        ) {
            items(projects, key = { it.id }) { p ->
                ProjectCard(
                    project = p,
                    isCurrent = p.id == current?.id,
                    ocCount = ocCount[p.id] ?: 0,
                    worldCount = worldCount[p.id] ?: 0,
                    relationCount = relationCount[p.id] ?: 0,
                    onClick = {
                        vm.openInProject(p.id) { onOpenProject() }
                    },
                    onSetCurrent = { vm.setCurrentProject(p.id) },
                    onRename = {
                        renameId = p.id
                        originalName = p.name
                    },
                    onDelete = { pendingDelete = p },
                )
            }

            if (projects.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr(R.string.proj_empty), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(Spacing.tight))
                            Text(
                                tr(R.string.proj_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    val targetId = renameId
    if (showCreate || targetId != null) {
        var newName by rememberSaveable(targetId) { mutableStateOf(if (targetId == null) "" else originalName) }
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val dismiss = {
            if (!saving) {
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
                    Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        TextField(
                            value = newName,
                            onValueChange = { newName = it },
                            enabled = !saving,
                            label = tr(R.string.proj_name_hint),
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                        )
                        if (failed) {
                            Text(tr(R.string.work_changed), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    if (targetId == null) {
                        TextButton(tr(R.string.proj_create), onClick = {
                            showCreate = false
                            vm.createProject(newName) { onOpenProject() }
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
                    TextButton(tr(R.string.label_cancel), onClick = dismiss, enabled = !saving)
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
private fun ProjectCard(
    project: Project,
    isCurrent: Boolean,
    ocCount: Int,
    worldCount: Int,
    relationCount: Int,
    onClick: () -> Unit,
    onSetCurrent: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = Color(project.colorArgb.normalizedAccent().toInt())
    val name = project.name.ifBlank { tr(R.string.proj_unnamed) }
    var menu by remember { mutableStateOf(false) }

    /*
     * 一个企划是一张卡片，不是一行字。
     *
     * 企划是**容器**级别的对象（它装角色、世界、关系），而原来的渲染是
     * 「10dp 色点 + 标题 + 三组小字 + 常驻删除图标 + 一条细分隔线」，
     * 跟设置页里的开关项长得一样 —— 一个装东西的盒子被画成了一个开关。
     *
     * 卡片化之后：占据整块面积、有圆角有底色、统计各自成胶囊、破坏性操作
     * 收进右上角菜单，不再每行挂一个垃圾篓。
     */
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.tight),
        shape = RoundedCornerShape(Radius.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = Spacing.lg, top = 14.dp, end = Spacing.xs, bottom = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            /*
             * 企划识色的位置。
             *
             * 原来是一个 10dp 小点 —— 在卡片里太轻，撑不住标题。改成 36dp
             * 圆底 + 名字首字，颜色仍是企划色，和档案页那种「圆形身份标记」
             * 是同一套语言。
             */
            Box(
                Modifier
                    .size(36.dp)
                    .background(accent.copy(alpha = 0.13f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            tr(R.string.proj_current),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(Radius.inner))
                                .background(accent.copy(alpha = 0.12f))
                                .padding(horizontal = Spacing.tight, vertical = 2.dp),
                        )
                    }
                }
                if (project.summary.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        project.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    StatPill(tr(R.string.label_character), ocCount)
                    StatPill(tr(R.string.label_lore), worldCount)
                    StatPill(tr(R.string.label_relation), relationCount)
                }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(
                        Icons.Outlined.MoreVert,
                        contentDescription = tr(R.string.proj_more_cd),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp),
                    )
                }
                OcDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!isCurrent) {
                        OcDropdownMenuItem(
                            text = { Text(tr(R.string.proj_set_current)) },
                            onClick = {
                                menu = false
                                onSetCurrent()
                            },
                        )
                    }
                    OcDropdownMenuItem(
                        text = { Text(tr(R.string.proj_rename)) },
                        onClick = {
                            menu = false
                            onRename()
                        },
                    )
                    OcDropdownMenuItem(
                        text = { Text(tr(R.string.proj_delete_menu)) },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: Int) {
    /*
     * 统计做成小胶囊。
     *
     * 原来是 `角色 3   设定 2   关系 5` 三组小字用 14dp 横排，读起来是一坨数字。
     * 拆成三个各自带底的胶囊之后，数字比标签重，扫一眼就能拿走数量。
     */
    Row(
        Modifier
            .clip(RoundedCornerShape(Radius.inner))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 企划名。空的时候给一个本地化的「未命名」—— 不能在里面直接调 stringResource，所以包成函数 */
@Composable
private fun displayName(p: Project): String = p.name.ifBlank { tr(R.string.label_untitled) }
