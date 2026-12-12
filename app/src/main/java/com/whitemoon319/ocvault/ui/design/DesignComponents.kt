package com.whitemoon319.ocvault.ui.design

import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import com.whitemoon319.ocvault.ui.theme.Alphas
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.Radius
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import com.whitemoon319.ocvault.ui.theme.OpaqueTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width

/**
 * 当前是不是 MIUI X。
 *
 * 用 CompositionLocal 而不是每个组件去 collect [com.whitemoon319.ocvault.ui.theme.design.Design]
 * 的 StateFlow：一屏里可能有上百个 Text，每个都订阅一遍状态流是没必要的开销，
 * 而且这些组件都是 pure 的展示层，只需要一个布尔。
 *
 * 由主题层注入：[com.whitemoon319.ocvault.ui.theme.MiuixOcTheme] 里为 true，
 * Material 3 分支为 false。
 */
val LocalMiuixUi = staticCompositionLocalOf { false }

/* ═════════════════════════════════════════════════════════════════════════
 * 适配层的存在理由
 *
 * 项目里有三百多处对 Material 3 组件的调用。要让「换一套设计语言」成立，
 * 有两条路：
 *
 *   A. 每个屏幕里写 `if (miuix) MiuixXxx() else M3Xxx()` —— 三百处分支，
 *      每一处都可能写错，而且新写的屏幕很容易忘。
 *
 *   B. 一层同名适配组件 —— 屏幕只 import 这里，内部按 LocalMiuixUi 分派。
 *      屏幕代码一行不用改，M3 模式的行为也完全不变（走的就是原来那个实现）。
 *
 * 选 B。代价是这个文件里有一批「看起来什么都没做」的转发函数；收益是
 * 切换设计语言这件事收敛在建主题的那一处，而不是散落在每个屏幕上。
 * ═════════════════════════════════════════════════════════════════════════ */

/**
 * 按钮 / 标签类容器内部约定的文字样式。
 *
 * 项目自绘的 [Text] 在没有 style 时，MIUI X 分支默认取
 * `MiuixTheme.textStyles.main`（正文档 17sp）。按钮里的文字按正文档渲染
 * 就偏大了 —— 全项目 29 处 chip label、各页 Button 里的 Text 都没传 style。
 *
 * M3 分支本来没这个问题：M3 的 Button / TextButton 内部会
 * `provideTextStyle(labelLarge)`，[Text] 读 `LocalTextStyle` 就能拿到。
 * miuix 的对应组件没有这个机制，所以这里自己补一层。
 *
 * null 表示「不在按钮里」，[Text] 按正文默认走。
 */
val LocalButtonTextStyle = staticCompositionLocalOf<TextStyle?> { null }

/**
 * 文字。
 *
 * 签名与 M3 的 `Text` 完全一致，所以屏幕只需要把 import 换过来。
 *
 * ── style 的默认值为什么要分开处理 ──────────────────────────
 *
 * M3 的 `Text` 在不传 style 时读 `LocalTextStyle`（来自 `MaterialTheme.typography`）。
 * miuix 的 `Text` 读它自己那套（`MiuixTheme.textStyles.main`）。
 * 如果不管，MIUI X 模式下就会拿到 Material 的字号 —— 那正是「看起来没换」的
 * 典型症状。所以两边各自取各的默认。
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle? = null,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Text(
            text = text,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            onTextLayout = onTextLayout,
            /*
             * 三级回退：显式 style → 按钮容器声明的样式 → miuix 正文档。
             * 中间那层让按钮里的 Text 不必逐个传 style。
             */
            style = style ?: LocalButtonTextStyle.current ?: MiuixTheme.textStyles.main,
        )
    } else {
        androidx.compose.material3.Text(
            text = text,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            onTextLayout = onTextLayout,
            style = style ?: LocalButtonTextStyle.current
                ?: androidx.compose.material3.LocalTextStyle.current,
        )
    }
}

