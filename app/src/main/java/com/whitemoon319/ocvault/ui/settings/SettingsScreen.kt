package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultViewModel

/**
 * 设置 —— 全局的，不属于任何企划。
 *
 * ── 为什么从企划页搬出来 ────────────────────────────────────────
 *
 * 上一版把「设置 / 统计 / 关于」塞在企划列表下面，是把 App 级的东西挂到了
 * 业务实体上。企划是内容（可以有很多个、可以删），设置只有一个 —— 两者
 * 平铺在一屏里，层级是反的。
 *
 * 现在：齿轮在企划页右上角，设置是独立的全屏页，不进底栏（低频动作不该
 * 占一个常驻位置），也不吃底部 inset（全屏页不显示底栏）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: VaultViewModel,
    onBack: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val allOcs by vm.allOcs.collectAsStateWithLifecycle()
    val allWorlds by vm.allWorlds.collectAsStateWithLifecycle()
    val allRelations by vm.allRelations.collectAsStateWithLifecycle()
    val answers by vm.answers.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val dirty by vm.dirtyCount.collectAsStateWithLifecycle()
    val conflicts by vm.openConflicts.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text("设置", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "全局 · 不随企划切换",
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
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionLabel("功能") }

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

            item { SectionLabel("统计", modifier = Modifier.padding(top = 10.dp)) }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(Modifier.padding(14.dp)) {
                        InfoRow("企划", "${projects.size} 个")
                        InfoLine()
                        InfoRow(
                            "角色 / 设定 / 关系",
                            "${allOcs.size} / ${allWorlds.size} / ${allRelations.size}",
                        )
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

            item { SectionLabel("关于", modifier = Modifier.padding(top = 10.dp)) }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = MaterialTheme.shapes.medium,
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
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.medium,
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
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoLine() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    )
}