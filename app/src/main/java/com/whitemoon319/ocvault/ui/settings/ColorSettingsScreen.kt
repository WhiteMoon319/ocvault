package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.design.Appearance
import com.whitemoon319.ocvault.ui.theme.design.ColorSpec
import com.whitemoon319.ocvault.ui.theme.design.DarkStyle
import com.whitemoon319.ocvault.ui.theme.design.KeyColorOptions
import com.whitemoon319.ocvault.ui.theme.design.PaletteStyle
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.TopAppBar

/**
 * 配色二级页。
 *
 * ── 为什么单独一页 ────────────────────────────────────────
 *
 * 这三项是调试型选项：改一个种子色，51 个 token 全部重算，整屏都变。
 * 用户改的时候需要一边看列表一边看变化，所以它们属于「在一页里连着调」
 * 的东西，而不是「在首页顺手切一下」的东西。
 *
 * 之前它们直接摊在设置首页，占掉三行；再加上背景图、设计语言、颜色模式，
 * 外观组一共八项，把账号和同步挤到了很下面 —— 而那两项才是高频。
 *
 * 现在首页外观组只留两个能直接切的（设计语言、颜色模式）和两个入口
 * （配色方案、背景图）。
 *
 * ── 为什么用下拉菜单而不是分段控件 ────────────────────────
 *
 * 调色风格有九档、色彩规范两档、种子色五十多个，分段控件放不下。
 */
@Composable
fun ColorSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val appearance by Appearance.state.collectAsStateWithLifecycle()
    /* 三个下拉共用一个「当前打开的是哪个」的状态 */
    var themeMenu by remember { mutableStateOf<String?>(null) }

    SettingsPageScaffold(
        title = tr(R.string.set_color_palette),
        onBack = onBack,
    ) {
            item {
                SettingsGroup {
                    /*
                     * 主题色 = 种子色。
                     *
                     * 只选一颗种子，其余 51 个 token 由 material-color-utilities
                     * 推导。所以这里改一个色，卡片、文字、分隔线、底栏玻璃的
                     * 底色会一起变 —— 这就是「主题是一个种子」的意思。
                     */
                    Box {
                        SettingRow(
                            title = tr(R.string.set_theme_color),
                            description = "#%06X".format(
                                (if (appearance.keyColor == 0) 0xFF3F6B58.toInt()
                                else appearance.keyColor) and 0xFFFFFF,
                            ),
                            trailing = {
                                Box(
                                    Modifier
                                        .size(18.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(
                                            Color(
                                                if (appearance.keyColor == 0) 0xFF3F6B58.toInt()
                                                else appearance.keyColor,
                                            ),
                                        ),
                                )
                            },
                            onClick = { themeMenu = "seed" },
                        )
                        OcDropdownMenu(
                            expanded = themeMenu == "seed",
                            onDismissRequest = { themeMenu = null },
                        ) {
                            KeyColorOptions.forEach { c ->
                                OcDropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                Modifier
                                                    .size(16.dp)
                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                    .background(Color(c)),
                                            )
                                            Spacer(Modifier.size(Spacing.snug))
                                            Text("#%06X".format(c and 0xFFFFFF))
                                        }
                                    },
                                    onClick = {
                                        Appearance.setKeyColor(ctx, c)
                                        themeMenu = null
                                    },
                                )
                            }
                        }
                    }
                    ListItemDivider()

                    /*
                     * 调色风格。同一颗种子，九种取色算法给出九种气质：
                     * TonalSpot 低饱和有层次（MIUI 默认），Vibrant 高饱和，
                     * Monochrome 全灰。名字直接用枚举名 —— 这是行业术语，
                     * 翻译成中文反而没人认。
                     */
                    Box {
                        SettingRow(
                            title = tr(R.string.set_palette_style),
                            description = appearance.paletteStyle.name,
                            onClick = { themeMenu = "style" },
                        )
                        OcDropdownMenu(
                            expanded = themeMenu == "style",
                            onDismissRequest = { themeMenu = null },
                        ) {
                            PaletteStyle.entries.forEach { s ->
                                OcDropdownMenuItem(
                                    text = { Text(s.name) },
                                    onClick = {
                                        Appearance.setPaletteStyle(ctx, s)
                                        themeMenu = null
                                    },
                                )
                            }
                        }
                    }
                    ListItemDivider()

                    /*
                     * 色彩规范。2025 比 2021 更亮、更有气，也更少「灰扑扑」。
                     * 这一项之前漏了，整盘 token 停在 2021，是观感不对的主因。
                     */
                    Box {
                        SettingRow(
                            title = tr(R.string.set_color_spec),
                            description = appearance.colorSpec.name,
                            onClick = { themeMenu = "spec" },
                        )
                        OcDropdownMenu(
                            expanded = themeMenu == "spec",
                            onDismissRequest = { themeMenu = null },
                        ) {
                            ColorSpec.entries.forEach { s ->
                                OcDropdownMenuItem(
                                    text = { Text(s.name) },
                                    onClick = {
                                        Appearance.setColorSpec(ctx, s)
                                        themeMenu = null
                                    },
                                )
                            }
                        }
                    }
                    ListItemDivider()

                    /*
                     * 深色风格。浅色下不生效，但**始终显示** ——
                     * 按条件隐藏的话，用户在浅色下找不到这个开关，会以为没有。
                     */
                    Box {
                        SettingRow(
                            title = tr(R.string.set_dark_style),
                            description = when (appearance.darkStyle) {
                                DarkStyle.Default -> tr(R.string.set_dark_style_default)
                                DarkStyle.Black -> tr(R.string.set_dark_style_black)
                            },
                            onClick = { themeMenu = "dark" },
                        )
                        OcDropdownMenu(
                            expanded = themeMenu == "dark",
                            onDismissRequest = { themeMenu = null },
                        ) {
                            DarkStyle.entries.forEach { st ->
                                OcDropdownMenuItem(
                                    text = {
                                        Text(
                                            when (st) {
                                                DarkStyle.Default -> tr(R.string.set_dark_style_default)
                                                DarkStyle.Black -> tr(R.string.set_dark_style_black)
                                            },
                                        )
                                    },
                                    onClick = {
                                        Appearance.setDarkStyle(ctx, st)
                                        themeMenu = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
    }
}