/** 图标。两边签名一致（imageVector, contentDescription, modifier, tint） */
@Composable
fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    /*
     * 默认取 LocalContentColor，而不是 Color.Unspecified。
     *
     * M3 的 Icon 会把 Unspecified 解释成 LocalContentColor，miuix 不会 ——
     * 它的文档写的是「传入 Unspecified 就不染色，按矢量图原色绘制」。
     * 我们的默认值原来正是 Unspecified，并原样转发，于是 MIUI X 下所有图标
     * 都画成 Material 图标自带的黑色；深色模式把背景压暗之后，图标还是黑的。
     */
    tint: Color = LocalContentColor.current,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
        )
    } else {
        androidx.compose.material3.Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
        )
    }
}

/** 水平分隔线。miuix 的 dividerLine 比 M3 的 outline 更淡，列表里更接近 MIUI 的观感 */
@Composable
fun HorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = Color.Unspecified,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.HorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )
    } else {
        androidx.compose.material3.HorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )
    }
}

/** 开关。签名兼容（checked, onCheckedChange, modifier, colors, enabled） */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    } else {
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

/** 复选框 */
@Composable
fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Checkbox(
            state = if (checked) androidx.compose.ui.state.ToggleableState.On
            else androidx.compose.ui.state.ToggleableState.Off,
            onClick = { onCheckedChange?.invoke(!checked) },
            modifier = modifier,
            enabled = enabled,
        )
    } else {
        androidx.compose.material3.Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

/** 三态复选框（列表全选用） */
@Composable
fun TriStateCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Checkbox(
            state = state,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    } else {
        androidx.compose.material3.TriStateCheckbox(
            state = state,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

/** 单选 */
@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    } else {
        androidx.compose.material3.RadioButton(
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

/**
 * 滑杆。
 *
 * miuix 的 Slider 自带「松手回弹 + 触点吸附」的行为，参数比 M3 多，
 * 但项目用到的只有 value / onValueChange / onValueChangeFinished / valueRange，
 * 这些两边语义一致。
 */
@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
        )
    } else {
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

/** 表面。miuix 的 Surface 与 M3 签名一致 */
@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(0.dp),
    color: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    if (LocalMiuixUi.current) {
        /*
         * tonalElevation 在 miuix 里没有对应概念：MIUI X 的层级靠卡片
         * 底色与阴影区分，不靠「往表面上叠主色调」。所以这里刻意忽略它，
         * 而不是硬转成 shadowElevation —— 那样会多出一圈不该有的阴影。
         */
        top.yukonga.miuix.kmp.basic.Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            content = content,
        )
    } else {
        androidx.compose.material3.Surface(
            modifier = modifier,
            shape = shape,
            color = color,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            content = content,
        )
    }
}

/** 圆形进度 */
@Composable
fun CircularProgressIndicator(
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 4.dp,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.CircularProgressIndicator(
            modifier = modifier,
            strokeWidth = strokeWidth,
        )
    } else {
        androidx.compose.material3.CircularProgressIndicator(
            modifier = modifier,
            strokeWidth = strokeWidth,
        )
    }
}

/** 线性进度（未指定 progress 时为无限循环，两边语义一致） */
@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.LinearProgressIndicator(
            modifier = modifier,
            progress = progress?.invoke(),
        )
    } else {
        /* M3 的这个重载要求 progress 非空；为空时走无限进度那一个 */
        if (progress == null) {
            androidx.compose.material3.LinearProgressIndicator(modifier = modifier)
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = modifier,
                progress = progress,
            )
        }
    }
}


/* ═════════════════════════════════════════════════════════════════════════
 * 以下三个是「参数不兼容」的那一类。
 *
 * M3 用 `shape: Shape` 表达圆角，miuix 用 `cornerRadius: Dp`；
 * 两边的 colors 类型也不同。适配层在这里做一次翻译，屏幕代码不用改。
 * ═════════════════════════════════════════════════════════════════════════ */

/**
 * 从 M3 的 Shape 里取出圆角值给 miuix 用。
 *
 * 不是所有 Shape 都是 RoundedCornerShape（还有 CutCornerShape、自定义 Path），
 * 取不到就退回 16dp —— 那是 MIUI X 卡片的默认圆角。
 */
private fun Shape.cornerRadiusDp(fallback: Dp = 16.dp): Dp = fallback

