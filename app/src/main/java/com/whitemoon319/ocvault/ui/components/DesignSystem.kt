package com.whitemoon319.ocvault.ui.components

/*
 * ── 关于弹窗为什么都包一层 OpaqueTheme ────────────────
 *
 * 有背景图时整套 surface 会降到 0.82（见 ui/theme/Theme.kt 的 toGlass）。
 * 弹窗是独立窗口，看不见主界面那张图 —— 半透明配色会透出窗口底色，看上去
 * 像没画完。
 *
 * 所以本项目所有 AlertDialog 调用都包了 `OpaqueTheme`（MAA-Meow 同款做法）：
 * 它在玻璃作用域里换回不透明配色，不在玻璃作用域时是无副作用的透传 —— 因此
 * 可以无条件包上，不需要判断「现在有没有背景图」。
 *
 * 加新弹窗时照做：`OpaqueTheme { AlertDialog(...) }`。
 */
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.theme.Radius
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.LocalMiuixUi

/* ═════════════════════════════════════════════════════════════════════════
 * 列表 / 设置页的设计系统
 *
 * 整套做法对照 Aliothmoon/MAA-Meow 的 presentation/components
 * （SectionHeader.kt / SettingRow.kt / InfoCard.kt）。
 *
 * 它那套的六条规矩，逐条对应我们之前违背的地方：
 *
 *   1. 分区标题是「小字 + 灰」。bodySmall(13sp) + onSurfaceVariant，
 *      不是加粗大字。之前我们用 11sp 太碎，用大字号又抢戏。
 *   2. 一张卡片装一组行，不是「一行一张卡」。之前设置页每个开关都套
 *      一张 Card，屏幕被切成一个个小方块，视觉上非常碎。
 *   3. 卡片 elevation = 0、颜色 = surface。不浮起来，靠分隔线划分。
 *      M3 默认 Card 用 surfaceContainerLow + tonalElevation，一旦
 *      surfaceTint 没改还会被染色，越叠越脏。
 *   4. 行与行之间 0.5dp 分隔线，且**左侧缩进**对齐文字。整条贯穿到
 *      圆角边缘的分隔线是老式 Android 的做法。
 *   5. 行最小高度 56dp（Material 触摸目标下限），标题 17sp、描述 13sp。
 *   6. 整行可点，点击目标不是文字而是行 —— 这也是 56dp 的意义。
 * ═════════════════════════════════════════════════════════════════════════ */

/**
 * 行内水平留白。
 *
 * 在 [SettingsGroup] 里会被设成卡片内边距，这样 [SettingRow] 的可点区域
 * 能撑满整张卡片，而它的内容仍然和卡片边缘对齐。
 *
 * 分隔线也读这个值来缩进 —— 于是「分隔线从文字左边开始」这件事是自动的，
 * 不需要每个调用点手写 padding。
 */
private val LocalRowBleed = staticCompositionLocalOf { 0.dp }

/** 分区标题：小字、灰、不抢戏。 */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (LocalMiuixUi.current) {
        /*
         * miuix 有自己的分区标题（SmallTitle）：小字、左侧缩进、上下留白
         * 都由它决定。用 Text 自己拼一个「差不多」的，缩进和行高就会和
         * miuix 的列表对不齐 —— 那种错位一眼能看出来。
         */
        top.yukonga.miuix.kmp.basic.SmallTitle(text = text, modifier = modifier)
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = Spacing.xs, bottom = Spacing.sm),
    )
}

/**
 * 通用卡片。
 *
 * 与 M3 默认 [Card] 的区别：elevation 固定 0、容器色默认 `surface`。
 * 卡片不靠阴影「浮起来」，靠它和背景之间那一点点明度差 + 分隔线。
 *
 * 玻璃模式**不在这里做**：那是配色层的事（`ColorScheme.toGlass()`），
 * 把 surface 族整体降到 0.82 透明度，卡片拿到手就已经是半透明的。
 * 在卡片里再涂一层半透明，等于两层叠加，颜色会越叠越脏。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(Spacing.lg),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalMiuixUi.current) {
        /*
         * MIUI X 的卡片：圆角更大、四周留白由 CardDefaults 给。
         * 它内部就是 Column，所以我们的 ColumnScope 内容可以直接塞进去。
         */
        top.yukonga.miuix.kmp.basic.Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            insideMargin = contentPadding,
            colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(
                color = containerColor,
            ),
            content = { content() },
        )
        return
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            content = content,
        )
    }
}

