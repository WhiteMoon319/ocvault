package com.whitemoon319.ocvault.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 悬浮底栏压在内容上的总高度（栏高 + 离屏底间距 + 系统手势条）。
 *
 * 为什么要有这个值：悬浮胶囊是**叠**在内容上的，Scaffold 不知道它存在，
 * 所以任何「贴着屏幕底边」的浮层（比如关系页的关系抽屉触发按钮）都必须
 * 自己往上让开这段距离，否则会和胶囊叠在一起 —— 视觉上就是两块毛玻璃
 * 挤在一起，谁也不像悬浮的。
 *
 * 由 VaultApp 在根节点 provide，页面按需读取；没有底栏的页面读到 0.dp。
 */
val LocalFloatingBarInset = staticCompositionLocalOf<Dp> { 0.dp }

internal fun floatingBarGap(systemBottom: Dp) = if (systemBottom > 0.dp) systemBottom + 8.dp else 36.dp

@Composable internal fun bottomLabel(label: Int, full: String, widthPx: Float, style: TextStyle): String {
    val measure = rememberTextMeasurer()
    if (widthPx <= 0 || measure.measure(full, style, maxLines = 1).size.width <= widthPx) return full
    val short = when (label) {
        R.string.tab_profile -> R.string.nav_profile_short
        R.string.tab_world -> R.string.nav_world_short
        R.string.tab_relation -> R.string.nav_relation_short
        R.string.tab_timeline -> R.string.nav_time_short
        R.string.tab_articles -> R.string.nav_articles_short
        R.string.tab_quiz -> R.string.nav_ask_short
        else -> return full
    }
    return tr(short)
}
