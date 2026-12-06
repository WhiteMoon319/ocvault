package com.whitemoon319.ocvault.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.data.model.Project
import com.whitemoon319.ocvault.ui.VaultViewModel

/**
 * 企划列表 —— 整个 App 的第一屏。
 *
 * 一个企划 = 一个世界群：「角色 + 若干个世界 + 它们之间的所有关系」。
 * 点进去之后，档案 / 世界 / 关系三个 Tab 都只显示这个企划里的东西。
 *
 * 原来的「我」页并到了这里：统计、设置、关于都是低频动作，
 * 不值得单独占一个底部 Tab。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(
    vm: VaultViewModel,
    onOpenProject: () -> Unit,
) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()
    val answers by vm.answers.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val dirty by vm.dirtyCount.collectAsStateWithLifecycle()
    val conflicts by vm.openConflicts.collectAsStateWithLifecycle()

    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("企划", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            if (projects.isEmpty()) "还没有企划"
                            else "${projects.size} 个企划 · ${allOcs.size} 个角色",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                text = { Text("新企划") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(projects, key = { it.id }) { p ->
                ProjectCard(
                    project = p,
                    ocCount = allOcs.count { it.projectId == p.id },
                    worldCount = allWorlds.count { it.projectId == p.id },
                    relationCount = allRelations.count { it.projectId == p.id },
                    onClick = {
                        vm.setCurrentProject(p.id)
                        onOpenProject()
                    },
                    onDelete = { pendingDelete = p },
                )
            }

            item {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text(
                    "设置",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                SettingRow(
                    title = "AI 辅助",
                    subtitle = "出题、整理、挑刺。需要登录云端账号（M2 开放）",
                    checked = settings.aiEnabled,
                    enabled = false,
                    onChecked = { vm.setAiEnabled(it) },
                )
            }

            item {
                SettingRow(
                    title = "每日提醒",
                    subtitle = "每天到点提醒你答一问（还没接通知，先留着开关）",
                    checked = settings.dailyReminder,
                    enabled = true,
                    onChecked = { vm.setDailyReminder(it) },
                )
            }

            item {
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        InfoRow("角色 / 设定 / 关系", "${allOcs.size} / ${allWorlds.size} / ${allRelations.size}")
                        InfoLine()
                        InfoRow("回答", "${answers.size} 条 · 连续 ${settings.streak} 天")
                        InfoLine()
                        InfoRow("待同步", "$dirty 条（M2 接后端）")
                        if (conflicts.isNotEmpty()) {
                            InfoLine()
                            InfoRow("冲突", "${conflicts.size} 条待处理")
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        InfoRow("版本", "0.2.0（M1 · 本地）")
                        InfoLine()
                        InfoRow("包名", "com.whitemoon319.ocvault")
                        InfoLine()
                        InfoRow("存储", "Room / ocvault.db")
                        InfoLine()
                        InfoRow("云端", "creat.whitemoon319.top（未接入）")
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    "内容只存在这台手机上。飞行模式也能写。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("新企划") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("比如：南疆纪事") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCreate = false
                    vm.createProject(newName) { onOpenProject() }
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text("取消") }
            },
        )
    }

    pendingDelete?.let { p ->
        val ocCount = allOcs.count { it.projectId == p.id }
        val worldCount = allWorlds.count { it.projectId == p.id }
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${p.name.ifBlank { "未命名" }}」？") },
            text = {
                Text(
                    "这个企划下的 $ocCount 个角色、$worldCount 条设定，以及它们之间的关系" +
                        "都会一起删掉。删除会留墓碑，但界面上看不到了。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    vm.deleteProject(p.id)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("算了") }
            },
        )
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    ocCount: Int,
    worldCount: Int,
    relationCount: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = Color(project.colorArgb.toInt())

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左边一块实色，比一条细线更能区分企划
            Box(
                Modifier
                    .width(8.dp)
                    .height(84.dp)
                    .background(accent)
            )
            Column(Modifier.padding(14.dp).weight(1f)) {
                Text(
                    project.name.ifBlank { "未命名企划" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (project.summary.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        project.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    MiniStat("角色", ocCount)
                    MiniStat("设定", worldCount)
                    MiniStat("关系", relationCount)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = "删除企划",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
            }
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

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InfoLine() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    )
}