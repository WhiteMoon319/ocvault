package com.whitemoon319.ocvault.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.design.Icon
import com.whitemoon319.ocvault.ui.design.IconButton
import com.whitemoon319.ocvault.ui.design.OcTopAppBar
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.theme.Spacing
import com.whitemoon319.ocvault.ui.design.Scaffold

/**
 * 设置二级页的统一骨架。
 *
 * ── 为什么要有这个东西 ──────────────────────────────────────
 *
 * 改版前四个二级页各写各的：
 *
 *   页面              顶栏组件                    Scaffold 来源
 *   ─────────────────────────────────────────────────────────
 *   背景图            miuix TopAppBar             miuix
 *   配色方案           miuix TopAppBar             miuix
 *   回收站            miuix TopAppBar             miuix
 *   同步后端           OcTopAppBar                 material3   ← 不一致
 *
 * 同样是从设置首页点进来的子页面，同步后端那条的标题字号、高度、返回按钮
 * 位置都和其它三个不同；而且它是唯一一个用 material3 Scaffold 的，滚动
 * 留白也对不上。
 *
 * 这里把「顶栏 + 滚动容器 + 留白」收敛成一处，四个页面只负责提供 item。
 * 以后新增二级页直接套这个，不用先翻旧页面抄一遍骨架。
 *
 * ── 顶栏为什么用 OcTopAppBar 而不是 miuix TopAppBar ────────
 *
 * OcTopAppBar 是项目自己画的（DesignComponents.kt），支持一行副标题，
 * 主标题用 headlineSmall、副标题用 bodySmall，和首页的标题层级一致。
 * miuix 的 TopAppBar 没有副标题槽（0.9.5 才加），而同步后端那页正需要
 * 一行说明「数据往哪儿走」。
 *
 * @param title 页面标题
 * @param onBack 返回
 * @param subtitle 可选副标题，显示在标题下方一行
 * @param content 列表内容，直接写 item { } 即可
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            OcTopAppBar(
                title = title,
                subtitle = subtitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = tr(R.string.label_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = 48.dp,
            ),
            // 分区之间 20dp，和设置首页保持一致
            verticalArrangement = Arrangement.spacedBy(Spacing.sectionGap),
            content = content,
        )
    }
}