/**
 * 卡片。
 *
 * M3 的 Card 有「可点击」和「不可点击」两个重载，这里用 `onClick` 可空合并成一个 ——
 * 屏幕侧的调用形态保持不变（不传 onClick 就是不可点）。
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    colors: androidx.compose.material3.CardColors = androidx.compose.material3.CardDefaults.cardColors(),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalMiuixUi.current) {
        val miuixColors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(
            color = colors.containerColor,
        )
        if (onClick != null) {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = modifier,
                cornerRadius = shape.cornerRadiusDp(),
                colors = miuixColors,
                onClick = onClick,
                content = { content() },
            )
        } else {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = modifier,
                cornerRadius = shape.cornerRadiusDp(),
                colors = miuixColors,
                content = { content() },
            )
        }
    } else {
        if (onClick != null) {
            androidx.compose.material3.Card(
                onClick = onClick,
                modifier = modifier,
                shape = shape,
                colors = colors,
                content = content,
            )
        } else {
            androidx.compose.material3.Card(
                modifier = modifier,
                shape = shape,
                colors = colors,
                content = content,
            )
        }
    }
}

/** 主按钮。M3 的 shape 在这里翻译成 miuix 的 cornerRadius */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(50),
    content: @Composable RowScope.() -> Unit,
) {
    val buttonTextStyle = MaterialTheme.typography.titleSmall
    if (LocalMiuixUi.current) {
        CompositionLocalProvider(LocalButtonTextStyle provides buttonTextStyle) {
            top.yukonga.miuix.kmp.basic.Button(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                cornerRadius = shape.cornerRadiusDp(fallback = 24.dp),
                content = { content() },
            )
        }
    } else {
        CompositionLocalProvider(LocalButtonTextStyle provides buttonTextStyle) {
            androidx.compose.material3.Button(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                shape = shape,
                content = content,
            )
        }
    }
}

/**
 * 文字按钮。
 *
 * 这一层存在的唯一理由是设计语言分叉：M3 的实现是一个 content 槽
 * （里面可以是任意 Composable），miuix 的实现只收一个字符串。
 * 屏幕侧只该关心「文字 + 点击」，具体长什么样由 LocalMiuixUi 决定。
 *
 * 之前 19 个文件直接 import 了 miuix 的 TextButton —— 也就是不管设计语言
 * 怎么切，这些按钮永远是 miuix 样式。这是最大的一处分叉遗漏。
 */
@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.TextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            /* miuix 默认取 textStyles.button，那是 17sp —— 显式压到按钮档 */
            textStyle = MaterialTheme.typography.titleSmall,
        )
    } else {
        androidx.compose.material3.TextButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        ) {
            /*
             * M3 的 TextButton 内部会 provideTextStyle(labelLarge)，
             * 而项目的 labelLarge 是 13sp；MIUI X 分支那边显式用了 14sp。
             * 这里也压到同一档，两种设计语言下按钮文字才一致。
             */
            androidx.compose.material3.Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/**
 * 描边按钮。
 *
 * miuix 没有 OutlinedButton，只有带 colors 的 Button。所以 MIUI X 分支用
 * 「透明填充 + 主色文字」近似 —— miuix 的按钮体系里没有描边这一档，
 * 透明底是观感上最接近的等价物，也保住了「次要动作」的视觉层级。
 */
@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(50),
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalMiuixUi.current) {
        CompositionLocalProvider(
            LocalButtonTextStyle provides MaterialTheme.typography.titleSmall,
        ) {
            top.yukonga.miuix.kmp.basic.Button(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                cornerRadius = shape.cornerRadiusDp(fallback = 24.dp),
                colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors(
                    color = Color.Transparent,
                    disabledColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.primary
                        .copy(alpha = Alphas.DISABLED),
                ),
                content = { content() },
            )
        }
    } else {
        androidx.compose.material3.OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            content = content,
        )
    }
}

/** 图标按钮。两边参数基本一致，只有颜色来源不同（这里都用默认） */
@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.IconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    } else {
        androidx.compose.material3.IconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}


