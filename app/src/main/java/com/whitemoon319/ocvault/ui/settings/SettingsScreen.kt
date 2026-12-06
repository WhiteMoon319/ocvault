package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.VaultViewModel
import com.whitemoon319.ocvault.ui.components.InfoRow
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.theme.Spacing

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
 *
 * ── 排版 ──────────────────────────────────────────────────────
 *
 * 一屏 = 若干「分区」，每个分区 = 小字灰标题 + 一张卡片。
 * 卡片里是若干行，行之间 0.5dp 缩进分隔线。
 *
 * 之前是「每个开关一张卡片」，屏幕被切成一个个小方块 —— 这正是
 * 「碎、丑」的直接原因。参考 Aliothmoon/MAA-Meow 的设置页做法改的。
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
                    Text("设置", style = MaterialTheme.typography.headlineMedium)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = 48.dp,
            ),
            // 分区之间 20dp；标题到卡片之间的 8dp 由 SectionHeader 自己带
            verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap),
        ) {
            item {
                Column {
                    SectionHeader("功能")
                    SettingsGroup {
                        SettingRow(
                            title = "AI 辅助",
                            description = "出题、整理、挑刺。需要登录云端账号（M2 开放）",
                            enabled = false,
                            toggled = settings.aiEnabled,
                            onClick = { vm.setAiEnabled(!settings.aiEnabled) },
                            trailing = {
                                Switch(
                                    checked = settings.aiEnabled,
                                    onCheckedChange = null,
                                    enabled = false,
                                )
                            },
                        )
                        ListItemDivider()
                        SettingRow(
                            title = "每日提醒",
                            description = "每天到点提醒你答一问（还没接通知，先留着开关）",
                            toggled = settings.dailyReminder,
                            onClick = { vm.setDailyReminder(!settings.dailyReminder) },
                            trailing = {
                                Switch(
                                    checked = settings.dailyReminder,
                                    onCheckedChange = null,
                                )
                            },
                        )
                    }
                }
            }

            item {
                Column {
                    SectionHeader("内容")
                    SettingsGroup {
                        InfoRow("企划", "${projects.size} 个")
                        ListItemDivider()
                        InfoRow(
                            "角色 / 设定 / 关系",
                            "${allOcs.size} / ${allWorlds.size} / ${allRelations.size}",
                        )
                        ListItemDivider()
                        InfoRow("回答", "${answers.size} 条 · 连续 ${settings.streak} 天")
                        ListItemDivider()
                        InfoRow("待同步", "$dirty 条（M2 接后端）")
                        if (conflicts.isNotEmpty()) {
                            ListItemDivider()
                            InfoRow(
                                "冲突",
                                "${conflicts.size} 条待处理",
                                valueColor = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            item {
                Column {
                    SectionHeader("关于")
                    SettingsGroup {
                        InfoRow("版本", "0.2.0（M1 · 本地）")
                        ListItemDivider()
                        InfoRow("包名", "com.whitemoon319.ocvault")
                        ListItemDivider()
                        InfoRow("存储", "Room / ocvault.db")
                        ListItemDivider()
                        InfoRow("云端", "creat.whitemoon319.top（未接入）")
                    }
                }
            }

            item {
                Column {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        "内容只存在这台手机上。飞行模式也能写。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }
        }
    }
}