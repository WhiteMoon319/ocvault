package com.whitemoon319.ocvault.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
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