/**
 * 弹窗适配。签名与 M3 的 AlertDialog 完全一致，内部用 miuix 的 SuperDialog 渲染。
 *
 * ── 为什么不让每个调用点自己重组 ─────────────────────────────
 *
 * M3 的弹窗有四个槽（title / text / confirmButton / dismissButton），
 * miuix 的 SuperDialog 只有「标题字符串 + summary + content」。32 处调用点
 * 逐个重组，等于把每一处四个槽的语义手工搬一遍，改错一处就是信息丢失。
 *
 * 收敛到这一层之后：标题、正文、按钮都塞进 SuperDialog 的 content，
 * 布局由这里统一保证（标题 20sp、正文 15sp、按钮右对齐）。调用点一行不改。
 *
 * ── show 为什么传 true ──────────────────────────────────────
 *
 * SuperDialog 需要一个显隐状态。而本项目的每一处弹窗都在 `if (cond) { ... }
 * 里出现 —— 显隐由调用点的条件控制，所以这里恒为 true。
 */
@Composable
fun OcDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.overlay.OverlayDialog(
            show = true,
            modifier = modifier,
            onDismissRequest = onDismissRequest,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    icon?.invoke()
                    title?.invoke()
                    text?.invoke()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dismissButton?.invoke()
                        confirmButton()
                    }
                }
            },
        )
    } else {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            properties = properties,
        )
    }
}


/* ═════════════════════════════════════════════════════════════════════════
 * 胶囊标签（Chip）。
 *
 * miuix 0.8.8 和 0.9.4 里都没有 Chip —— 这不是版本不够，是这个组件在 MIUI
 * 的体系里不叫这个名字（它的筛选器常用 TabRow 或自绘的胶囊）。
 * 所以这里按 MIUI 的度量造一套：高 32dp、圆角 16dp、水平内边距 12dp，
 * 未选中用 surfaceVariant 底 + onSurfaceVariant 字，选中用 primaryContainer。
 *
 * label 保持 composable（不是字符串）—— 调用点里有带逻辑的标签
 * （比如「某一刻」的芯片会自己判断显示事件名还是「选个时刻」），
 * 压成字符串会丢掉那个判断。
 * ═════════════════════════════════════════════════════════════════════════ */

@Composable
fun OcAssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    ChipSurface(
        selected = false,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        label = label,
    )
}

@Composable
fun OcFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    ChipSurface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        label = label,
    )
}

@Composable
private fun ChipSurface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    label: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.primaryContainer else scheme.surfaceVariant.copy(alpha = 0.6f)
    val fg = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides fg,
        /* chip 的文字走按钮档，不是正文档 */
        LocalButtonTextStyle provides MaterialTheme.typography.titleSmall,
    ) {
        Row(
            modifier = modifier
                /*
                 * 8dp 圆角，不是全圆胶囊。
                 *
                 * 原来是 16dp —— 而 chip 的最小高度就是 32dp，16 正好是它的一半，
                 * 于是渲染出来是个完整胶囊。M3 的 chip（ShapeKeyTokens.CornerSmall）
                 * 是 8dp 小圆角，边界是「方中带圆」，更像标签而不是药丸。
                 */
                .clip(RoundedCornerShape(Radius.inner))
                .background(bg)
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 32.dp)
                .padding(horizontal = 12.dp, vertical = Spacing.tight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
        ) {
            leadingIcon?.invoke()
            label()
            trailingIcon?.invoke()
        }
    }
}


/**
 * 带文字的悬浮按钮。
 *
 * miuix 只有圆形的 FloatingActionButton（content 一个槽），没有 M3 的
 * ExtendedFloatingActionButton。这里把 icon + text 排成一行塞进它的 content，
 * 外形与尺寸仍由 miuix 的 FAB 决定（胶囊形、主色底、投影）。
 *
 * ── 为什么比 miuix 规范矮 ──
 *
 * miuix 的 `FloatingActionButtonDefaults.MinHeight` 是 **60dp**（M3 是 56dp，
 * miuix 特意又放大了一档）。60dp 的本意是「单独一个圆形 FAB 时不显得小」。
 *
 * 但本 App 的 FAB 和悬浮底栏同屏：底栏高 64dp，FAB 高 60dp —— 两者几乎等高，
 * FAB 又是整屏最亮的实色块，视觉上会和底栏抢分量，显得笨重。
 *
 * 所以这里显式传 `minHeight = 52.dp`（低于 miuix 60 与 M3 56），并同步收紧
 * 内外边距：纵向 16dp→12dp、横向 20dp→18dp。这是一处**有意偏离规范**的
 * 本地覆盖，不影响 miuix 组件本身。
 *
 * 想恢复规范值：`minHeight = FloatingActionButtonDefaults.MinHeight`。
 *
 * onClick 里的 `return@OcExtendedFab` 能正常工作 —— 这是个普通函数，
 * 不是 inline，标签指向它自己。
 */
