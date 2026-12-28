package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.appearance.Backdrop
import com.whitemoon319.ocvault.ui.components.ListItemDivider
import com.whitemoon319.ocvault.ui.components.SectionHeader
import com.whitemoon319.ocvault.ui.components.SettingRow
import com.whitemoon319.ocvault.ui.components.SettingsGroup
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.OcDialog
import com.whitemoon319.ocvault.ui.design.OcDropdownMenu
import com.whitemoon319.ocvault.ui.design.OcDropdownMenuItem
import com.whitemoon319.ocvault.ui.design.RadioButton
import com.whitemoon319.ocvault.ui.design.Text
import com.whitemoon319.ocvault.ui.design.TextButton
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.PaperSettings
import com.whitemoon319.ocvault.ui.theme.design.Appearance
import com.whitemoon319.ocvault.ui.theme.design.ColorMode
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass

@Composable
internal fun AppearanceSettings(
    design: DesignLanguage,
    onChooseDesign: () -> Unit,
    onOpenColor: () -> Unit,
    onOpenWallpaper: () -> Unit,
) {
    val ctx = LocalContext.current
    val appearance by Appearance.state.collectAsStateWithLifecycle()
    val hasBackdrop by Backdrop.hasImage.collectAsStateWithLifecycle()
    var choosingMode by remember { mutableStateOf(false) }
    Column {
        SectionHeader(tr(R.string.set_appearance))
        SettingsGroup {
            /*
             * 设计语言。决定整个外壳，故排在外观组第一项。
             */
            SettingRow(
                title = tr(R.string.set_design_language),
                description = tr(R.string.set_design_language_desc),
                onClick = onChooseDesign,
                trailing = {
                    Text(
                        text = if (design == DesignLanguage.Miuix) {
                            tr(R.string.set_design_miuix)
                        } else {
                            tr(R.string.set_design_shujian)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            ListItemDivider()
            /*
             * 深色模式。
             *
             * 这是 SukiSU ColorMode 的前三档（不含 Monet —— 本项目
             * 不取系统壁纸色）。选它之后整盘 token 重算，不是简单地
             * 把颜色反相。
             */
            Box {
                SettingRow(
                    title = tr(R.string.set_color_mode),
                    description = when (appearance.colorMode) {
                        ColorMode.System -> tr(R.string.set_color_mode_system)
                        ColorMode.Light -> tr(if (design == DesignLanguage.Shujian) R.string.paper_day else R.string.set_color_mode_light)
                        ColorMode.Dark -> tr(if (design == DesignLanguage.Shujian) R.string.paper_night else R.string.set_color_mode_dark)
                    },
                    onClick = { choosingMode = true },
                )
                OcDropdownMenu(
                    expanded = choosingMode,
                    onDismissRequest = { choosingMode = false },
                ) {
                    ColorMode.entries.forEach { m ->
                        OcDropdownMenuItem(
                            text = {
                                Text(
                                    when (m) {
                                        ColorMode.System -> tr(R.string.set_color_mode_system)
                                        ColorMode.Light -> tr(if (design == DesignLanguage.Shujian) R.string.paper_day else R.string.set_color_mode_light)
                                        ColorMode.Dark -> tr(if (design == DesignLanguage.Shujian) R.string.paper_night else R.string.set_color_mode_dark)
                                    },
                                )
                            },
                            onClick = {
                                Appearance.setColorMode(ctx, m)
                                choosingMode = false
                            },
                        )
                    }
                }
            }
            ListItemDivider()

            if (design == DesignLanguage.Shujian) {
                PaperControls()
            } else {
                /*
                 * 配色方案。主题色 / 调色风格 / 色彩规范，三项都在二级页。
                 *
                 * 它们每改一次都要整屏重算 51 个 token，属于「盯着看效果」
                 * 的选项，不是「顺手切一下」的选项 —— 摊在首页会占掉三行，
                 * 把账号和同步挤到很下面。
                 */
                SettingRow(
                    title = tr(R.string.set_color_palette),
                    description = tr(R.string.set_color_palette_desc),
                    onClick = onOpenColor,
                    trailing = {
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
                ListItemDivider()
                /*
                 * 背景图入口。总开关、预览、选图、三个滑杆都在二级页
                 * （同 MAA-Meow 的 WallpaperSettingsView）—— 换壁纸是
                 * 低频动作，不值得占首页。
                 */
                SettingRow(
                    title = tr(R.string.set_backdrop),
                    description = if (hasBackdrop) {
                        tr(R.string.set_backdrop_set)
                    } else {
                        tr(R.string.set_backdrop_none)
                    },
                    onClick = onOpenWallpaper,
                )
            }
        }
    }
}

@Composable
internal fun DesignPicker(design: DesignLanguage, select: (DesignLanguage) -> Unit, close: () -> Unit) = OpaqueTheme {
    OcDialog(
        onDismissRequest = close,
        title = { Text(tr(R.string.set_design_pick)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                DesignOptionRow(
                    label = tr(R.string.set_design_shujian),
                    selected = design == DesignLanguage.Shujian,
                    onClick = {
                        select(DesignLanguage.Shujian)
                        close()
                    },
                )
                DesignOptionRow(
                    label = tr(R.string.set_design_miuix),
                    selected = design == DesignLanguage.Miuix,
                    onClick = {
                        select(DesignLanguage.Miuix)
                        close()
                    },
                )
                if (!LiquidGlass.isSupported()) {
                    Text(
                        text = tr(R.string.set_design_miuix_unsupported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(tr(R.string.label_close), onClick = close)
        },
    )
}

/**
 * 对话框里的一行单选。
 *
 * 整行可点（不只是那个 20dp 的圆点）：对话框里的行高 56dp，手指很容易落在
 * 文字上。RadioButton 的 onClick 给 null，点击交给整行处理 ——
 * 否则点圆点是选中、点文字是关闭，同一行两种结果。
 */
@Composable
private fun DesignOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(vertical = Spacing.tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // MIUI X also exposes a selectable node for the decorative radio indicator.
        Box(Modifier.clearAndSetSemantics {}) {
            RadioButton(selected = selected, onClick = null)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}

@Composable
private fun PaperControls() {
    val ctx = LocalContext.current
    val paper by Design.paper.collectAsStateWithLifecycle()
    var showCredits by remember { mutableStateOf(false) }

    @Composable
    fun toggle(title: Int, detail: Int, checked: Boolean, action: PaperSettings.() -> PaperSettings) {
        SettingRow(
            title = tr(title), description = tr(detail), toggled = checked,
            trailing = { com.whitemoon319.ocvault.ui.design.Switch(checked, null) },
            onClick = { Design.updatePaper(ctx, action) },
        )
        ListItemDivider()
    }
    toggle(R.string.paper_plain, R.string.paper_plain_desc, paper.plain) { copy(plain = !plain) }
    toggle(R.string.paper_still, R.string.paper_still_desc, paper.stationary) { copy(stationary = !stationary) }
    toggle(R.string.paper_motion, R.string.paper_motion_desc, paper.reducedMotion) { copy(reducedMotion = !reducedMotion) }
    toggle(R.string.paper_tint, R.string.paper_tint_desc, paper.useCoverColor) { copy(useCoverColor = !useCoverColor) }
    SettingRow(title = tr(R.string.paper_credit), onClick = { showCredits = true })
    if (showCredits) {
        val notices = remember(ctx) { ctx.assets.open("folio.txt").bufferedReader().use { it.readText() } }
        OcDialog(
            title = { Text(tr(R.string.paper_credit)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    notices.split("\n\n").forEach { paragraph ->
                        Text(paragraph, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(tr(R.string.label_close), { showCredits = false }) },
            onDismissRequest = { showCredits = false },
        )
    }
}
