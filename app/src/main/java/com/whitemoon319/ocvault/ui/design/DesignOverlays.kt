package com.whitemoon319.ocvault.ui.design
import androidx.compose.material3.LocalContentColor
import com.whitemoon319.ocvault.ui.theme.Alphas
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.theme.Radius
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width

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
@OptIn(ExperimentalLayoutApi::class)
fun OcDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    standalone: Boolean = false,
) {
    if (LocalMiuixUi.current) {
        val contents: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                icon?.invoke()
                title?.invoke()
                // Reserve room for the actions before measuring a scrolling form.
                if (text != null) Box(Modifier.weight(1f, fill = false)) { text() }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
        // Global dialogs live outside the screen Scaffold's popup host.
        if (standalone) {
            top.yukonga.miuix.kmp.window.WindowDialog(
                show = true, modifier = modifier, onDismissRequest = onDismissRequest, content = contents)
        } else {
            top.yukonga.miuix.kmp.overlay.OverlayDialog(
                show = true, modifier = modifier, onDismissRequest = onDismissRequest, content = contents)
        }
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
        modifier = modifier.semantics { this.selected = selected },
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
                .clip(if (LocalMiuixUi.current) RoundedCornerShape(Radius.inner) else MaterialTheme.shapes.small)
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
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = {},
    text: @Composable () -> Unit = {},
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
    if (!LocalMiuixUi.current) {
        androidx.compose.material3.Surface(
            onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.small,
            color = containerColor, contentColor = contentColor, shadowElevation = 2.dp,
        ) {
            Row(Modifier.heightIn(min = minHeight).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                text()
            }
        }
        return
    }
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
    if (!LocalMiuixUi.current) {
        androidx.compose.material3.DropdownMenu(
            expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier,
            shape = MaterialTheme.shapes.small, containerColor = MaterialTheme.colorScheme.surface,
            content = content,
        )
        return
    }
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