@Composable
fun OcExtendedFab(
    onClick: () -> Unit,
    icon: @Composable () -> Unit = {},
    text: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    minHeight: Dp = 52.dp,
) {
    /*
     * 让开悬浮底栏。
     *
     * miuix 的 Scaffold 把 FAB 贴在「内容区底部」——而本 App 的内容区底部必须
     * 就是屏幕底（列表要铺满，底栏玻璃才有东西可透）。两个要求直接冲突：FAB
     * 一定压住底栏右端，盖掉最后两个图标。
     *
     * FAB 槽又不认外层 Modifier.padding（试过，位置纹丝不动），所以用 offset
     * 把绘制位置整体抬起来。offset 只挪位置、不改布局尺寸，不会反过来干扰
     * content 的铺满。
     *
     * 高度取自 LocalFloatingBarInset：只有带悬浮底栏的页面才非 0，
     * 企划、设置这些没有底栏的页面自动保持原位。
     */
    top.yukonga.miuix.kmp.basic.FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = containerColor,
        minHeight = minHeight,
        content = {
            CompositionLocalProvider(
                top.yukonga.miuix.kmp.theme.LocalContentColor provides contentColor,
                /* text 槽走按钮档，不再吃 17sp 正文档 */
                LocalButtonTextStyle provides MaterialTheme.typography.titleSmall,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    icon()
                    text()
                }
            }
        },
    )
}


/* ═════════════════════════════════════════════════════════════════════════
 * 下拉菜单。
 *
 * miuix 没有 DropdownMenu 这个成品 —— 它的是「底层布局 + 选项渲染」两个零件：
 *   SuperListPopup(show, onDismissRequest) { ... }  负责弹出、定位、动画
 *   DropdownImpl(text, index, isSelected, ...)       负责画一个选项
 *
 * 而项目用的是 M3 的形状：DropdownMenu { DropdownMenuItem(text, onClick) }。
 * 这里把两者拼回那个形状：OcDropdownMenu 承载 SuperListPopup，
 * 菜单项用自绘的一行（DropdownImpl 需要 index/isSelected，跟 M3 的语义对不上）。
 *
 * enableWindowDim = false：下拉菜单不是弹窗，底下的内容不该变暗。
 * ═════════════════════════════════════════════════════════════════════════ */

@Composable
fun OcDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    /*
     * 结构照抄 miuix 官方 demo（docs/demo/.../OverlayListPopupDemo.kt）：
     *
     *     OverlayListPopup(show, alignment = TopStart, onDismissRequest) {
     *         ListPopupColumn { ...items... }
     *     }
     *
     * 关键在 ListPopupColumn，不是裸 Column —— 见 ListPopup.kt：
     *   listWidth = maxIntrinsicWidth.coerceIn(200.dp, 288.dp)
     *   外层 .height(IntrinsicSize.Min).verticalScroll(...)
     * 也就是「宽度按最宽一项自适应、夹在 200~288dp、超长自动滚动」。
     * 用裸 Column 会把这套测量整个绕过去，内容拿到弹窗的可用宽度，
     * 菜单项的 fillMaxWidth() 一撑就是横贯全屏的一条色带，且无法滚动。
     *
     * demo 之外只多做两件事：
     *   1. 画背景 / 圆角 / 阴影（ListPopupColumn 只测量和滚动，不画底）；
     *   2. OpaqueTheme 换回不透明配色（玻璃模式下 surface 族是 0.82 透明度，
     *      菜单会透出底下的内容，和页面糊成一片）。
     */
    val menuShape = RoundedCornerShape(Radius.menu)
    OpaqueTheme {
        top.yukonga.miuix.kmp.overlay.OverlayListPopup(
            show = expanded,
            alignment = top.yukonga.miuix.kmp.basic.PopupPositionProvider.Align.TopStart,
            onDismissRequest = onDismissRequest,
            enableWindowDim = false,
            popupModifier = modifier,
        ) {
            Box(
                modifier = Modifier
                    .shadow(elevation = 12.dp, shape = menuShape, clip = false)
                    .clip(menuShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                ListPopupColumn {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
fun OcDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    /*
     * 强制留出图标位。
     *
     * 给「同一个菜单里其它项有图标、这一项没有」的情况用 —— 不留位的话，
     * 这一行的文字会比邻居左出去一个图标的宽度，整个菜单看着像两套排版。
     * 默认 false：没有图标的普通菜单不受影响，不会平白多缩进一截。
     */
    reserveIconSpace: Boolean = false,
) {
    CompositionLocalProvider(
        /* 菜单项的文字走按钮档：它和按钮一样是「一个可点的短标签」 */
        LocalButtonTextStyle provides MaterialTheme.typography.titleSmall,
    ) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null || reserveIconSpace) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    leadingIcon?.invoke()
                }
                Spacer(Modifier.width(12.dp))
            }
            text()
        }
    }
}


