package com.whitemoon319.ocvault.ui.theme

import android.app.Activity
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/* ═════════════════════════════════════════════════════════════════════════
 * 设计来源
 *
 * 这一版参考 Aliothmoon/MAA-Meow（Kotlin + Compose 的成熟开源项目）的主题
 * 做法，照着它踩过的坑改了四件事：
 *
 *   1. 中性色用「暖灰」而不是「冷白/纯灰」。底色 #F7F5F2 偏一点黄，像纸，
 *      比 #FFFFFF 柔和；深色 #131211 也是暖炭而不是蓝黑。
 *   2. surfaceContainer 五档 + surfaceDim/Bright 全部写死。M3 组件读不到会
 *      回退成 Material 默认紫色系 —— 这是上一版「同一屏两种紫」的根因。
 *   3. surfaceTint 指向 surface 本身，不指向 primary。M3 会用 surfaceTint
 *      给抬高的表面叠色，指向 primary 会把卡片染成紫的、越叠越脏。
 *   4. 全局关掉 M3 的 ripple（水波纹）。点击时一片发亮的涟漪是这个时代
 *      最廉价的设计语言之一，深色下尤其脏。
 * ═════════════════════════════════════════════════════════════════════════ */

/* ─────────────────────── 中性色：暖纸 ─────────────────────── */

private val LightBackground = Color(0xFFF7F5F1)
private val LightSurface = Color(0xFFFCFAF7)
private val LightSurfaceVariant = Color(0xFFE9E5DF)
private val LightOnSurface = Color(0xFF1A1917)
private val LightOnSurfaceVariant = Color(0xFF7A756F)
private val LightOutline = Color(0xFFC8C3BC)

private val DarkBackground = Color(0xFF131211)
private val DarkSurface = Color(0xFF1D1B19)
private val DarkSurfaceVariant = Color(0xFF2C2926)
private val DarkOnSurface = Color(0xFFF2F0EC)
private val DarkOnSurfaceVariant = Color(0xFFA19B95)
private val DarkOutline = Color(0xFF3B3834)

/**
 * 五档容器色。
 *
 * 「不补全会回退成 M3 默认紫色」—— 这是上一版最要命的问题：
 * NavigationBar 读 surfaceContainer、Card 读 surfaceContainerLow、
 * TextField 读 surfaceContainerHighest，全都没定义，于是各自取到
 * Material 默认基线，出现两种紫、三种灰。
 */
private class Tones(
    val lowest: Color,
    val low: Color,
    val container: Color,
    val high: Color,
    val highest: Color,
    val dim: Color,
    val bright: Color,
)

private val LightTones = Tones(
    lowest = Color(0xFFFFFFFF),
    low = LightSurface,
    container = Color(0xFFF3F0EB),
    high = Color(0xFFEEEBE5),
    highest = LightSurfaceVariant,
    dim = Color(0xFFE3DFD9),
    bright = LightSurface,
)

private val DarkTones = Tones(
    lowest = Color(0xFF0E0D0C),
    low = DarkSurface,
    container = Color(0xFF232120),
    high = Color(0xFF292725),
    highest = DarkSurfaceVariant,
    dim = DarkBackground,
    bright = DarkOutline,
)

/* ─────────────────────── 强调色 ─────────────────────── */

