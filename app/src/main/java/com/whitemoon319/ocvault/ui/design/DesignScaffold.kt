package com.whitemoon319.ocvault.ui.design
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Arrangement
import com.whitemoon319.ocvault.ui.theme.Spacing
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.theme.LocalDarkTheme
import com.whitemoon319.ocvault.ui.theme.LocalPaper

/** The wallpaper sampler and popup host belong to MIUI X. Paper is drawn below page content. */
@Composable
fun Scaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    containerColor: Color = Color.Unspecified,
    contentWindowInsets: WindowInsets = WindowInsets.systemBars
        .union(WindowInsets.displayCutout),
    content: @Composable (PaddingValues) -> Unit,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            containerColor = if (containerColor == Color.Unspecified) {
                MaterialTheme.colorScheme.surface
            } else {
                containerColor
            },
            contentWindowInsets = contentWindowInsets,
            content = content,
        )
    } else {
        val background = if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.background else containerColor
        val textured = LocalPaper.current?.plain == false && background == MaterialTheme.colorScheme.background
        androidx.compose.material3.Scaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            containerColor = background,
            contentWindowInsets = contentWindowInsets,
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                if (textured) Image(
                    painterResource(R.drawable.folio_grain), contentDescription = null,
                    modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                    alpha = if (LocalDarkTheme.current) .025f else .42f,
                )
                content(padding)
            }
        }
    }
}

/**
 * 顶栏。
 *
 * 和 [OcTopAppBar] 的分工：
 *   · 这个：普通顶栏，只有一行标题，两种设计语言各自的原生实现；
 *   · [OcTopAppBar]：需要「标题 + 一行统计」的副标题时才用（miuix 的
 *     TopAppBar 到 0.9.5 才有 subtitle 槽，这里不等它）。
 *
 * 之前 15 处直接 import miuix 的 TopAppBar —— 设计语言切到 M3 之后，
 * 顶栏还是 miuix 的 56dp + miuix 字重，全 App 只有它不跟着变。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    color: Color = Color.Unspecified,
) {
    if (LocalMiuixUi.current) {
        top.yukonga.miuix.kmp.basic.TopAppBar(
            title = title,
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            color = color,
        )
    } else {
        Row(modifier.fillMaxWidth().background(if (color == Color.Unspecified) MaterialTheme.colorScheme.background else color)
            .statusBarsPadding().heightIn(min = 60.dp).padding(horizontal = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically) {
            navigationIcon()
            Text(title, Modifier.weight(1f).padding(start = Spacing.sm), style = MaterialTheme.typography.headlineMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
    }
}

/**
 * 带副标题的顶栏。
 *
 * miuix 0.8.8 的 TopAppBar 只有 title / largeTitle，没有副标题槽（subtitle 是
 * 0.9.5 才加的）。而项目里有五处是「主标题 + 一行统计」的双行顶栏，
 * 信息不能丢。
 *
 * 所以这里自绘一个：高 56dp，主标题 headlineSmall、副标题 bodySmall 次要色，
 * 左对齐，右侧放 actions。配色取 MaterialTheme（MIUI X 下它就是 miuix 色板），
 * 状态栏内边距自己加（M3 的 TopAppBar 内部会加，自绘必须显式加）。
 */
@Composable
fun OcTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            /*
             * 再让 12dp。
             *
             * statusBarsPadding 只把标题推到状态栏下沿，标题字的上缘还是紧贴
             * 着状态栏那排图标，看着像「被压住」。小米的设置页在状态栏与标题之
             * 间还留了一段空白，所以标题是「居中于一段留白」，不是「顶着状态栏」。
             */
            .padding(top = Spacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                /*
                 * 标题左侧 26dp。
                 *
                 * 原来是 4dp —— 那是给「行首图标」让位用的，但没有图标的页面标题
                 * 就直接贴着屏幕左边，而页面里的列表、卡片、chip 全是 16dp 起步，
                 * 标题成了唯一贴边的元素。
                 *
                 * 26dp 不是随手取的：miuix 自己的 TopAppBar 默认就是
                 * TopAppBarDefaults.TitlePadding = 26.dp。设置、搜索、文章这些
                 * 走 miuix 原生 TopAppBar 的页面本来就是 26dp，两个顶栏现在对齐了。
                 */
                .padding(start = 26.dp, end = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
}

/**
 * 自定义标题槽的顶栏。
 *
 * 档案页的标题下面挂着一个企划切换器（不只是文字），塞不进字符串槽。
 * 这里给一个 composable 版本：布局、高度、背景、状态栏内边距与 [OcTopAppBar]
 * 完全一致，只是中间那块交给调用方。
 */
@Composable
fun OcTopAppBar(
    modifier: Modifier = Modifier,
    titleContent: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            /*
             * 再让 12dp。
             *
             * statusBarsPadding 只把标题推到状态栏下沿，标题字的上缘还是紧贴
             * 着状态栏那排图标，看着像「被压住」。小米的设置页在状态栏与标题之
             * 间还留了一段空白，所以标题是「居中于一段留白」，不是「顶着状态栏」。
             */
            .padding(top = Spacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                /*
                 * 标题左侧 26dp。
                 *
                 * 原来是 4dp —— 那是给「行首图标」让位用的，但没有图标的页面标题
                 * 就直接贴着屏幕左边，而页面里的列表、卡片、chip 全是 16dp 起步，
                 * 标题成了唯一贴边的元素。
                 *
                 * 26dp 不是随手取的：miuix 自己的 TopAppBar 默认就是
                 * TopAppBarDefaults.TitlePadding = 26.dp。设置、搜索、文章这些
                 * 走 miuix 原生 TopAppBar 的页面本来就是 26dp，两个顶栏现在对齐了。
                 */
                .padding(start = 26.dp, end = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon()
            Column(modifier = Modifier.weight(1f)) {
                titleContent()
            }
            actions()
        }
    }
}