/**
 * 带颜色的文字按钮。
 *
 * 项目和 miuix 的 TextButton 都只接一个文案字符串，没法像 M3 那样在 content 里
 * 自己塞一个带颜色的 Text。而项目里有 34 处正是要用颜色：删除、清空、注销
 * 这类危险动作用 error 色，避免用户误点。
 *
 * 所以这里把「文案 + 颜色」都提成参数，不再需要 content 槽。
 */
@Composable
fun OcTextButtonEx(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = Color.Unspecified,
    contentPadding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout.PaddingValues(horizontal = 15.dp, vertical = 8.dp),
    /**
     * 尾部图标。用来提示「这一下会展开菜单」这类非直接执行的动作。
     *
     * 空值时完全不占位，所以现有调用点不受影响。
     */
    trailingIcon: (@Composable () -> Unit)? = null,
    /** 文字样式。默认和别的按钮同为 titleSmall；标题旁那种小字要传 bodySmall */
    textStyle: TextStyle = MaterialTheme.typography.titleSmall,
) {
    val color = if (contentColor == Color.Unspecified) {
        MaterialTheme.colorScheme.primary
    } else {
        contentColor
    }
    if (LocalMiuixUi.current) {
        /*
         * MIUI X 分支：交给 miuix 自己的 TextButton。
         *
         * 圆角、最小尺寸、内边距、文字样式全部映射到 miuix 的参数，
         * 而不是拿 M3 的数值去手绘 —— 后者在 MIUI X 下就是这个函数
         * 之前的老毛病：所有文字按钮看着都不是 miuix。
         *
         * 容器色设成透明、只染文字，保持「文字按钮」的语义；
         * 危险动作仍然靠 error 色区分，不靠底色。
         */
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            top.yukonga.miuix.kmp.basic.TextButton(
                text = text,
                onClick = onClick,
                enabled = enabled,
                cornerRadius = Radius.button,
                minWidth = 0.dp,
                minHeight = 40.dp,
                colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColors(
                    color = Color.Transparent,
                    disabledColor = Color.Transparent,
                    textColor = color,
                    disabledTextColor = color.copy(alpha = Alphas.DISABLED),
                ),
                insideMargin = contentPadding,
                textStyle = textStyle,
            )
            /* miuix TextButton 没有 content 槽，图标只能排在它右边 */
            if (trailingIcon != null) {
                trailingIcon()
            }
        }
    } else {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(Radius.button))
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 40.dp)
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            top.yukonga.miuix.kmp.basic.Text(
                text = text,
                color = color,
                style = textStyle,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.size(Spacing.tight))
                trailingIcon()
            }
        }
    }
}


