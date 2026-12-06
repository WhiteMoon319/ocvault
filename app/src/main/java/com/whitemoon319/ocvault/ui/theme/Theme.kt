package com.whitemoon319.ocvault.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/* ═══════════════════════════════════════════════════════════════════════
 * 配色
 *
 * ── 为什么要把语义色写全 ──────────────────────────────────────────────
 *
 * Material3 的组件不是只读 primary/surface 两个字段的：
 *   NavigationBar        → surfaceContainer
 *   NavigationBarItem    → secondaryContainer（选中态药丸）
 *   Card                 → surfaceContainerLow
 *   TextField            → surfaceContainerHighest
 *   Switch               → primary / surfaceContainerHighest
 *   HorizontalDivider    → outlineVariant
 *
 * 上一版只给了十来个字段，其余走 lightColorScheme() 的默认基线 ——
 * 那是 Material 默认的紫色系，和这里的 Plum 不是同一个紫。于是同一个
 * 页面里能出现两种紫、三种灰。这不是审美问题，是配色没定义全。
 *
 * 现在补齐四组：surfaceContainer 五档、secondary/tertiary 全套、
 * outlineVariant、以及 surfaceTint（卡片抬高时的着色，留空会偏紫）。
 * ═══════════════════════════════════════════════════════════════════════ */

private val Plum = Color(0xFF6C5CE7)
private val Clay = Color(0xFFA2703F)      // 点缀色：时间、溯源、记录类信息

private val Light = lightColorScheme(
    primary = Plum,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7E2FF),
    onPrimaryContainer = Color(0xFF1C1240),

    secondary = Color(0xFF5F5B72),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAE6F8),
    onSecondaryContainer = Color(0xFF211D33),

    tertiary = Clay,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7E7D4),
    onTertiaryContainer = Color(0xFF33200E),

    background = Color(0xFFFBFAFD),
    onBackground = Color(0xFF14131A),

    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14131A),
    surfaceVariant = Color(0xFFEBE8F2),
    onSurfaceVariant = Color(0xFF4C4958),
    surfaceTint = Plum,

    // 五档容器色：从「比背景更白」到「比背景更暗」，卡片靠它分层
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F6FC),
    surfaceContainer = Color(0xFFF3F0F9),
    surfaceContainerHigh = Color(0xFFEDE9F4),
    surfaceContainerHighest = Color(0xFFE6E2EF),

    outline = Color(0xFF8C8899),
    outlineVariant = Color(0xFFDCD8E6),

    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),

    inverseSurface = Color(0xFF31303A),
    inverseOnSurface = Color(0xFFF3F0F7),
    inversePrimary = Color(0xFFC4BAFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB4A8FF),
    onPrimary = Color(0xFF221457),
    primaryContainer = Color(0xFF3A2E7A),
    onPrimaryContainer = Color(0xFFE7E2FF),

    secondary = Color(0xFFC5C0D8),
    onSecondary = Color(0xFF2F2B40),
    secondaryContainer = Color(0xFF3A3550),
    onSecondaryContainer = Color(0xFFEAE6F8),

    tertiary = Color(0xFFE0BC94),
    onTertiary = Color(0xFF3B2713),
    tertiaryContainer = Color(0xFF553A20),
    onTertiaryContainer = Color(0xFFF7E7D4),

    background = Color(0xFF0E0D13),
    onBackground = Color(0xFFECEAF3),

    surface = Color(0xFF17161D),
    onSurface = Color(0xFFECEAF3),
    surfaceVariant = Color(0xFF2A2735),
    onSurfaceVariant = Color(0xFFC2BDD0),
    surfaceTint = Color(0xFFB4A8FF),

    /*
     * 深色下这几档的差值必须比浅色大。
     *
     * 屏幕是黑的，10% 的亮度差在视觉上几乎不可见 ——
     * 上一版背景 #0F0E15 和卡片 #17161F 只差 8/255，
     * 卡片完全浮不起来，看起来就是「一坨深色」。
     */
    surfaceContainerLowest = Color(0xFF0A0910),
    surfaceContainerLow = Color(0xFF16151C),
    surfaceContainer = Color(0xFF1C1A24),
    surfaceContainerHigh = Color(0xFF25222F),
    surfaceContainerHighest = Color(0xFF2F2B3B),

    outline = Color(0xFF6E6981),
    outlineVariant = Color(0xFF3A3550),

    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),

    inverseSurface = Color(0xFFECEAF3),
    inverseOnSurface = Color(0xFF31303A),
    inversePrimary = Color(0xFF6C5CE7),
)

/* ═══════════════════════════════════════════════════════════════════════
 * 形状：只留四档
 *
 * 上一版各处手写 RoundedCornerShape(6/10/12/14/16/18/20)，七种圆角
 * 摆在一起就没有「系统感」。收敛成四档，全部走 MaterialTheme.shapes。
 * ═══════════════════════════════════════════════════════════════════════ */

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),    // 小胶囊、标签、色块
    small = RoundedCornerShape(10.dp),        // 输入框、按钮
    medium = RoundedCornerShape(16.dp),       // 卡片
    large = RoundedCornerShape(22.dp),        // 大卡、面板、对话框
    extraLarge = RoundedCornerShape(28.dp),   // 底部面板
)

/* ═══════════════════════════════════════════════════════════════════════
 * 字号
 *
 * 中文字形比拉丁字母矮且密，行高按 1.5 倍给，默认 1.2 会挤成一团。
 *
 * 新增 headlineSmall(22sp) 专门给 TopAppBar：原来页面标题用的是
 * headlineMedium(26sp)，在 64dp 高的顶栏里又大又重，像把标题硬塞进去。
 * ═══════════════════════════════════════════════════════════════════════ */

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 27.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold),

    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),

    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),

    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/**
 * 间距只用这四档。
 *
 * 上一版从 2dp 到 40dp 有十二种间距，随机组合出来的结果就是「排版散」。
 */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

/**
 * 卡片统一用这个高度系数，避免每张卡各写各的 padding。
 */
object CardStyle {
    val padding = 14.dp
    val gap = 10.dp
}

@Composable
fun OcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) Dark else Light
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // 状态栏图标颜色跟着主题走，否则深色背景下看不见时间
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    // 动态取色留着以后接：Android 12+ 可以用壁纸色，但在小米上
    // 会把 Plum 换掉，档案类应用反而失去辨识度，所以默认不开。
    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}