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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.whitemoon319.ocvault.ui.components.ListItemDivider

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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(
    vm: VaultViewModel,
    onOpenProject: () -> Unit,
    onOpenSettings: () -> Unit,
    /** 从下拉进来时才有；作为起始页的那一版传 null，顶栏不出现返回箭头 */
    onBack: (() -> Unit)? = null,
) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()

    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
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

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.Outlined.ArrowBack,
                                contentDescription = tr(R.string.ed_back),
                            )
                        }
                    }
                },
                title = {
                    Column {
                        Text(tr(R.string.tab_projects), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            if (projects.isEmpty()) tr(R.string.proj_empty)
                            else tr(R.string.proj_subtitle_count, projects.size, allOcs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = tr(R.string.label_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    newName = ""
                    showCreate = true
                },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.proj_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 100.dp),
        ) {
            itemsIndexed(projects, key = { _, p -> p.id }) { index, p ->
                ProjectRow(
                    project = p,
                    ocCount = ocCount[p.id] ?: 0,
                    worldCount = worldCount[p.id] ?: 0,
                    relationCount = relationCount[p.id] ?: 0,
                    onClick = {
                        vm.setCurrentProject(p.id)
                        onOpenProject()
                    },
                    onDelete = { pendingDelete = p },
                )
                if (index != projects.lastIndex) {
                    ListItemDivider(startInset = 16.dp)
                }
            }

            if (projects.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 96.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr(R.string.proj_empty), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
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

    if (showCreate) {
        OpaqueTheme {
            AlertDialog(
                /* 键盘弹起时对话框要浮上去，否则单行输入框会被盖住 */
                properties = DialogProperties(decorFitsSystemWindows = false),
                onDismissRequest = { showCreate = false },
                title = { Text(tr(R.string.proj_new)) },
                text = {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(tr(R.string.proj_name_hint)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.imePadding(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showCreate = false
                        vm.createProject(newName) { onOpenProject() }
                    }) { Text(tr(R.string.proj_create)) }
                },
                dismissButton = {
                    TextButton(onClick = { showCreate = false }) { Text(tr(R.string.label_cancel)) }
                },
            )
        }
    }

    pendingDelete?.let { p ->
        val ocs = ocCount[p.id] ?: 0
        val worlds = worldCount[p.id] ?: 0
        OpaqueTheme {
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(tr(R.string.proj_delete_title, displayName(p))) },
                text = {
                    Text(tr(R.string.proj_delete_body, ocs, worlds))
                },
                confirmButton = {
                    TextButton(onClick = {
                        pendingDelete = null
                        vm.deleteProject(p.id)
                    }) { Text(tr(R.string.label_delete), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text(tr(R.string.proj_nevermind)) }
                },
            )
        }
    }
}

@Composable
private fun ProjectRow(
    project: Project,
    ocCount: Int,
    worldCount: Int,
    relationCount: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = Color(project.colorArgb.normalizedAccent().toInt())

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                /*
                 * 企划识色做成标题前的小圆点。
                 *
                 * 原来是左侧一条 width(8.dp).height(84.dp) 的色带 ——
                 * 高度写死，有 summary 时和没 summary 时对不上，
                 * 要么色带比内容短一截，要么行被撑高留白。
                 * 圆点只在标题行占位，跟行高完全解耦。
                 */
                Box(
                    Modifier
                        .size(10.dp)
                        .background(accent, CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    project.name.ifBlank { tr(R.string.proj_unnamed) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (project.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    project.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MiniStat(tr(R.string.label_character), ocCount)
                MiniStat(tr(R.string.label_lore), worldCount)
                MiniStat(tr(R.string.label_relation), relationCount)
            }
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = tr(R.string.proj_delete_cd),
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(3.dp))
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