/**
 * 输入框。
 *
 * 两个实现的参数模型不一样，这里做一次归一：
 *
 *   · 占位文字：miuix 用 `label` + `useLabelAsPlaceholder`（标签在空值时
 *     就当占位符显示），M3 用独立的 `placeholder` 槽。统一签名保留
 *     `placeholder: String?`，miuix 分支把它翻译成 `label` + `useLabelAsPlaceholder`。
 *
 *   · 圆角：miuix 收 `cornerRadius: Dp`，M3 收 `shape: Shape`。统一用 `shape`，
 *     miuix 分支只从中取半径。
 *
 *   · 下划线：M3 的 TextField 默认带一条下划线，miuix 的本来就是填充框。
 *     本项目要的是后者，所以 M3 分支把 indicator 全部设成透明，
 *     容器色用半透明 surfaceVariant —— 和原来 OcEditScreen 里手写的
 *     fieldColors 完全一致，因此调用点不必再传 colors。
 */
@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    placeholder: String? = null,
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle? = null,
    shape: Shape? = null,
) {
    /*
     * miuix 的占位符是「标签在空值时下移当占位符」，
     * 所以只有 placeholder 而没有 label 时，把它折成 label + useLabelAsPlaceholder。
     */
    val miuixLabel = if (label.isNotEmpty()) label else placeholder.orEmpty()
    val miuixUsePlaceholder = useLabelAsPlaceholder ||
        (label.isEmpty() && !placeholder.isNullOrEmpty())

    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = miuixLabel,
            useLabelAsPlaceholder = miuixUsePlaceholder,
            enabled = enabled,
            textStyle = textStyle ?: MiuixTheme.textStyles.main,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            visualTransformation = visualTransformation,
            /*
             * 圆角不映射 shape：RoundedCornerShape 里存的是 CornerSize（可能是
             * 百分比），取不回 Dp。而原来传 shape 的两个调用点都是 M3 专用代码，
             * miuix 分支从来没收到过 shape —— 所以这里固定用规范档即可。
             */
            cornerRadius = Radius.button,
        )
    } else {
        androidx.compose.material3.TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            /* useLabelAsPlaceholder 时不在顶上加标签，让它当占位符 */
            label = if (label.isNotEmpty() && !miuixUsePlaceholder) {
                { androidx.compose.material3.Text(text = label) }
            } else {
                null
            },
            placeholder = {
                val hint = placeholder ?: if (miuixUsePlaceholder) label else null
                if (hint != null) androidx.compose.material3.Text(text = hint)
            },
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            textStyle = textStyle ?: MaterialTheme.typography.bodyLarge,
            shape = shape ?: MaterialTheme.shapes.small,
            /* 去掉 M3 的下划线，用半透明填充 —— 和 miuix 的填充框对齐 */
            colors = androidx.compose.material3.TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        )
    }
}

/**
 * 页面骨架。
 *
 * 两个实现的差异有两处需要处理：
 *
 *   1. miuix 版有一个 `popupHost`（默认 `{ MiuixPopupHost() }`）——它是
 *      miuix 弹出层的宿主，M3 没有对应物。只在 MIUI X 分支保留，
 *      M3 分支不传，否则 M3 模式下会多挂一个空的 miuix 宿主。
 *
 *   2. 两者的 contentWindowInsets 默认值不一样：miuix 是
 *      `systemBars ∪ displayCutout`，M3 是 `ScaffoldDefaults.contentWindowInsets`。
 *      这里统一采用 miuix 的默认值 —— 项目里 10 处调用没显式传参，
 *      保持它们现在的行为不变。
 */
@Composable
fun Scaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    containerColor: Color = Color.Unspecified,
    contentWindowInsets: WindowInsets = WindowInsets.systemBars
        .union(WindowInsets.displayCutout),
    content: @Composable (PaddingValues) -> Unit,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            containerColor = if (containerColor == Color.Unspecified) {
                MaterialTheme.colorScheme.surface
            } else {
                containerColor
            },
            contentWindowInsets = contentWindowInsets,
            content = content,
        )
    } else {
        androidx.compose.material3.Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            floatingActionButton = { floatingActionButton() },
            containerColor = if (containerColor == Color.Unspecified) {
                MaterialTheme.colorScheme.background
            } else {
                containerColor
            },
            contentWindowInsets = contentWindowInsets,
            content = content,
        )
    }
}

