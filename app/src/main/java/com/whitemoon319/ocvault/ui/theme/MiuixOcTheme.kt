package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/**
 * MIUI X 主题。和 [OcTheme] 的 Material 3 分支**并列**，不是套在它里面。
 *
 * ── 结构照 SukiSU-Nova ──────────────────────────────────────
 *
 * 它的 `KernelSUTheme(uiMode)` 是一个 when：
 *
 *     UiMode.Miuix    -> MiuixKernelSUTheme → MiuixTheme(ThemeController(...))
 *     UiMode.Material -> MaterialKernelSUTheme → MaterialTheme(...)
 *
 * 两条路各自独立，互不嵌套。这一点很关键：如果把 miuix 套在 M3 里面
 * （或反过来），两套色板会同时存在，miuix 组件读到 miuix 的色、
 * M3 组件读到 M3 的色，屏幕上一半蓝一半绿。
 *
 * ── 色板怎么来 ──────────────────────────────────────────────
 *
 * SukiSU 用 `ThemeController` 让 miuix 内部的 material-color-utilities
 * 从**一个种子色**推导 52 个 token。这里同样：种子色是本项目的松烟绿，
 * 调色风格用 TonalSpot（MIUI 自己的默认，也是 SukiSU 的默认）。
 *
 * 不用脉动取色（Monet）：本项目的配色是品牌的一部分，跟着壁纸变会让
 * 「松烟绿 + 暖纸」这套东西失去意义。
 *
 * ── 为什么还要给 M3 组件准备一份色板 ────────────────────────
 *
 * 项目里存量界面（文章、时间轴、关系图…）全是 M3 组件写的，它们读的是
 * `MaterialTheme.colorScheme`。一次性全换成 miuix 组件不现实，所以
 * MIUI X 模式下仍提供一层 MaterialTheme —— 但**颜色从 miuix 色板映射**，
 * 于是新组件（miuix）和老组件（M3）用的是同一套颜色，不会打架。
 *
 * 随着组件逐个替换，这一层映射会越来越不重要，最终可以去掉。
 */
@Composable
fun MiuixOcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val controller = ThemeController(
        colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
        keyColor = OcSeedColor,
        paletteStyle = ThemePaletteStyle.TonalSpot,
        isDark = darkTheme,
    )

    MiuixTheme(controller = controller) {
        val miuixColors = MiuixTheme.colorScheme
        /*
         * miuix 有自己的 LocalContentColor（不是 M3 的那个）。
         * 不提供的话，miuix 的 Text / Icon 拿不到当前内容色，
         * 在深色容器里会显示成黑色字。
         */
        CompositionLocalProvider(
            LocalContentColor provides miuixColors.onBackground,
            /* 适配层靠这个布尔分派到 miuix 组件 */
            LocalMiuixUi provides true,
        ) {
            MaterialTheme(
                colorScheme = miuixColors.toMaterial3(darkTheme),
                typography = AppTypography,
                shapes = AppShapes,
                content = content,
            )
        }
    }
}

/**
 * 整套 App 的种子色：松烟绿。
 *
 * 和 Material 3 分支里的 `Moss` 是同一个值 —— 两套设计语言共用品牌色，
 * 差异体现在圆角、间距、控件形态和字号上，而不是「换个颜色叫另一套设计」。
 */
internal val OcSeedColor = Color(0xFF3F6B58)

/**
 * miuix 色板 → M3 色板。
 *
 * 只映射**实际被用到**的那些 token。全量映射没有意义：M3 有几十个
 * token，其中一半本项目从没读过（surfaceTint、inverseSurface 之类），
 * 映射了也是死代码，还会让人误以为「已经完整对齐」。
 *
 * 映射原则是「语义对语义」，不是「字段对字段」：
 *   - miuix 的 surface 对应 M3 的 surface（卡片底）
 *   - miuix 的 surfaceContainer 对应 M3 的 surfaceContainer（面板）
 *   - miuix 的 onBackgroundVariant 对应 M3 的 onSurfaceVariant（次要文字）
 *   - miuix 的 dividerLine 对应 M3 的 outlineVariant（分隔线）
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
        /* 分隔线用最弱的那一档，M3 的 outline 在列表里太重 */
        outlineVariant = dividerLine,

        surfaceTint = surface,
    )
}