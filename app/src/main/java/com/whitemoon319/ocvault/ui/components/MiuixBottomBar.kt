package com.whitemoon319.ocvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import com.whitemoon319.ocvault.ui.theme.design.lens
import com.whitemoon319.ocvault.ui.theme.design.vibrancy
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop

/** 底栏的一项。route 用来判断选中，labelRes 留着让组件内部取文案（受雅言开关影响） */
data class NavBarItem(
    val route: String,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

/**
 * MIUI X 的悬浮导航栏。
 *
 * ── 用的是 miuix 自己的组件，不是自绘 ────────────────────────
 *
 * `FloatingNavigationBar` 是 miuix 规范里的悬浮栏：它自带圆角、投影、
 * 选中指示器的形变、每个 tab 的间距与字重。这些参数化不了 ——
 * 自己画一个胶囊只能做到「看起来差不多」，动效和尺寸都不对。
 * 上一版就是这么干的，那是错的。
 *
 * ── 玻璃为什么叠在它下面 ────────────────────────────────────
 *
 * miuix 0.8.8 的 FloatingNavigationBar 只有一个 `color` 背景，不带模糊
 * （模糊在独立的 blur 模块里，就是本项目已经在用的那个）。所以：
 *
 *   Box
 *    ├─ 玻璃层（matchParentSize，同样的 padding → 与栏严格对齐）
 *    └─ FloatingNavigationBar(color = Transparent)
 *
 * 栏本身把背景让出来，玻璃层负责背景。这样既保留 miuix 的形与动效，
 * 又有真模糊 + 折射。
 *
 * [supported] 为 false（SDK < 33）时不给玻璃层，栏用自己的实色 ——
 * 也就是「纯 MIUI X，无玻璃」，仍然是一套完整规范的外观。
 */
@Composable
fun MiuixFloatingBar(
    items: List<NavBarItem>,
    selectedRoute: String,
    onSelect: (NavBarItem) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    supported: Boolean = LiquidGlass.isSupported(),
) {
    if (items.isEmpty()) return

    val glassed = supported && backdrop != null
    /* 栏的 padding。玻璃层必须用同一个值，否则玻璃和栏错位半个身位 */
    val barPadding = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    val pill = RoundedCornerShape(percent = 50)
    val surface = MaterialTheme.colorScheme.surfaceContainer

    Box(modifier = modifier) {
        if (glassed) {
            Box(
                Modifier
                    .matchParentSize()
                    .then(barPadding)
                    .dropShadow(
                        shape = pill,
                        shadow = Shadow(radius = 10.dp, color = Color.Black, alpha = 0.20f),
                    )
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { pill },
                        effects = {
                            /* 折射会往形状外采样，采集区要比形状大一圈 */
                            padding = 40.dp.toPx()
                            vibrancy()
                            blur(4.dp.toPx(), 4.dp.toPx())
                            lens(
                                refractionHeight = 24.dp.toPx(),
                                refractionAmount = 24.dp.toPx(),
                            )
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = 0.62f)) },
                    ),
            )
        }
        FloatingNavigationBar(
            modifier = barPadding,
            /* 有玻璃就让出背景；没有就给实色，靠栏自己的 Surface */
            color = if (glassed) Color.Transparent else surface,
        ) {
            items.forEach { item ->
                FloatingNavigationBarItem(
                    selected = item.route == selectedRoute,
                    onClick = { onSelect(item) },
                    icon = item.icon,
                    label = tr(item.labelRes),
                )
            }
        }
    }
}