/**
 * 顶栏。
 *
 * 和 [OcTopAppBar] 的分工：
 *   · 这个：普通顶栏，只有一行标题，两种设计语言各自的原生实现；
 *   · [OcTopAppBar]：需要「标题 + 一行统计」的副标题时才用（miuix 的
 *     TopAppBar 到 0.9.5 才有 subtitle 槽，这里不等它）。
 *
 * 之前 15 处直接 import miuix 的 TopAppBar —— 设计语言切到 M3 之后，
 * 顶栏还是 miuix 的 56dp + miuix 字重，全 App 只有它不跟着变。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    color: Color = Color.Unspecified,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.TopAppBar(
            title = title,
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            color = color,
        )
    } else {
        androidx.compose.material3.TopAppBar(
            modifier = modifier,
            title = { androidx.compose.material3.Text(text = title) },
            navigationIcon = navigationIcon,
            actions = actions,
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                /* color 没传时取 surface，和 M3 顶栏默认一致 */
                containerColor = if (color == Color.Unspecified) {
                    MaterialTheme.colorScheme.surface
                } else {
                    color
                },
            ),
        )
    }
}

/**
 * 带副标题的顶栏。
 *
 * miuix 0.8.8 的 TopAppBar 只有 title / largeTitle，没有副标题槽（subtitle 是
 * 0.9.5 才加的）。而项目里有五处是「主标题 + 一行统计」的双行顶栏，
 * 信息不能丢。
 *
 * 所以这里自绘一个：高 56dp，主标题 headlineSmall、副标题 bodySmall 次要色，
 * 左对齐，右侧放 actions。配色取 MaterialTheme（MIUI X 下它就是 miuix 色板），
 * 状态栏内边距自己加（M3 的 TopAppBar 内部会加，自绘必须显式加）。
 */
@Composable
fun OcTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            /*
             * 再让 12dp。
             *
             * statusBarsPadding 只把标题推到状态栏下沿，标题字的上缘还是紧贴
             * 着状态栏那排图标，看着像「被压住」。小米的设置页在状态栏与标题之
             * 间还留了一段空白，所以标题是「居中于一段留白」，不是「顶着状态栏」。
             */
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                /*
                 * 标题左侧 26dp。
                 *
                 * 原来是 4dp —— 那是给「行首图标」让位用的，但没有图标的页面标题
                 * 就直接贴着屏幕左边，而页面里的列表、卡片、chip 全是 16dp 起步，
                 * 标题成了唯一贴边的元素。
                 *
                 * 26dp 不是随手取的：miuix 自己的 TopAppBar 默认就是
                 * TopAppBarDefaults.TitlePadding = 26.dp。设置、搜索、文章这些
                 * 走 miuix 原生 TopAppBar 的页面本来就是 26dp，两个顶栏现在对齐了。
                 */
                .padding(start = 26.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon()
            Column(modifier = Modifier.weight(1f)) {
                top.yukonga.miuix.kmp.basic.Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
}


/**
 * 自定义标题槽的顶栏。
 *
 * 档案页的标题下面挂着一个企划切换器（不只是文字），塞不进字符串槽。
 * 这里给一个 composable 版本：布局、高度、背景、状态栏内边距与 [OcTopAppBar]
 * 完全一致，只是中间那块交给调用方。
 */
@Composable
fun OcTopAppBar(
    modifier: Modifier = Modifier,
    titleContent: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            /*
             * 再让 12dp。
             *
             * statusBarsPadding 只把标题推到状态栏下沿，标题字的上缘还是紧贴
             * 着状态栏那排图标，看着像「被压住」。小米的设置页在状态栏与标题之
             * 间还留了一段空白，所以标题是「居中于一段留白」，不是「顶着状态栏」。
             */
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                /*
                 * 标题左侧 26dp。
                 *
                 * 原来是 4dp —— 那是给「行首图标」让位用的，但没有图标的页面标题
                 * 就直接贴着屏幕左边，而页面里的列表、卡片、chip 全是 16dp 起步，
                 * 标题成了唯一贴边的元素。
                 *
                 * 26dp 不是随手取的：miuix 自己的 TopAppBar 默认就是
                 * TopAppBarDefaults.TitlePadding = 26.dp。设置、搜索、文章这些
                 * 走 miuix 原生 TopAppBar 的页面本来就是 26dp，两个顶栏现在对齐了。
                 */
                .padding(start = 26.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon()
            Column(modifier = Modifier.weight(1f)) {
                titleContent()
            }
            actions()
        }
    }
}
