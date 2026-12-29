package com.whitemoon319.ocvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import top.yukonga.miuix.kmp.basic.NavigationItem

/**
 * 底栏的一项。
 *
 * 注意这里是**本项目自己的**条目模型：把「路由 / 图标 / 字符串资源」绑在一起。
 * 传给 [IosLiquidGlassNavigationBar] 时会翻译成 miuix 的 `NavigationItem(label, icon)` ——
 * 上游的 tab 是「图标 + 文字」两行，label 不是可省的装饰，它决定 tab 的宽度，
 * 进而决定选中指示器是跑道形还是正圆（见 FloatingBottomBar.kt 顶部的说明）。
 */
data class NavBarItem(
    val route: String,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
)

/**
 * 悬浮胶囊底栏的调用层。
 *
 * 底栏本体改自 compose-miuix-ui 示例
 * （`example/.../component/liquid/LiquidGlassNavigationBar.kt`，Apache 2.0）。
 * 这里只负责三件事：
 *
 *  1. 把「当前 route」翻译成「第几个 index」—— 上游是 pager 驱动的，我们是
 *     NavHost 驱动的，这一层做映射。
 *  2. 无玻璃时给一个占位 backdrop：上游签名要求 non-null，而它在
 *     isBlurActive=false 时根本不采样。
 *  3. 把 [NavBarItem] 翻译成 miuix 的 `NavigationItem`，并指定选中/未选中的文字色。
 *
 * ── 不要在这里作弊 ────────────────────────────────────────────────
 *
 * 底下那条栏的几何（64/56/4dp）、模糊（4dp）、底色透明度（0.4f）、
 * 每项内部结构（Icon 22dp + Text 11sp + weight(1f)）是一整套配套数值。
 * 之前把它们逐项「优化」过一次，结果是胶囊里出现直角色块、指示器缩成正圆。
 * 保留胶囊高度。窄屏先缩减左右边距，文字放不下时用短标签。
 */
@Composable
fun MiuixFloatingBar(
    items: List<NavBarItem>,
    selectedRoute: String,
    onSelect: (NavBarItem) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop?,
    modifier: Modifier = Modifier,
    supported: Boolean = LiquidGlass.isSupported(),
) {
    if (items.isEmpty()) return

    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)
    val glassed = supported && backdrop != null

    /* 上游签名要求 backdrop 非空；无玻璃时不会被采样，给个空层即可 */
    val fallback = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()

    IosLiquidGlassNavigationBar(
        /*
         * miuix 的 NavigationItem 是 (label: String, icon: ImageVector)。
         * label 在这里**不是可省装饰**：上游用 `weight(1f)` 平分宽度，但每项
         * 内部是「Icon + Text」两行，Text 会撑出最小宽度 —— 于是 tab 实际宽度
         * 大于 56dp 的高度，CircleShape 才呈现为跑道形。之前一刀把文字砍掉，
         * 宽度就等于高度，圆角半径到顶，指示器立刻退化成正圆。
         */
        items = items.map { NavigationItem(tr(it.labelRes), it.icon) },
        labelIds = items.map { it.labelRes },
        selectedIndex = selectedIndex,
        onItemClick = { index -> items.getOrNull(index)?.let(onSelect) },
        backdrop = backdrop ?: fallback,
        isBlurActive = glassed,
        modifier = modifier,
        /*
         * 唯一一处与上游取值不同的地方。
         *
         * 上游写死 MiuixTheme.colorScheme.surfaceContainer，且那份配色是
         * 不透明的 —— `.copy(alpha = 0.4f)` 等于是「40% 浅灰 + 60% 模糊背景」，
         * 算出来是浅的。
         *
         * 本项目允许自定义背景图，`toGlass()` 会把整盘 surface 族降到 0.82，
         * 图本身又被 scrim 压暗。同样的 0.4f 叠上去，60% 那一半是暗的，
         * 结果整条栏发灰 —— 这不是上游数值错，是场景不同。
         *
         * 所以在这里换一档更亮的容器色，而不是回去改那边写死的 0.4f：
         * 那个 0.4 与 64/56/4dp、blur 4dp、highlight 0.75 是一整套配套值，
         * 单独动它会把整套配平带偏。
         */
        surfaceContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}
