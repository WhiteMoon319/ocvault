package com.whitemoon319.ocvault.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
 * MIUI X 用的排版：字号不动，只压行高。
 *
 * 字号是产品设计的一部分（正文 15sp、标题 20sp…），这里不碰。变的只有行距：
 * miuix 自己的 TextStyles 是 `lineHeight = 1.2f.em`（见上游 TextStyles.kt 的
 * Paragraph），而项目原来普遍在 1.4~1.47。
 *
 * 多出来那 4~5sp 会把控件一起撑高 —— `OcAssistChip` 的 `heightIn(min = 32.dp)`
 * 被 22sp 的行高顶到 38dp，列表项同理。视觉上就是「整体偏大、间距松散」，
 * 但其实字号一点没大，是行距在占地方。
 *
 * 1.25 是中文的舒适下沿：汉字没有西文的升降部，可以比西文紧，再紧会粘。
 */
internal val MiuixTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 35.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

/* ─────────────────────── 间距与尺寸令牌 ─────────────────────── */

object Spacing {
    val xs: Dp = 4.dp
    /**
     * 半档：图标与文字之间、标签内部的小间隙。
     *
     * 比 [xs] 松、比 [sm] 紧。这一档不能并到 4 或 8 —— 并到 4 图标会贴住
     * 文字，并到 8 又显得松散。之前这个值在全项目手写了 34 次。
     */
    val tight: Dp = 6.dp
    val sm: Dp = 8.dp
    /**
     * 半档：紧凑列表行的上下留白。
     *
     * 比 [sm] 松、比 [md] 紧。之前手写了 27 次，和 [listItemVertical]
     * 数值相同但语义更宽（listItemVertical 专指列表项之间）。
     */
    val snug: Dp = 10.dp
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
    /**
     * 列表底部给悬浮按钮让出的高度。
     *
     * 96 和 100 都出现过，都是「别让 FAB 盖住最后一行」，没有理由差 4dp。
     */
    val fabClearance: Dp = 96.dp
}

/**
 * 圆角档位。
 *
 * 与 [MaterialTheme.shapes] 是**同一套**，不是两套：
 *     inner  = 8dp  = Shapes.extraSmall（小标签、色块）
 *     button = 10dp = Shapes.small     （输入框、按钮）
 *     card   = 14dp = Shapes.medium    （卡片）
 *     pill   = 20dp = 胶囊，比 extraLarge(22) 略紧，用于 chip / 标签条
 *     menu   = 16dp = 下拉浮层，比 card 大一圈以拉开层级
 *
 * 之前这些值散在各处手写（2/3/6/8/10/12/14/16/18/22/24 一共 13 种），
 * 同一个 App 里没有两块圆角是一样的。改组件时请一律引用这里。
 */
