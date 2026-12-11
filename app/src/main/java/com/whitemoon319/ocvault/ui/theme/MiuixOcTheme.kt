package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import com.whitemoon319.ocvault.ui.theme.design.Appearance
import com.whitemoon319.ocvault.ui.theme.design.ColorMode
import com.whitemoon319.ocvault.ui.theme.design.ColorSpec as OcColorSpec
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

/**
 * 当前是不是深色。
 *
 * 玻璃组件（底栏、抽屉、卡片）靠它决定投影与高光的强度。必须读这个而不是
 * `isSystemInDarkTheme()`：后者跟的是系统设置，而主题可以由用户强制浅/深。
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * 全 App 的唯一主题入口。
 *
 * ── 一颗种子，整套色板 ────────────────────────────────────────
 *
 * 和 SukiSU 一样：用户能调的四件事是「深浅 / 种子色 / 调色风格 / 色彩规范」，
 * 其余五十多个 token 全部由算法推导，代码里没有一处手写色值。
 *
 * ── 为什么不用 miuix 的 ThemeController ────────────────────────
 *
 * 那本来是 MIUI X 的取色管线，但实测（0.8.8 与 0.9.4 都一样）：
 *
 *     ThemeController(keyColor = 0xFF3F6B58, paletteStyle = Monochrome, …)
 *     → MiuixTheme.colorScheme.primary = #3482FF（默认品牌蓝）
 *
 * 种子色、调色风格、色彩规范三项全部不响应，只有 isDark 生效。把种子换成
 * 纯红、把风格换成 Monochrome，读回来的 primary 都是同一个蓝。也就是说
 * 这条管线在本项目里是死的。
 *
 * SukiSU 自己的 Material 分支用的是 materialkolor（5.0.1），MIUI X 分支用
 * miuix 的 ThemeController。既然前者在这个依赖组合下可用、后者不可用，
 * 就统一走 materialkolor：它产出标准 M3 ColorScheme，再由 [toMiuixColors]
 * 映射成 miuix 的 token。两边（M3 组件 / miuix 组件）因此共用同一套算法色板，
 * 不会出现「卡片是绿的、按钮是蓝的」。
 */
@Composable
fun OcTheme(
    systemDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val design by Design.language.collectAsStateWithLifecycle()
    val appearance by Appearance.state.collectAsStateWithLifecycle()

    /* 深浅：跟随系统 / 强制浅 / 强制深 */
    val darkTheme = when (appearance.colorMode) {
        ColorMode.System -> systemDark
        ColorMode.Light -> false
        ColorMode.Dark -> true
    }

    /* 种子色：用户选的优先，否则品牌松烟绿 */
    val seed = if (appearance.keyColor != 0) Color(appearance.keyColor) else OcSeedColor

    /*
     * 调色风格与色彩规范取自外观设置。名字一一对应 materialkolor 的枚举，
     * 认不出来（改过枚举名 / 数据损坏）就退回 TonalSpot / Spec2025。
     */
    val style = remember(appearance.paletteStyle) {
        runCatching {
            com.materialkolor.PaletteStyle.valueOf(appearance.paletteStyle.name)
        }.getOrDefault(com.materialkolor.PaletteStyle.TonalSpot)
    }
    val spec = remember(appearance.colorSpec) {
        when (appearance.colorSpec) {
            OcColorSpec.Spec2025 -> ColorSpec.SpecVersion.SPEC_2025
            OcColorSpec.Spec2021 -> ColorSpec.SpecVersion.SPEC_2021
        }
    }

    /* 整套 M3 色板：30 个角色，全部由 seed 推导 */
    val scheme = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = darkTheme,
        style = style,
        specVersion = spec,
    )

    /* 同一套色板映射到 miuix 的 token，供 MIUI X 组件使用 */
    val miuixColors = remember(scheme, darkTheme) { scheme.toMiuixColors(darkTheme) }

    MiuixTheme(colors = miuixColors) {
        CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
            MaterialTheme(
                colorScheme = scheme,
                typography = if (design == DesignLanguage.Miuix) MiuixTypography else AppTypography,
                shapes = AppShapes,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides miuixColors.onBackground,
                    LocalMiuixUi provides true,
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * 品牌种子色：松烟绿。
 *
 * 全 App 唯一的色值。改这一个，52 个 token 与两套配色语言一起变。
 */
internal val OcSeedColor = Color(0xFF3F6B58)

/**
 * M3 色板 → miuix 色板。
 *
 * 语义对语义地搬，不掺任何手写色值：
 *   miuix 的 surface 对应 M3 的 surface，onBackgroundVariant 对应 onSurfaceVariant，
 *   dividerLine 对应 outlineVariant（M3 的 outline 用在列表分隔线上太重）。
 *
 * 其余 token 保留 miuix 默认值 —— 那些是本项目没用到的（比如 tertiary 系列），
 * 硬造一个对应关系只会引入不一致。
 */
private fun ColorScheme.toMiuixColors(dark: Boolean): Colors {
    val base = if (dark) miuixDark() else miuixLight()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        background = background,
        onBackground = onBackground,
        onBackgroundVariant = onSurfaceVariant,
        surface = surface,
        onSurface = onSurface,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        dividerLine = outlineVariant,
        error = error,
        onError = onError,
    )
}