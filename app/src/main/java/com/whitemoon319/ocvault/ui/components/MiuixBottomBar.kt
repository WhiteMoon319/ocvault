package com.whitemoon319.ocvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/** 底栏的一项。route 用来判断选中，labelRes 供无障碍朗读 */
data class NavBarItem(
    val route: String,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

/** 图标尺寸，取 miuix 规范值 */
private val IconSize = 24.dp

/** 每一项的最小宽度。SukiSU 用 76dp 保证文字不被压扁；我们只放图标，取 56dp */
private val ItemMinWidth = 56.dp

/**
 * 悬浮胶囊底栏的调用层。
 *
 * 底栏本体是**原封不动移植**的 SukiSU-Nova 实现
 * （`ui/components/FloatingBottomBar.kt`，Apache 2.0，上游注明源自
 * compose-miuix-ui 的 IosLiquidGlassNavigationBar 示例）。这里只负责三件事：
 *
 *  1. 把「当前 route」翻译成「第几个 index」—— 上游是 pager 驱动的，我们是
 *     NavHost 驱动的，这一层做映射。
 *  2. 无玻璃时给一个占位 backdrop：上游签名要求 non-null，而它在
 *     isBlurEnabled=false 时根本不采样。
 *  3. 每个 tab 里放什么。
 *
 * ── 上游的尺寸，照抄不猜 ──────────────────────────────────
 *
 *   .height(64.dp).padding(4.dp)      内容区 56dp
 *   CircleShape                       全圆胶囊
 *   drawBackdrop(surfaceContainer.4f) 玻璃 + vibrancy + blur(4dp) + lens(24dp)
 *   dropShadow(radius 10dp, 20%)      投影
 *   外层 padding start/end 28dp       栏与屏幕边缘的距离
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

    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)
    val glassed = supported && backdrop != null
    /* 上游签名要求 Backdrop 非空；无玻璃时它不会被采样，给个空层即可 */
    val fallback = rememberLayerBackdrop()

    FloatingBottomBar(
        modifier = modifier.padding(horizontal = 28.dp),
        selectedIndex = selectedIndex,
        onSelected = { index -> items.getOrNull(index)?.let(onSelect) },
        backdrop = backdrop ?: fallback,
        tabsCount = items.size,
        isBlurEnabled = glassed,
        accentColor = MaterialTheme.colorScheme.primary,
        tabContentColor = MaterialTheme.colorScheme.onSurface,
        /*
         * 照搬 SukiSU：玻璃底色就用 surfaceContainerHigh。
         *
         * 上一版本我把它换成了 surface「去灰」，那是**治标** —— 真正的病因是
         * 主题漏了 colorSpec，整盘 token 停在 Spec2021 的旧色域里，
         * surfaceContainerHigh 才会是那种带紫调的灰。主题修好之后这里必须
         * 回到 SukiSU 的原值，否则玻璃会比设计意图更透明、界限感更弱。
         */
        surfaceContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) { activateTab ->
        items.forEachIndexed { index, item ->
            val selected = item.route == selectedRoute
            FloatingBottomBarItem(
                selected = selected,
                onClick = { activateTab(index) },
                modifier = Modifier.defaultMinSize(minWidth = ItemMinWidth),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = tr(item.labelRes),
                    tint = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(IconSize),
                )
            }
        }
    }
}