object Radius {
    val card: Dp = 14.dp
    val button: Dp = 10.dp
    val pill: Dp = 20.dp
    val inner: Dp = 8.dp
    val menu: Dp = 16.dp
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

/** 副标题 / 次要文字这类前景色的透明度档位，与 MAA-Meow 的 `MaaThemeAlphas` 对齐 —— 见上方 [Alphas] */

/** 主界面自定义背景启用时，卡片 / 表面的默认不透明度（玻璃拟态）。 */
const val GLASS_SURFACE_ALPHA = 0.82f

/**
 * 生成玻璃版配色。
 *
 * ── 为什么要改整套配色，而不是在卡片上贴透明度 ───────────────
 *
 * 这个 App 的每一屏都是 `Scaffold(containerColor = colorScheme.background)`，
 * 卡片是 `colorScheme.surface`，对话框是 `surfaceContainerHigh`……
 * 如果在卡片里各自涂一层半透明，那 ① 每一处都得想起涂，漏一处就是一块砖；
 * ② `background` 仍然不透明，背景图被整片盖住，功能等于没做。
 *
 * 换配色是一处改动、全局生效：`background` 置透明让图露出来，surface 族
 * 统一降到 0.82 让卡片像蒙了一层玻璃，而 `on*` 前景色**保持不透明** ——
 * 它们的职责就是文字可读性，跟着变透明只会让人看不清。
 *
 * 做法照抄 Aliothmoon/MAA-Meow 的 `ColorScheme.toGlass()`：九档 surface 全部
 * 降到 0.82，一档都不留。
 *
 * ── 那对话框怎么办（它们会变成半透明）──────────────────────────
 *
 * 靠 [OpaqueTheme]。MAA 的做法是：弹窗在独立窗口里，看不见主界面那张图，
 * 所以用半透明配色会透出窗口底色 —— 于是每个弹窗都包一层 [OpaqueTheme]
 * 换回不透明配色。本项目也照这个来：所有 `AlertDialog` 调用都包了
 * [OpaqueTheme]（见 `ui/components/DesignSystem.kt` 顶部的说明）。
 */
fun ColorScheme.toGlass(surfaceAlpha: Float = GLASS_SURFACE_ALPHA): ColorScheme = copy(
    background = Color.Transparent,
    surface = surface.copy(alpha = surfaceAlpha),
    surfaceVariant = surfaceVariant.copy(alpha = surfaceAlpha),
    surfaceBright = surfaceBright.copy(alpha = surfaceAlpha),
    surfaceDim = surfaceDim.copy(alpha = surfaceAlpha),
    surfaceContainer = surfaceContainer.copy(alpha = surfaceAlpha),
    surfaceContainerLowest = surfaceContainerLowest.copy(alpha = surfaceAlpha),
    surfaceContainerLow = surfaceContainerLow.copy(alpha = surfaceAlpha),
    surfaceContainerHigh = surfaceContainerHigh.copy(alpha = surfaceAlpha),
    surfaceContainerHighest = surfaceContainerHighest.copy(alpha = surfaceAlpha),
)

/**
 * 玻璃生效前的那套「不透明配色」。
 *
 * 弹窗是独立窗口、不共享主界面的背景图 —— 用半透明配色会透出它后面的
 * 窗口底色，看上去像没画完。[OpaqueTheme] 靠它把弹窗临时换回不透明。
 */
val LocalOpaqueColorScheme = staticCompositionLocalOf<ColorScheme?> { null }

/** 系统「移除动画」开关。为真时不启用背景视差（同 MAA-Meow 的 `LocalReduceMotion`） */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * 以指定配色应用 MaterialTheme，**沿用当前的排版与形状**，并把内容色同步成
 * `scheme.onSurface`。
 *
 * ── 为什么不能直接写 `MaterialTheme(colorScheme = scheme) { ... }` ──────────
 *
 * 那样会连带把 typography / shapes 重置成 M3 的默认值 —— 本项目在 [OcTheme]
 * 里定过 当前设计语言的排版和形状，
 * 一旦在某个中间层裸调 MaterialTheme，它们就全没了。症状不是报错，而是「字忽然
 * 变大、圆角忽然变圆」，而且只在这一屏出现，很难想到根因在换配色的那一行。
 *
 * 另外 `LocalContentColor` 不会跟着 colorScheme 走：它只在 `Surface` 具体算出
 * contentColor 时才更新。换配色后不同步它，文字会维持旧配色下的前景色 —— 深色
 * 主题切玻璃时尤其明显（字压在背景图上，颜色却还是原来那套）。
 *
 * 这个包装对齐 MAA-Meow 的 `ProvideColorScheme`（`theme/Theme.kt`）。
 */
@Composable
fun ProvideColorScheme(scheme: ColorScheme, content: @Composable () -> Unit) {
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}

/**
 * 在玻璃作用域里恢复不透明配色。
 *
 * 不在玻璃作用域时（[LocalOpaqueColorScheme] 为空，或与当前配色是同一个）
 * 原样透传，没有副作用，所以可以无条件包在任何弹窗外面。
 */
@Composable
fun OpaqueTheme(content: @Composable () -> Unit) {
    val opaque = LocalOpaqueColorScheme.current
    if (opaque == null || opaque === MaterialTheme.colorScheme) {
        content()
    } else {
        ProvideColorScheme(opaque, content)
    }
}