// 主色：松烟绿。暖纸底上一点青，像旧宣纸上压着的墨，不抢内容。
// 之前用的是紫 #6C5AE0 —— 冷色压在暖底上发脏，而且任何"紫"在
// Android 上都会让人先想到 Material 的默认色板。
private val Moss = Color(0xFF3F6B58)
private val MossDark = Color(0xFF8FCFAF)
// 第二个强调色：赭石。给「时间 / 溯源 / 记录」这类信息用，
// 不引入第三种色相，只做亮度区分
private val Clay = Color(0xFF9C6B3F)
private val ClayDark = Color(0xFFD9B68E)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Moss,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E8DE),
    onPrimaryContainer = Color(0xFF10301F),

    secondary = LightOnSurfaceVariant,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightOnSurface,

    tertiary = Clay,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF6E7D6),
    onTertiaryContainer = Color(0xFF35200E),

    background = LightBackground,
    onBackground = LightOnSurface,

    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceTint = LightSurface,

    outline = LightOutline,
    outlineVariant = LightSurfaceVariant,

    error = Color(0xFFCC3B33),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),

    inversePrimary = MossDark,
    inverseSurface = Color(0xFF31302C),
    inverseOnSurface = Color(0xFFF4F1EC),

    surfaceBright = LightTones.bright,
    surfaceDim = LightTones.dim,
    surfaceContainerLowest = LightTones.lowest,
    surfaceContainerLow = LightTones.low,
    surfaceContainer = LightTones.container,
    surfaceContainerHigh = LightTones.high,
    surfaceContainerHighest = LightTones.highest,
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = MossDark,
    onPrimary = Color(0xFF1C1145),
    primaryContainer = Color(0xFF2A4C3D),
    onPrimaryContainer = Color(0xFFD8E8DE),

    secondary = DarkOnSurfaceVariant,
    onSecondary = Color(0xFF2A2724),
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,

    tertiary = ClayDark,
    onTertiary = Color(0xFF3A2412),
    tertiaryContainer = Color(0xFF55371C),
    onTertiaryContainer = Color(0xFFF6E7D6),

    background = DarkBackground,
    onBackground = DarkOnSurface,

    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceTint = DarkSurface,

    outline = DarkOutline,
    outlineVariant = DarkSurfaceVariant,

    error = Color(0xFFFF6B60),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),

    inversePrimary = Moss,
    inverseSurface = Color(0xFFF2F0EC),
    inverseOnSurface = Color(0xFF31302C),

    surfaceBright = DarkTones.bright,
    surfaceDim = DarkTones.dim,
    surfaceContainerLowest = DarkTones.lowest,
    surfaceContainerLow = DarkTones.low,
    surfaceContainer = DarkTones.container,
    surfaceContainerHigh = DarkTones.high,
    surfaceContainerHighest = DarkTones.highest,
)

/* ─────────────────────── 形状 ─────────────────────── */

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),    // 小标签、色块
    small = RoundedCornerShape(10.dp),        // 输入框、按钮
    medium = RoundedCornerShape(14.dp),       // 卡片
    large = RoundedCornerShape(14.dp),        // 大卡（与卡片同圆角，避免同屏两种卡片）
    extraLarge = RoundedCornerShape(22.dp),   // 底部面板、对话框
)

/* ─────────────────────── 排版 ─────────────────────── */

/**
 * 中文字形矮而密，行高压到 1.25 左右就够；再大反而松。
 *
 * 顶栏标题 22sp（headlineMedium），页面内小标题 20sp。之前的 26sp
 * 塞进 64dp 的 TopAppBar 里又大又重。
 */
private val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),

    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),

    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),

    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

/* ─────────────────────── 间距与尺寸令牌 ─────────────────────── */

object Spacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp

    /** 列表左右留白 */
    val listHorizontal: Dp = 16.dp
    /** 列表项之间 */
    val listItemVertical: Dp = 10.dp
    /** 分区之间 */
    val sectionGap: Dp = 20.dp
}

object Radius {
    val card: Dp = 14.dp
    val button: Dp = 10.dp
    val pill: Dp = 20.dp
    val inner: Dp = 8.dp
}

object Separator {
    val thickness: Dp = 0.5.dp
    val inset: Dp = 16.dp
}

/** 文字不透明度档位，替代到处手写的 alpha */
object Alphas {
    const val DISABLED = 0.38f
    const val SECONDARY = 0.60f
    const val MEDIUM = 0.74f
}

/* ─────────────────────── 关掉水波纹 ─────────────────────── */

/**
 * 无涟漪的 Indication。
 *
 * M3 默认点击效果是一圈发亮的涟漪，在深色背景上像一层油，而且列表里
 * 每个可点项都有 —— 这是「廉价感」的主要来源之一。关掉之后靠卡片的
 * 背景色分级来表达层级，而不是靠动效。
 *
 * 注意：这是**全局**的（通过 LocalIndication），所以 Button 也没有
 * 涟漪了。如果需要局部恢复，在那一层重新 provides 默认值即可。
 */
private object NoIndication : IndicationNodeFactory {
    private class NoIndicationNode : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
            drawContent()
        }
    }

    override fun create(interactionSource: InteractionSource): DelegatableNode = NoIndicationNode()
    override fun hashCode(): Int = -1
    override fun equals(other: Any?): Boolean = other === this
}

@Composable
fun OcTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    CompositionLocalProvider(LocalIndication provides NoIndication) {
        MaterialTheme(
            colorScheme = colors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}