package com.whitemoon319.ocvault.ui.design
import com.whitemoon319.ocvault.ui.theme.Alphas
import com.whitemoon319.ocvault.ui.theme.Radius
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * 按控件类型使用项目统一的圆角值。
 */
private fun Shape.cornerRadiusDp(fallback: Dp): Dp = fallback

/**
 * 卡片。
 *
 * M3 的 Card 有「可点击」和「不可点击」两个重载，这里用 `onClick` 可空合并成一个 ——
 * 屏幕侧的调用形态保持不变（不传 onClick 就是不可点）。
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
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
                cornerRadius = shape.cornerRadiusDp(fallback = Radius.card),
                colors = miuixColors,
                onClick = onClick,
                content = { content() },
            )
        } else {
            top.yukonga.miuix.kmp.basic.Card(
                modifier = modifier,
                cornerRadius = shape.cornerRadiusDp(fallback = Radius.card),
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
    shape: Shape = if (LocalMiuixUi.current) RoundedCornerShape(50) else MaterialTheme.shapes.small,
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
    shape: Shape = if (LocalMiuixUi.current) RoundedCornerShape(50) else MaterialTheme.shapes.small,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Actions(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) { content() }
}
