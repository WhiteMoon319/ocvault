package com.whitemoon319.ocvault.ui.theme

import com.whitemoon319.ocvault.ui.theme.design.DarkStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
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
 * miuix 自己的文字档位。
 *
 * 不传的话用的是 miuix 官方默认，其中 `Main` = 17sp、`Button` = 17sp ——
 * 那是拉丁字母下的取值。中文方块字的视觉面积约为同字号英文的 1.6~1.8 倍，
 * 17sp 的中文正文明显偏大，和 M3 侧 bodyLarge 16sp 也对不上。
 *
 * 这里按 MiuixTypography 逐档对齐，行高统一取 1.25（中文舒适下沿，
 * 西文的 1.5 会让中文行间过松，控件也会被行高顶高）。
 */
private val AppMiuixTextStyles = top.yukonga.miuix.kmp.theme.TextStyles(
    /* 正文主档：与 MiuixTypography.bodyLarge(16sp) 对齐 */
    main = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
    /* 长正文：同样 16sp，行高略松一点便于阅读 */
    paragraph = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    body1 = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
    body2 = TextStyle(fontSize = 14.sp, lineHeight = 18.sp),
    /* 按钮档：与 titleSmall(14sp) 对齐，不再是 17sp */
    button = TextStyle(fontSize = 14.sp, lineHeight = 18.sp),
    footnote1 = TextStyle(fontSize = 13.sp, lineHeight = 16.sp),
    footnote2 = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
    headline1 = TextStyle(fontSize = 17.sp, lineHeight = 21.sp),
    headline2 = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
    subtitle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp),
    title1 = TextStyle(fontSize = 32.sp, lineHeight = 38.sp),
    title2 = TextStyle(fontSize = 24.sp, lineHeight = 29.sp),
    title3 = TextStyle(fontSize = 20.sp, lineHeight = 24.sp),
    title4 = TextStyle(fontSize = 18.sp, lineHeight = 22.sp),
)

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

    val miuix = design == DesignLanguage.Miuix
    val options by Design.paper.collectAsStateWithLifecycle()
    val scheme = if (miuix) miuixPalette(appearance, darkTheme) else remember(darkTheme) { paperPalette(darkTheme) }

    /* 同一套色板映射到 miuix 的 token，供 MIUI X 组件使用 */
    val miuixColors = remember(scheme, darkTheme) { scheme.toMiuixColors(darkTheme) }

    MiuixTheme(colors = miuixColors, textStyles = AppMiuixTextStyles) {
        CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
            MaterialTheme(
                colorScheme = scheme,
                typography = if (miuix) MiuixTypography else PaperType,
                shapes = if (miuix) AppShapes else PaperShapes,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides miuixColors.onBackground,
                    LocalMiuixUi provides miuix,
                    LocalPaper provides options.takeUnless { miuix },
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
 * MIUI X 未指定主题色时使用。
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

        /*
         * 下面这些之前没映射，靠 base.copy 保留 miuix 默认值 ——
         * 也就是不跟随主题种子色，换色之后这些控件颜色不变。
         */

        /* miuix 的「普通按钮」默认背景就是 secondaryVariant */
        secondaryVariant = secondaryContainer,
        onSecondaryVariant = onSecondaryContainer,
        secondaryContainerVariant = surfaceContainerHigh,
        onSecondaryContainerVariant = onSurfaceVariant,

        primaryVariant = primaryContainer,
        onPrimaryVariant = onPrimaryContainer,

        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        tertiaryContainerVariant = tertiaryContainer,

        surfaceVariant = surfaceVariant,
        onSurfaceSecondary = onSurfaceVariant,
        onSurfaceVariantSummary = onSurfaceVariant,
        onSurfaceVariantActions = onSurfaceVariant,
        onSurfaceContainer = onSurface,
        onSurfaceContainerVariant = onSurfaceVariant,
        onSurfaceContainerHigh = onSurface,
        onSurfaceContainerHighest = onSurface,

        /* 禁用态：M3 没有独立 token，按 Material 惯例用 38% 透明度 */
        disabledPrimary = primary.copy(alpha = 0.38f),
        disabledOnPrimary = onPrimary.copy(alpha = 0.38f),
        disabledPrimaryButton = primary.copy(alpha = 0.38f),
        disabledOnPrimaryButton = onPrimary.copy(alpha = 0.38f),
        disabledPrimarySlider = primary.copy(alpha = 0.38f),
        disabledSecondary = secondary.copy(alpha = 0.38f),
        disabledOnSecondary = onSecondary.copy(alpha = 0.38f),
        disabledSecondaryVariant = secondaryContainer.copy(alpha = 0.38f),
        disabledOnSecondaryVariant = onSecondaryContainer.copy(alpha = 0.38f),
        disabledOnSurface = onSurface.copy(alpha = 0.38f),

        /* 弹窗压暗层，取 M3 的 scrim */
        windowDimming = scrim.copy(alpha = 0.32f),
    )
}

/**
 * 纯黑深色下的表面阶梯。
 *
 * 数值不是随手取的：Material 的 surfaceContainer 系列本身是「在 surface 上
 * 叠加不同比例的主色/中性色」得到的，明度差大约 6~8%。纯黑时上界压到 0x1F
 * 是为了让最高一档浮层（下拉菜单、对话框）与纯黑背景仍有可见的边界，
 * 又不至于亮到破坏「纯黑」的观感。
 */
private fun ColorScheme.withBlackSurfaces(): ColorScheme = copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFF1F1F1F),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2A2A),
)

@Composable
private fun miuixPalette(appearance: com.whitemoon319.ocvault.ui.theme.design.AppearanceState, darkTheme: Boolean): ColorScheme {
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
    val baseScheme = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = darkTheme,
        style = style,
        specVersion = spec,
    )
    /*
     * 纯黑深色：把背景与表面一档压到 #000。
     *
     * 只改 background / surface 是不够的 —— 卡片用的是 surfaceContainer，
     * chip 用的是 surfaceVariant，miuix 的浮层用的是 surfaceContainerHigh。
     * 这几档一起压，整屏才真的是黑的；压成一档会让卡片边界消失，
     * 所以留出 0x00 → 0x1F 的阶梯，层级仍然靠明度差表达。
     */
    return remember(baseScheme, darkTheme, appearance.darkStyle) {
        if (darkTheme && appearance.darkStyle == DarkStyle.Black) baseScheme.withBlackSurfaces()
        else baseScheme
    }
}