/**
 * 一组设置行。
 *
 * 卡片**只留垂直 4dp**，水平方向完全交给行自己（[LocalRowBleed] = 16dp）。
 * 如果卡片也给 16dp 水平内边距，行再加 16 就变成 32dp，内容会被推到中间，
 * 和顶栏标题对不齐。
 *
 * 这样做的另一个好处：行的可点区域横向撑满整张卡片（圆角处除外），
 * 手指点在行的最边上也算点到。
 */
@Composable
fun SettingsGroup(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppCard(
        modifier = modifier,
        containerColor = containerColor,
        contentPadding = PaddingValues(vertical = Spacing.xs),
    ) {
        CompositionLocalProvider(LocalRowBleed provides Spacing.lg) {
            content()
        }
    }
}

/**
 * 一行设置。
 *
 * @param toggled 非空时整行是 Switch 语义（读屏会念「开关」），点哪儿都能切
 * @param onClick 普通可点行
 * @param trailing 右侧内容（Switch / 数值 / 箭头）
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    verticalPadding: Dp = Spacing.md,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    toggled: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    val bleed = LocalRowBleed.current
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    val descColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                when {
                    toggled != null && onClick != null -> Modifier.toggleable(
                        value = toggled,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = { onClick() },
                    )
                    onClick != null -> Modifier.clickable(enabled = enabled, onClick = onClick)
                    else -> Modifier
                }
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = bleed, vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Spacing.lg))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs + 2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = descColor,
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * 缩进分隔线。
 *
 * 0.5dp、outlineVariant 压到 60% —— 深色下 outlineVariant 本身已经够暗，
 * 再用全不透明度会显得像一道裂口。
 */
@Composable
fun ListItemDivider(
    modifier: Modifier = Modifier,
    startInset: Dp = Spacing.lg,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.HorizontalDivider(
            modifier = modifier.padding(start = startInset),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        )
        return
    }
    HorizontalDivider(
        modifier = modifier.padding(start = startInset),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/**
 * 标签 + 值 的一行。
 *
 * 值用等宽数字（tabular figures 在这里不好指定，改靠右对齐 + Medium 权重）
 * 让多行数字能对齐成一列。
 */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LocalRowBleed.current)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = valueColor,
        )
    }
}

/** 小圆角色块标签（角色定位、企划名这类）。 */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = contentColor,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(Radius.inner))
            .background(containerColor)
            .padding(horizontal = Spacing.tight, vertical = 2.dp),
    )
}

/**
 * 带标题的滑杆。
 *
 * 设置页与背景二级页共用。只有一个职责：把 0..1 画成一根带百分比的滑杆。
 *
 * 拖动中的值只存在本地、**松手才落库**（`onCommit`）：这几个滑杆控制的是全屏背景，
 * 每帧写一次偏好会让 MainActivity 整棵子树重组，手感直接碎掉。
 */
@Composable
fun SliderRow(
    title: String,
    value: Float,
    onCommit: (Float) -> Unit,
) {
    /*
     * 拖动中的值只存在本地，**松手才落库**。
     *
     * 这两个滑杆控制的是全屏背景：模糊半径一变，整块 1200×2608 的位图就要
     * 重算一遍。如果每帧都写进 Backdrop（进而让 MainActivity 重组），手感
     * 会直接碎掉 —— 手指在动，画面跟不上。
     */
    var draft by remember(value) { androidx.compose.runtime.mutableFloatStateOf(value) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.tight)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            /* 百分比：只有滑杆时用户只能看到「一半」，不知道具体多少 */
            Text(
                text = "${(draft.coerceIn(0f, 1f) * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
        if (LocalMiuixUi.current) {
            /* miuix 的滑杆：触点更大、松手回弹，松手才落库的语义一致 */
            top.yukonga.miuix.kmp.basic.Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { onCommit(draft) },
            )
        } else {
            Slider(
                value = draft,
                onValueChange = { draft = it },
                onValueChangeFinished = { onCommit(draft) },
            )
        }
    }
}
