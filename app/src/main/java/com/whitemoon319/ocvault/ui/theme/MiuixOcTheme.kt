package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

/**
 * 全 App 的唯一主题入口。
 *
 * ── 结构（照 SukiSU-Nova 的 KernelSUTheme） ──────────────────
 *
 * 无论选哪套设计语言，**组件永远是 miuix 的**；设计语言只决定色板从哪来：
 *
 *   MIUI X   → ThemeController 用松烟绿做种子推导（MIUI 自己的取色管线）
 *   Material → 项目原有的暖纸 + 松烟绿，映射进 miuix 的 token
 *
 * ── 为什么最后定成这个样子 ──────────────────────────────────
 *
 * 最初做的是「组件也分两套」：M3 组件给 Material 用、miuix 组件给 MIUI X 用，
 * 中间垫一层同名适配。这条路走不通 —— miuix 的 TextButton / SuperDialog /
 * TopAppBar 全部要传字符串，而项目传的是 composable，等于要改三百处调用点，
 * 或者维护两份 UI。两条都不可交付。
 *
 * 同一套组件 + 两套色板，是唯一能走通的形态。代价是：Material 3 模式保住的是
 * 它那套颜色与字号，组件形态变成 miuix 的。这是明确接受的取舍 —— 要的是
 * 「两套配色可选」，不是「两份 UI 代码」。
 */
@Composable
fun OcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val design by Design.language.collectAsStateWithLifecycle()

    if (design == DesignLanguage.Miuix) {
        /*
         * MIUI X：种子色交给 miuix 内部的 material-color-utilities，
         * 推导出完整的 52 个 token。TonalSpot 是 MIUI 自己的默认调色风格。
         */
        val controller = ThemeController(
            colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
            keyColor = OcSeedColor,
            paletteStyle = ThemePaletteStyle.TonalSpot,
            isDark = darkTheme,
        )
        MiuixTheme(controller = controller) {
            ThemeBody(MiuixTheme.colorScheme, darkTheme, MiuixTypography, content)
        }
    } else {
        /*
         * Material：项目原有的暖纸配色，逐项映射进 miuix 的 token。
         */
        MiuixTheme(colors = projectMiuixColors(darkTheme)) {
            ThemeBody(MiuixTheme.colorScheme, darkTheme, AppTypography, content)
        }
    }
}

/**
 * 两个分支共用的收尾：内容色、M3 色板（由 miuix 色板映射）、miuix 标记。
 *
 * miuix 有自己的 `LocalContentColor`，不提供的话它内部的 Text/Icon 拿不到
 * 当前内容色，深色容器里会出现黑字。
 */
@Composable
private fun ThemeBody(
    miuixColors: Colors,
    darkTheme: Boolean,
    typography: androidx.compose.material3.Typography,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalContentColor provides miuixColors.onBackground,
        LocalMiuixUi provides true,
    ) {
        MaterialTheme(
            colorScheme = miuixColors.toMaterial3(darkTheme),
            typography = typography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** 品牌种子色：松烟绿。两套配色共用同一个品牌色 */
internal val OcSeedColor = Color(0xFF3F6B58)

/**
 * 项目原有的暖纸配色 → miuix 的 token。
 *
 * 只填「本项目实际用到」的那一批，其余留 miuix 默认。填的是语义位
 * （背景 / 表面 / 次要文字 / 分隔线），不是逐字段对齐 —— miuix 的 token
 * 与 M3 并非一一对应，硬对齐会让深色下发灰。
 */
private fun projectMiuixColors(dark: Boolean): Colors {
    return if (dark) {
        miuixDark(
            primary = Color(0xFF8FCFAF),
            onPrimary = Color(0xFF10301F),
            primaryContainer = Color(0xFF2A4A3B),
            onPrimaryContainer = Color(0xFFD8E8DE),
            secondary = Color(0xFFD9B68E),
            onSecondary = Color(0xFF3A2612),
            background = Color(0xFF131211),
            onBackground = Color(0xFFF2F0EC),
            onBackgroundVariant = Color(0xFFA19B95),
            surface = Color(0xFF1D1B19),
            onSurface = Color(0xFFF2F0EC),
            surfaceContainer = Color(0xFF232120),
            surfaceContainerHigh = Color(0xFF292725),
            surfaceContainerHighest = Color(0xFF2C2926),
            outline = Color(0xFF3B3834),
            dividerLine = Color(0xFF3B3834),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
        )
    } else {
        miuixLight(
            primary = Color(0xFF3F6B58),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD8E8DE),
            onPrimaryContainer = Color(0xFF10301F),
            secondary = Color(0xFF9C6B3F),
            onSecondary = Color.White,
            background = Color(0xFFF7F5F1),
            onBackground = Color(0xFF1A1917),
            onBackgroundVariant = Color(0xFF7A756F),
            surface = Color(0xFFFCFAF7),
            onSurface = Color(0xFF1A1917),
            surfaceContainer = Color(0xFFF3F0EB),
            surfaceContainerHigh = Color(0xFFEEEBE5),
            surfaceContainerHighest = Color(0xFFE9E5DF),
            outline = Color(0xFFC8C3BC),
            dividerLine = Color(0xFFE0DCD6),
            error = Color(0xFFB3261E),
            onError = Color.White,
        )
    }
}

/**
 * miuix 色板 → M3 色板。
 *
 * 只映射被用到的 token，原则是「语义对语义」：
 * miuix 的 surface 对应 M3 的 surface，onBackgroundVariant 对应
 * onSurfaceVariant，dividerLine 对应 outlineVariant（M3 的 outline 在列表里太重）。
 */
private fun Colors.toMaterial3(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onBackgroundVariant,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surfaceContainer,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = dividerLine,
        surfaceTint = surface,
    )
}