package com.whitemoon319.ocvault.ui.design

import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import com.whitemoon319.ocvault.ui.theme.Radius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
            onClick = onCheckedChange?.let { change -> { change(!checked) } },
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
