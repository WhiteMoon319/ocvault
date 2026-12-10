package com.whitemoon319.ocvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import com.whitemoon319.ocvault.ui.theme.design.lens
import com.whitemoon319.ocvault.ui.theme.design.vibrancy
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop

/** 底栏的一项。route 用来判断选中，labelRes 而不是 String：TABS 是顶层 val，取资源要在 composition 里 */
data class NavBarItem(
    val route: String,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

/**
 * MIUI X 的悬浮胶囊底栏。
 *
 * ── 和 Material 3 的 NavigationBar 有什么不同 ────────────────
 *
 * | | NavigationBar | 这里 |
 * |---|---|---|
 * | 位置 | 贴屏幕底边，占满宽度 | 悬浮，左右各留 20dp，底部留出导航栏高度 |
 * | 形状 | 直角 | 胶囊 |
 * | 背景 | 实色 surfaceContainer | 液态玻璃：背后内容真模糊 + 折射 + 更高饱和 |
 * | 阴影 | 无 | 有，10dp 软投影 |
 *
 * ── 玻璃是怎么成立的 ─────────────────────────────────────
 *
 * 关键不是 `Modifier.blur`（那只能模糊自己），而是 [Backdrop]：
 * 调用方在内容层挂 `Modifier.layerBackdrop(backdrop)` 把那一层录成
 * GraphicsLayer，底栏再用 `Modifier.drawBackdrop(backdrop = ...)` 把它
 * 采样回来做模糊。所以 [backdrop] 必须是**内容层那个**，
 * 传 null 或者传一个新的（没挂 layerBackdrop）都会得到一片空白。
 *
 * [supported] 为 false（API < 31）时退回半透明 + 描边：形状和阴影都还在，
 * 只是看不见背后的模糊。
 */
@Composable
fun MiuixFloatingBar(
    items: List<NavBarItem>,
    selectedRoute: String,
    onSelect: (NavBarItem) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    bottomInset: Int = 0,
    supported: Boolean = LiquidGlass.isSupported(),
) {
    if (items.isEmpty()) return

    /* 胶囊。50% 让任何宽度都得到完全圆头 */
    val pill = RoundedCornerShape(percent = 50)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    /* 玻璃底色要透一点，否则模糊被自己盖住 */
    val glassTint = surface.copy(alpha = 0.62f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            /* 左右留白让胶囊「浮」起来；底部避开系统导航栏再加 10dp 呼吸 */
            .padding(start = 20.dp, end = 20.dp, bottom = bottomInset.dp + 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .dropShadow(
                    shape = pill,
                    shadow = Shadow(
                        radius = 12.dp,
                        color = Color.Black,
                        /* 深色下光晕更明显会显脏，浅色下过弱又像没有 —— 分开给 */
                        alpha = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.30f else 0.10f,
                    ),
                )
                .then(
                    if (supported && backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { pill },
                            effects = {
                                /*
                                 * 采集区要比形状大：折射会往形状外面采样，
                                 * 给 40dp 是 SukiSU 的取值，够覆盖 24dp 折射 + 抗锯齿边。
                                 */
                                padding = 40.dp.toPx()
                                vibrancy()
                                blur(4.dp.toPx(), 4.dp.toPx())
                                lens(
                                    refractionHeight = 24.dp.toPx(),
                                    refractionAmount = 24.dp.toPx(),
                                )
                            },
                            /* 玻璃自己的底色。用半透明，背后的模糊才透得出来 */
                            onDrawSurface = { drawRect(glassTint) },
                        )
                    } else {
                        Modifier
                            .background(surface.copy(alpha = 0.96f), pill)
                            /* 没有真模糊时至少要有玻璃边缘，否则是一块塑料 */
                            .drawWithContent {
                                drawContent()
                                drawPillOutline()
                            }
                    }
                )
                /* 圆角裁切要放在玻璃之后：玻璃按 shape 画，内容也得按 shape 裁 */
                .clip(pill)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEach { item ->
                val selected = item.route == selectedRoute
                MiuixBarItemView(
                    item = item,
                    selected = selected,
                    onClick = { onSelect(item) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MiuixBarItemView(
    item: NavBarItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    /* 选中色渐变而不是硬切：60ms 就够，太长会觉得「点了没反应」 */
    val tint by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
        animationSpec = tween(160),
        label = "barItemTint",
    )
    /* 选中背景的浓度也渐变，和图标同步，避免「块先出现、字后变」 */
    val pillAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(160),
        label = "barItemPill",
    )

    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(scheme.primary.copy(alpha = 0.13f * pillAlpha))
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = item.icon,
                contentDescription = tr(item.labelRes),
                tint = tint,
                modifier = Modifier.size(if (selected) 23.dp else 21.dp),
            )
            Text(
                text = tr(item.labelRes),
                color = tint,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 亮度，用来判断当前是深色还是浅色。0..1 */
private fun Color.luminance(): Float =
    0.299f * red + 0.587f * green + 0.114f * blue

/**
 * 给没有真模糊的退路画一圈 1px 描边。
 *
 * 圆角半径取 minDimension / 2，也就是和胶囊形状一致 —— 直接用
 * RoundedCornerShape(percent = 50) 画不了，DrawScope 只认 px 半径。
 * 描边颜色用白色低透明度而不是 onSurface：深色主题下 onSurface 是近白色，
 * 效果一样；浅色主题下 onSurface 是近黑色，描边会变成一条脏线。
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPillOutline() {
    drawRoundRect(
        color = Color.White.copy(alpha = 0.10f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension / 2f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
    )
}
