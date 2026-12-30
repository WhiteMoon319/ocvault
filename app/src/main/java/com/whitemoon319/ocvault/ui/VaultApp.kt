package com.whitemoon319.ocvault.ui

import android.widget.Toast
import com.whitemoon319.ocvault.ui.folio.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Timeline
import com.whitemoon319.ocvault.ui.design.Icon
import androidx.compose.material3.MaterialTheme
import com.whitemoon319.ocvault.ui.design.Scaffold
import com.whitemoon319.ocvault.ui.design.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.whitemoon319.ocvault.ui.components.LocalFloatingBarInset
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import com.whitemoon319.ocvault.ui.components.MiuixFloatingBar
import com.whitemoon319.ocvault.ui.components.NavBarItem
import com.whitemoon319.ocvault.ui.theme.design.Design
import com.whitemoon319.ocvault.ui.theme.design.DesignLanguage
import com.whitemoon319.ocvault.ui.theme.design.LiquidGlass
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.whitemoon319.ocvault.ui.roleplay.CharacterScreen
import com.whitemoon319.ocvault.ui.roleplay.CastingScreen
import com.whitemoon319.ocvault.ui.roleplay.RecastScreen
import com.whitemoon319.ocvault.ui.roleplay.DialogueScreen
import com.whitemoon319.ocvault.ui.roleplay.SessionHistoryScreen
import com.whitemoon319.ocvault.ui.roleplay.setupRoute
import com.whitemoon319.ocvault.ui.roleplay.CASTING_ROUTE
import android.net.Uri
import com.whitemoon319.ocvault.ui.roleplay.sliceRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.whitemoon319.ocvault.ui.profile.OcEditScreen
import com.whitemoon319.ocvault.ui.article.ArticleEditScreen
import com.whitemoon319.ocvault.ui.article.ArticleScreen
import com.whitemoon319.ocvault.ui.article.WorkScreen
import com.whitemoon319.ocvault.ui.profile.ProfileScreen
import com.whitemoon319.ocvault.ui.project.ProjectScreen
import com.whitemoon319.ocvault.ui.quiz.QuizScreen
import com.whitemoon319.ocvault.ui.quiz.AiHub
import com.whitemoon319.ocvault.ui.quiz.TargetPicker
import com.whitemoon319.ocvault.ui.quiz.AiTool
import com.whitemoon319.ocvault.ui.roleplay.Panel
import androidx.navigation.navArgument
import com.whitemoon319.ocvault.ui.relation.RelationEditScreen
import com.whitemoon319.ocvault.ui.relation.RelationScreen
import com.whitemoon319.ocvault.ui.settings.SettingsScreen
import com.whitemoon319.ocvault.ui.search.SearchScreen
import com.whitemoon319.ocvault.ui.settings.TrashScreen
import com.whitemoon319.ocvault.ui.timeline.TimelineScreen
import com.whitemoon319.ocvault.ui.settings.WallpaperSettingsScreen
import com.whitemoon319.ocvault.ui.world.WorldEditScreen
import com.whitemoon319.ocvault.ui.world.WorldScreen
import com.whitemoon319.ocvault.ui.world.worldHubRoute
import com.whitemoon319.ocvault.ui.theme.LocalOpaqueColorScheme

private val toolArgument = listOf(navArgument("tool") {
    type = androidx.navigation.NavType.StringType
    nullable = true
    defaultValue = null
})

internal data class Tab(
    val route: String,
    /* 存资源 id 而不是已经取好的字符串：TABS 是顶层 val，取资源得在 composition 里 */
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

internal val TABS = listOf(
    Tab("profile", R.string.tab_profile, Icons.Outlined.Person),
    Tab("world", R.string.tab_world, Icons.Outlined.Public),
    Tab("relation", R.string.tab_relation, Icons.Outlined.Hub),
    Tab("timeline", R.string.tab_timeline, Icons.Outlined.Timeline),
    Tab("articles", R.string.tab_articles, Icons.Outlined.EditNote),
    Tab("quiz", R.string.tab_quiz, Icons.Outlined.Psychology),
)

@Composable
fun VaultApp(
    vm: VaultViewModel = viewModel(),
    /*
     * 背景视差信号：本组件按当前 Tab 写「-1..1」，只有 MainActivity 的背景层读它。
     * 背景层在 VaultApp 外面，父组件拿不到子组件的导航状态，所以只能子写父读。
     * 给默认值是为了别处（预览、测试）能直接调用。
     */
    parallax: MutableFloatState = remember { mutableFloatStateOf(0f) },
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    /*
     * 自动同步的两个触发点。
     *
     * ① 应用启动 —— 上次没推完的改动，一开 App 就补上
     * ② 离开编辑页 —— 写完一段就推，用户不需要记得去点「同步」
     *
     * 在 VaultApp 统一监听路由，而不是每个编辑页各写一个 DisposableEffect：
     * 编辑页有五个（角色 / 设定 / 关系 / 企划…），漏掉哪一个都会造成
     * 「这个页面改了不同步」的诡异现象，而且很难被发现。
     */
    LaunchedEffect(Unit) { vm.sync.autoSync() }

    /*
     * AI 任务的完成提示。
     *
     * 挂在根节点，不在编辑页里收 —— 后台任务跑完的时候，用户很可能已经
     * 切到别的 Tab 甚至退到桌面了。提示必须跟 App 走，不是跟某个页面走。
     *
     * 用 Toast 而不是 Snackbar：Snackbar 需要一个 Scaffold 的 host，而这里
     * 每个页面各自有 Scaffold；Toast 是系统级浮层，页面在哪都能看到，也
     * 不占底部空间。
     */
    val appCtx = LocalContext.current
    /*
     * VM 发的是 UiHint（资源 id + 参数；过渡期还有 raw 串）—— 在这里翻成字符串。
     *
     * 为什么不在 VM 里拼好再发：只有 Composable 里拿得到 `tr()`，而 `tr()` 才会
     * 跟着「雅言 / 白话」开关走。VM 拼好的串切了文风也不会变，那正是这一轮要修
     * 的东西。
     *
     * 收下 → 弹一次 → 清空。留着不清会在每次重组时重复弹同一条。
     */
    var pendingHint by remember { mutableStateOf<UiHint?>(null) }
    LaunchedEffect(vm) {
        vm.ai.hint.collect { pendingHint = it }
    }
    LaunchedEffect(vm.timelineEditor) {
        vm.timelineEditor.staleWrites.collect { pendingHint = UiHint(R.string.hub_timeline_retry) }
    }
    val hintText = pendingHint?.let { h ->
        h.raw ?: tr(h.res, *h.args.toTypedArray())
    }
    LaunchedEffect(hintText) {
        if (hintText != null) {
            Toast.makeText(appCtx, hintText, Toast.LENGTH_SHORT).show()
            pendingHint = null
        }
    }

    var prevRoute by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(route) {
        val prev = prevRoute
        prevRoute = route
        /*
         * 只看「上一个路由带参数」的情况 —— 这里带 `{}` 的只有详情/编辑页
         * （oc/{id}、world/{id}、relation/{id}）。列表切列表不算编辑结束，
         * 那种切换去同步没有意义。
         */
        if (prev != null && prev != route && prev.contains("{")) {
            vm.sync.autoSync()
        }
    }
    /*
     * 多选模式。
     *
     * 由 ProfileScreen 上报：多选时那一页会在 Scaffold.bottomBar 放「移动 /
     * 删除」操作条，而这里的全局底栏会把它整个盖住。两者只能留一个，
     * 留操作条 —— 那时候用户是在挑东西，导航栏没有用。
     */
    var selectionMode by remember { mutableStateOf(false) }
    // 编辑页全屏，不显示底栏 —— 写东西的时候底部那排图标只是噪音
    val ready by vm.projectsReady.collectAsStateWithLifecycle()
    val projectId by vm.currentProjectId.collectAsStateWithLifecycle()
    val designLanguage by Design.language.collectAsStateWithLifecycle()
    val paper = designLanguage == DesignLanguage.Shujian
    val reduced = com.whitemoon319.ocvault.ui.theme.LocalReduceMotion.current
    var opened by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val library = !opened
    val showBar = projectId.isNotBlank() && TABS.any { it.route == route } && !selectionMode &&
        !(route == "profile" && library)
    LaunchedEffect(ready, projectId) {
        if (ready && projectId.isBlank()) opened = false
    }

    /*
     * 玻璃的采集源。
     *
     * 它必须和**内容层**绑在一起（下面的 Modifier.layerBackdrop），
     * 底栏再用 drawBackdrop 把这一层采样回来做模糊。不挂的话底栏
     * 拿到的是一片空白 —— 这不是「配置错了」，是玻璃的物理前提没了。
     */
    /*
     * 只在支持玻璃的系统上创建。
     *
     * 条件调用 remember 在这里是安全的：这个条件是运行期常量（系统版本），
     * 不会在一次组合里变来变去。这样 SDK < 33 的设备连 miuix 的
     * rememberLayerBackdrop 都不会执行 —— 那是 overrideLibrary 的代价所在，
     * 必须靠「不碰」而不是「报了错再兜」。
     */
    /*
     * 玻璃采样层。
     *
     * 必须用「带绘制回调」的版本，而不是无参的 rememberLayerBackdrop()。
     * 上游 SukiSU 的 rememberBlurBackdrop 也是这么写的：
     *
     *     rememberLayerBackdrop {
     *         drawRect(surfaceColor)   // 先垫底色
     *         drawContent()            // 再画这个节点的内容
     *     }
     *
     * 差别在于：无参版本录到的只有 NavHost 自己的绘制，而 NavHost 是透明的 ——
     * 列表没铺满时底部那一片没有任何绘制，采样拿到空，底部栏 0.4 的表面色叠在
     * 空上就是一块脏灰，看起来像盖了层遮罩，而不是玻璃。
     *
     * 垫上底色之后，采到的就是「背景 + 内容」，和屏幕上真正在栏下方的像素一致。
     */
    /*
     * 垫底用的颜色必须是**不透明**的。
     *
     * 之前这里取的是 MaterialTheme.colorScheme.background，而玻璃模式下
     * toGlass() 已经把它改成了 Color.Transparent —— drawRect(透明) 等于什么都
     * 没画，backdrop 底部那块仍是空的。底栏采样回来就是黑，0.4 的表面色叠在
     * 黑上，整条栏算出来 RGB(94,96,93)，比内容区的 200 暗了 106 级。这正是
     * 「一启用背景图底栏就被压暗」真正的根因，和底栏自己的参数无关。
     *
     * LocalOpaqueColorScheme 是 toGlass() 之前那一份（AppBackgroundHost 提供），
     * 没有背景图时它是 null，回落到当前 scheme 即可。
     */
    val sceneBg = LocalOpaqueColorScheme.current?.background
        ?: MaterialTheme.colorScheme.background
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 600.dp }
    val glassBackdrop = if (showBar && !wide && designLanguage == DesignLanguage.Miuix && LiquidGlass.isSupported()) {
        rememberLayerBackdrop {
            drawRect(sceneBg)
            drawContent()
        }
    } else {
        null
    }

    /* 悬浮胶囊要自己避开系统导航栏，它不像 NavigationBar 那样自动吃 inset */
    val navBarInset = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }

    /*
     * Tab 点击规则，底栏和侧栏共用。
     *
     * ── 点当前 Tab ──
     * 回到它的根页面。原来是「点当前 Tab 什么都不做」，于是
     * 「档案 → 某个角色 → 想回列表」只能靠返回键，那颗「档案」是死的。
     *
     * ── 切 Tab ──
     * 只保留「清到根 + 单例」，不带 saveState / restoreState。
     * 那对组合会让 popUpTo 的目标和 restoreState 撞在一起，等价于
     * 「把刚 pop 掉的那段又放回来」，表现是「点某个 Tab 永远点不进去」。
     * 代价是各 Tab 的子页面不再跨 Tab 保留（在角色页切走，回来回到列表）。
     * 这个代价换来的是「点哪儿去哪儿」，比状态保留重要。
     */
    var fullSection by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(projectId) { if (projectId.isBlank()) fullSection = null }
    val onTabClick: (String) -> Unit = { target ->
        fullSection = null
        opened = true
        if (target == route) {
            nav.popBackStack(target, inclusive = false)
        } else {
            nav.navigate(target) {
                popUpTo(nav.graph.findStartDestination().id) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    @Composable
    fun section(name: String, tools: @Composable () -> Unit) {
        if (fullSection == name) {
            androidx.activity.compose.BackHandler(enabled = !selectionMode) { fullSection = null }
            tools()
            return
        }
        val project by vm.currentProject.collectAsStateWithLifecycle()
        val current = project?.takeIf { it.id == projectId } ?: return
        val actions = LeafActions(vm, { path ->
            if (TABS.any { it.route == path }) onTabClick(path)
            else if (path == "projects" && name == "profile") opened = false
            else nav.navigate(path) { launchSingleTop = true }
        }, { fullSection = name })
        androidx.compose.runtime.key(current.id) {
            val shelf = when (name) {
                "profile" -> com.whitemoon319.ocvault.ui.time.Shelf.Cast
                "world" -> com.whitemoon319.ocvault.ui.time.Shelf.Worlds
                "relation" -> com.whitemoon319.ocvault.ui.time.Shelf.Bonds
                else -> null
            }
            val showingHistory = shelf != null && com.whitemoon319.ocvault.ui.time.showHistoryIfActive(vm, shelf,
                    home = { actions.navigate("projects") }, search = { actions.navigate("search") },
                    settings = { actions.navigate("settings") })
            if (!showingHistory) when (name) {
                "profile" -> CastPage(actions, current)
                "world" -> AtlasPage(actions, current)
                "relation" -> Connections(actions, current)
                "articles" -> WritingPage(actions, current)
                "quiz" -> RehearsalPage(actions, current)
                "timeline" -> CompositionLocalProvider(LocalLeaf provides actions) { tools() }
            }
        }
    }

    if (com.whitemoon319.ocvault.BuildConfig.MULTI_TIMELINE) {
        val destination by vm.projectLines.destination.collectAsStateWithLifecycle()
        LaunchedEffect(destination) {
            if (destination != null && route != "timeline") {
                // Keep the source editor and selection on the back stack.
                opened = true
                nav.navigate("timeline") { launchSingleTop = true }
            }
        }
    }

    LaunchedEffect(ready, projectId, route) {
        if (ready && projectId.isBlank() && route != "profile" && TABS.any { it.route == route }) {
            onTabClick("profile")
        }
    }

    /* 底栏数据。TABS 是顶层 val，NavBarItem 里存的是资源 id，取文案在 composition 内 */
    val barItems = remember {
        TABS.map { NavBarItem(it.route, it.icon, it.labelRes) }
    }

    /*
     * ── 大屏：底栏换侧栏 ────────────────────────────────────────────
     *
     * 600dp 是 Material 的断点，平板横屏、折叠屏展开、分屏的一半都在它之上。
     *
     * 到了这个宽度，底部导航栏是最浪费的一种排法：它占掉整条屏宽（1200dp）
     * 却只放 6 个图标，而内容本来可以往两边长。换成左侧 NavigationRail 之后
     * 内容宽度几乎不变（rail 只吃 80dp），但高度全归内容 —— 平板上一屏能多
     * 看十几行字段。
     */

    /*
     * ── 背景视差 ────────────────────────────────────────────────
     *
     * 把「当前在第几个 Tab」映射成 -1..1 写给背景层，背景图随之前后挪一点，
     * 于是切 Tab 时画面有一层前后关系，而不是五张完全一样的壁纸在换内容。
     *
     * 为什么用 LaunchedEffect 而不是在组合里直接给 target 赋值：组合期写 State
     * 会触发一次额外的重组（backward write）；而「路由变了」这件事本来就发生在
     * 组合之后，放 effect 里更贴合时序。
     *
     * 详情页 / 编辑页（tabIndex < 0）**不动**：从列表点进一个人时，背景若忽然
     * 回到中间，会像换了一个 App。
     *
     * 数值照 MAA-Meow：位移上限 4% 屏宽、恒定放大 1.1 留余量（见 MainActivity）。
     */
    val tabIndex = TABS.indexOfFirst { it.route == route }
    var parallaxTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tabIndex) {
        if (tabIndex >= 0 && TABS.size > 1) {
            parallaxTarget = tabIndex.toFloat() / (TABS.size - 1) * 2f - 1f
        }
    }
    val parallaxAnim by animateFloatAsState(
        targetValue = parallaxTarget,
        animationSpec = tween(durationMillis = if (reduced || paper) 0 else 360),
        label = "backdrop-parallax",
    )
    SideEffect { parallax.floatValue = parallaxAnim }

    /*
     * ── 预测性返回（predictive back）───────────────────────────────
     *
     * 返回手势在手指抬起**之前**就开始把进度交给应用，于是屏幕上可以提前
     * 演出「这一页正在退场」。没有预览的返回是「手一抬，页面没了」，快得
     * 让人不知道自己按的是返回还是误触。
     *
     * 这里只用缩进量这一个信号：整块内容跟着手势缩小，取消就复位。不用水平位移，
     * 因为本项目的六个 Tab 是平级的，横移会暗示「左右还有页」，而实际上
     * 没有。
     *
     * 出场条件 `nav.previousBackStackEntry != null`：
     *   - 六个 Tab 的根页面 → 手势交给系统，系统自己播「退回桌面」的动画
     *   - 详情 / 编辑 / 设置页 → 由下面那个 handler 接管
     */
    val canGoBack = nav.previousBackStackEntry != null
    val backScale = remember { Animatable(1f) }

    /* 手势位移到多少页面就缩多少。0.06 是能感觉到、又不至于让字变形的量 */
    val backShrink = if (com.whitemoon319.ocvault.ui.theme.LocalReduceMotion.current) 0f else 0.06f


    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar && !wide && paper) PaperNavigation(route.orEmpty(), rail = false, select = onTabClick)
        },
    ) { padding ->
        /*
         * 底部让位。
         *
         * 书笺的底栏由 Scaffold 自己占位，padding.calculateBottomPadding()
         * 就是它的高度，NavHost 直接让开。
         *
         * MIUI X 的胶囊是**叠**在内容上的 —— 这里恰恰**不能**给 NavHost 加底部
         * padding：一加，内容就在胶囊上沿被截断，胶囊下面永远是一条死色带，
         * 玻璃也就永远只能采到自己。让位改由各页面在滚动容器上做
         * （`LocalFloatingBarInset`），这样列表背景一路铺到屏幕底、卡片能滑到
         * 胶囊底下，玻璃才有东西可透。
         */
        val miuixBar = showBar && !wide && designLanguage == DesignLanguage.Miuix
        val barReserve = if (miuixBar) 64.dp + com.whitemoon319.ocvault.ui.components.floatingBarGap(navBarInset) else 0.dp
        val navHostBottom = if (miuixBar) 0.dp else padding.calculateBottomPadding()
        /*
         * 把这个高度发给页面：页面里任何「浮在底栏上方」的东西
         * （关系页的抽屉、列表的底部留白）都要靠它避让。
         */
        CompositionLocalProvider(LocalFloatingBarInset provides barReserve) {
        /*
         * 这一层 Box 不只是排版用的。预测性返回的 handler 必须注册在
         * NavHost **之后** —— 理由见下面那段长注释，一句话是「后注册的
         * 回调先被调用」，而「之后」在 Compose 里只能是同一层的后一个子节点。
         */
        Box(Modifier.fillMaxSize()) {
            /*
             * 宽屏侧栏。
             *
             * 叠在 Box 左侧 + 给 NavHost 加 start padding，而不是把整棵树改成
             * Row：预测性返回的 handler 必须和 NavHost 同层、且排在它后面
             * （后注册的回调先被调用）。改成 Row 就要重新确认「谁是同层的后一个
             * 子节点」，那是一个已经踩过坑的地方，不值得为排版再动一次。
             */
            if (wide && showBar && paper) {
                PaperNavigation(route.orEmpty(), rail = true, select = onTabClick)
            } else if (wide && showBar) {
                /*
                 * miuix 的 NavigationRail：参数是 color（不是 containerColor），
                 * 每个 item 的图标是 ImageVector、标签是字符串 —— 它不接 content 槽。
                 */
                top.yukonga.miuix.kmp.basic.NavigationRail(
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    TABS.forEach { tab ->
                        val tabSelected = tab.route == route
                        top.yukonga.miuix.kmp.basic.NavigationRailItem(
                            selected = tabSelected,
                            onClick = { onTabClick(tab.route) },
                            icon = tab.icon,
                            label = tr(tab.labelRes),
                        )
                    }
                }
            }

            NavHost(
                navController = nav,
                startDestination = "profile",
                enterTransition = {
                    if (reduced) androidx.compose.animation.EnterTransition.None
                    else androidx.compose.animation.fadeIn(tween(if (paper) 210 else 270))
                },
                exitTransition = {
                    if (reduced) androidx.compose.animation.ExitTransition.None
                    else androidx.compose.animation.fadeOut(tween(if (paper) 135 else 180))
                },
                /*
                 * 只吃底栏高度。
                 *
                 * 顶部一像素都不要拿 —— 状态栏那块由每个屏幕自己的 TopAppBar
                 * 处理（它的 windowInsets 默认就含 statusBar）。两边都要就是
                 * 吃两次，标题会被推下去一大截。
                 */
                modifier = Modifier
                    /*
                     * 玻璃采样层。
                     *
                     * ── 为什么背景要在层里 ──
                     * NavHost 自己是透明的，列表没铺满时底部那一片没有绘制，
                     * 采样拿到空，0.4 的表面色叠在空上就是一块脏灰。
                     * 底色由 rememberLayerBackdrop 的绘制回调负责垫进去（见上）。
                     *
                     * ── 为什么不能挂在外面那个 Box 上 ──
                     * 底栏是外层 Box 的子节点。层挂在 Box 上就等于把底栏自己也
                     * 录进去，而底栏又要采样这个层 —— RenderNode 自己引用自己，
                     * hwui 在 prepareTreeImpl 里无限递归，直接 SIGSEGV。
                     * 它在 Java 侧不可见：crash buffer 是空的，只有 tombstone。
                     *
                     * 所以层必须挂在 NavHost 上：底栏与它是兄弟节点，不在层内。
                     */
                    .then(
                        if (glassBackdrop != null) Modifier.layerBackdrop(glassBackdrop) else Modifier
                    )
                    .padding(
                        /* 宽屏时让出侧栏的 80dp —— NavigationRail 的默认宽度 */
                        start = if (wide && showBar) 80.dp else 0.dp,
                        bottom = navHostBottom,
                    )
                    /* 返回手势进行中，整块内容按进度缩小，松手再弹回 */
                    .graphicsLayer {
                        scaleX = backScale.value
                        scaleY = backScale.value
                    },
            ) {
                /* 第一屏：选企划。点进去之后其余四个 Tab 才有内容 */
                composable("projects") {
                    ProjectScreen(
                        vm = vm,
                        onOpenProject = { onTabClick("profile") },
                        onSearch = { nav.navigate("search") },
                        onResumeArticle = { nav.navigate("article/$it") },
                        onTimeline = { onTabClick("timeline") },
                        onOpenSettings = { nav.navigate("settings") },
                        /* 从下拉进来的，得能退出去 */
                        onBack = { nav.popBackStack() },
                    )
                }

                /*
                 * 设置是全局页，不属于任何企划，也不进底栏。
                 *
                 * 不在 TABS 里 → showBar 为 false → 自动不显示底部导航栏，
                 * 也不用吃底栏高度。低频动作占一个常驻 Tab 是浪费。
                 */
                composable("settings") {
                    SettingsScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenWallpaper = { nav.navigate("settings/backdrop") },
                        onOpenColor = { nav.navigate("settings/color") },
                        onOpenTrash = { nav.navigate("settings/trash") },
                        onOpenSyncBackend = { nav.navigate("settings/sync-backend") },
                        onOpenAi = { nav.navigate("settings/ai") },
                    )
                }
                /*
                 * 背景二级页。同 MAA-Meow 的 WallpaperSettingsView：
                 * 六个外观项（含三个滑杆）单独一页，设置首页只留入口。
                 * 不在 TABS 里 → showBar 为 false → 自动不显示底栏。
                 */
                composable("settings/backdrop") {
                    WallpaperSettingsScreen(onBack = { nav.popBackStack() })
                }
                /* AI 服务：自带 key 直连 OpenAI 兼容接口，与内置后端二选一 */
                composable("settings/ai") {
                    com.whitemoon319.ocvault.ui.settings.AiSettingsScreen(
                        onBack = { nav.popBackStack() },
                    )
                }
                /* 配色二级页：主题色 / 调色风格 / 色彩规范，从外观组收进来 */
                composable("settings/color") {
                    com.whitemoon319.ocvault.ui.settings.ColorSettingsScreen(
                        onBack = { nav.popBackStack() },
                    )
                }
                /* 回收站。同样不在 TABS 里，进来就没有底栏 */
                composable("settings/sync-backend") {
                    com.whitemoon319.ocvault.ui.settings.SyncBackendScreen(
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("settings/trash") {
                    TrashScreen(vm = vm, onBack = { nav.popBackStack() })
                }

                composable("profile") {
                    if (!ready) return@composable
                    if (projectId.isBlank() || library) {
                        ProjectScreen(vm, onOpenProject = { opened = true },
                            onSearch = { nav.navigate("search") },
                            onResumeArticle = { nav.navigate("article/$it") }, onOpenSettings = { nav.navigate("settings") },
                            onTimeline = { onTabClick("timeline") })
                        return@composable
                    }
                    androidx.activity.compose.BackHandler(enabled = !selectionMode) { opened = false }
                    section("profile") { ProfileScreen(
                        vm = vm,
                        onSlice = { project, id, stamp -> nav.navigate(sliceRoute(project, id, stamp)) },
                        onOpen = { nav.navigate("oc/$it") },
                        onSearch = { nav.navigate("search") },
                        /* 企划管理页不在底栏了，入口在标题下面那个下拉里 */
                        onManageProjects = { fullSection = null; opened = false },
                        onTimeline = { onTabClick("timeline") },
                        onOpenSettings = { nav.navigate("settings") },
                        onSelectionChange = { selectionMode = it },
                    ) }
                }
                /*
                 * 全局搜索。跨企划搜角色 / 设定 / 关系，点结果跳到对应编辑页。
                 *
                 * 分发的三条路由都已在表里；kind 是服务端的 wire 值，
                 * 和编辑页的前缀一一对应。
                 */
                composable("search") {
                    SearchScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpen = { kind, id, projectId ->
                            val route = when (kind) {
                                "oc" -> "oc/$id"
                                "world" -> "world/$id"
                                "relation" -> "relation/$id"
                                "article" -> "article/$id"
                                else -> null
                            }
                            if (route != null) vm.openInProject(projectId, kind, id) { nav.navigate(route) }
                        },
                        onOpenGraph = { id, projectId ->
                            vm.openInProject(projectId, "oc", id) { nav.navigate("relation-graph/$id") }
                        },
                    )
                }
                composable("slice/{project}/{id}/{anchor}?tool={tool}&event={event}", arguments = toolArgument +
                    navArgument("event") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null }) { back ->
                    val project = back.arguments?.getString("project").orEmpty()
                    val id = back.arguments?.getString("id").orEmpty()
                    CharacterScreen(
                        vm, project, id, back.arguments?.getString("anchor").orEmpty(),
                        onSetup = { nav.navigate(setupRoute(project, id, it)) },
                        onChat = { nav.navigate("dialogue/${Uri.encode(it)}") },
                        initialBefore = back.arguments?.getString("tool") in setOf("knowledge-before", "before"),
                        initialEvent = back.arguments?.getString("event"),
                        startPanel = when (back.arguments?.getString("tool")) {
                            "knowledge", "knowledge-before" -> Panel.Knowledge
                            AiTool.Play.name -> Panel.Play
                            AiTool.Review.name -> Panel.Review
                            else -> Panel.Profile
                        },
                    ) { nav.popBackStack() }
                }
                composable(CASTING_ROUTE, arguments = listOf(
                    navArgument("event") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("world") { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null }
                )) { back ->
                    CastingScreen(
                        vm, back.arguments?.getString("project").orEmpty(),
                        back.arguments?.getString("id").orEmpty(),
                        back.arguments?.getString("anchor").orEmpty(),
                        back.arguments?.getString("before").toBoolean(),
                        rootId = back.arguments?.getString("world"),
                        eventId = back.arguments?.getString("event"),
                        onBack = { nav.popBackStack() },
                        onCreated = { id ->
                            if (nav.currentBackStackEntry == back) nav.navigate("dialogue/${Uri.encode(id)}") {
                                popUpTo(CASTING_ROUTE) { inclusive = true }
                            }
                        },
                    )
                }
                composable("groups/{project}?event={event}&members={members}&date={date}&before={before}&point={point}",
                    arguments = listOf("event", "members", "date", "before", "point").map { name ->
                        navArgument(name) { type = androidx.navigation.NavType.StringType; nullable = true; defaultValue = null }
                    }) { entry ->
                    val args = entry.arguments
                    com.whitemoon319.ocvault.ui.roleplay.GroupScreen(vm, args?.getString("project").orEmpty(),
                        args?.getString("event")?.ifBlank { null }, args?.getString("members"), args?.getString("date"),
                        args?.getString("before").toBoolean(), args?.getString("point")) {
                        nav.popBackStack()
                    }
                }
                composable("dialogues/{project}") { back ->
                    val project = requireNotNull(back.arguments?.getString("project"))
                    SessionHistoryScreen(vm, project, { nav.popBackStack() }) { id ->
                        if (nav.currentBackStackEntry == back) nav.navigate("dialogue/${Uri.encode(id)}")
                    }
                }
                composable("dialogue/{session}") { back ->
                    val id = back.arguments?.getString("session").orEmpty()
                    DialogueScreen(vm, id, { nav.navigate("recast/${Uri.encode(id)}") }) { nav.popBackStack() }
                }
                composable("recast/{session}") { back ->
                    RecastScreen(vm, back.arguments?.getString("session").orEmpty(), { nav.popBackStack() }) { id ->
                        if (nav.currentBackStackEntry == back) nav.navigate("dialogue/${Uri.encode(id)}") {
                            popUpTo("recast/{session}") { inclusive = true }
                        }
                    }
                }
                composable("oc/{id}?tool={tool}", arguments = toolArgument) { back ->
                    OcEditScreen(
                        onHub = { nav.navigate(it) },
                        vm = vm,
                        ocId = back.arguments?.getString("id").orEmpty(),
                        openStructure = back.arguments?.getString("tool") == AiTool.Structure.name,
                        openCheck = back.arguments?.getString("tool") == AiTool.Lint.name,
                        onBack = { nav.popBackStack() },
                        onOpenArticle = { nav.navigate("article/$it") },
                        onOpenRelation = { nav.navigate("relation/$it") },
                        onOpenRelationGraph = { nav.navigate("relation-graph/$it") },
                    )
                }

                composable("world") {
                    section("world") {
                        WorldScreen(
                            vm = vm,
                            onOpen = { nav.navigate("world/$it") },
                            onHub = { root, focus -> nav.navigate(worldHubRoute(root, focus)) },
                        )
                    }
                }
                composable("world-hub/{root}/{focus}?at={at}", arguments = listOf(navArgument("at") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                })) { back ->
                    com.whitemoon319.ocvault.ui.world.WorldHub(vm, back.arguments?.getString("root").orEmpty(),
                        back.arguments?.getString("focus").orEmpty(), back.arguments?.getString("at"), { nav.popBackStack() }, { nav.navigate(it) })
                }
                composable("world/{id}") { back ->
                    WorldEditScreen(
                        onHub = { root, focus -> nav.navigate(worldHubRoute(root, focus)) },
                        vm = vm,
                        id = back.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onOpenArticle = { nav.navigate("article/$it") },
                    )
                }

                composable("pair/{project}/{a}/{b}/{anchor}") { entry ->
                    val args = entry.arguments
                    com.whitemoon319.ocvault.ui.relation.PairChronicleScreen(vm,
                        args?.getString("project").orEmpty(), args?.getString("a").orEmpty(),
                        args?.getString("b").orEmpty(), args?.getString("anchor").orEmpty(),
                        open = { if (nav.currentBackStackEntry == entry) nav.navigate(it) },
                        back = { nav.popBackStack() })
                }
                composable("relation") {
                    section("relation") {
                        RelationScreen(
                            vm = vm, onNavigate = { nav.navigate(it) },
                            onOpen = { nav.navigate("relation/$it") },
                            onCreate = { a, b, created -> nav.navigate("relation/$created") },
                        )
                    }
                }
                composable("relation-graph/{focus}") { back ->
                    RelationScreen(
                        vm = vm, onNavigate = { nav.navigate(it) },
                        onOpen = { nav.navigate("relation/$it") },
                        onCreate = { a, b, created -> nav.navigate("relation/$created") },
                        initialFocusId = back.arguments?.getString("focus").orEmpty().ifBlank { null },
                    )
                }
                composable("relation/{id}") { back ->
                    RelationEditScreen(
                        vm = vm,
                        id = back.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                    )
                }

                composable("timeline") {
                    section("timeline") {
                        TimelineScreen(vm, onHub = { nav.navigate(it) }) { nav.navigate("article/$it") }
                    }
                }
                composable("quiz") { section("quiz") { AiHub(vm) { nav.navigate(it) } } }
                composable("ai-pick/{tool}") { back ->
                    val tool = AiTool.valueOf(requireNotNull(back.arguments?.getString("tool")))
                    TargetPicker(vm, tool, { nav.popBackStack() }) { destination ->
                        if (nav.currentBackStackEntry == back) nav.navigate(destination) {
                            popUpTo("ai-pick/{tool}") { inclusive = true }
                        }
                    }
                }
                composable("daily") { QuizScreen(vm) { nav.popBackStack() } }
                composable("articles") { back ->
                    section("articles") {
                        ArticleScreen(vm, onOpen = { nav.navigate("article/$it") }) { pid, id ->
                            if (nav.currentBackStackEntry == back) {
                                nav.navigate("work/${Uri.encode(pid)}" + (id?.let { "?id=${Uri.encode(it)}" } ?: ""))
                            }
                        }
                    }
                }
                composable("work/{pid}?id={id}", arguments = listOf(navArgument("id") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                })) { back ->
                    WorkScreen(vm, back.arguments?.getString("pid").orEmpty(), back.arguments?.getString("id"),
                        onOpen = { nav.navigate("article/$it") },
                        onOc = { nav.navigate("oc/$it") },
                        onTrash = { nav.navigate("settings/trash") },
                        onBack = { if (nav.currentBackStackEntry == back) nav.popBackStack() })
                }
                composable("read/{id}") { back ->
                    ArticleEditScreen(vm = vm, id = back.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() }, onOpenOc = { nav.navigate("oc/$it") },
                        onHub = { nav.navigate(it) }, previewInitially = true)
                }
                composable("article/{id}?tool={tool}", arguments = toolArgument) { back ->
                    ArticleEditScreen(
                        onHub = { nav.navigate(it) },
                        vm = vm,
                        openPolish = back.arguments?.getString("tool") == AiTool.Polish.name,
                        id = back.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        /* 设定速查里点角色：直接进他的编辑页 */
                        onOpenOc = { nav.navigate("oc/$it") },
                    )
                }
            }

            /*
             * ── 为什么这个 handler 写在 NavHost 后面，而不是包在它外面 ──
             *
             * 返回手势最终由 `OnBackPressedDispatcher` 派发，而它是**倒序**
             * 调用的：最后注册的回调最先被调用。Compose 里 `BackHandler` 用
             * DisposableEffect 注册，同一层的兄弟节点按声明顺序注册 —— 所以
             * NavHost 内部那个回调比这里先注册，这里就排在它前面，能拿到
             * 手势进度。
             *
             * 反过来（把这个 handler 包在 NavHost 外面）语法上更自然，但父子
             * 之间是「父先注册、子后注册」，于是 NavHost 抢先 pop，预览动画
             * 一帧都播不出来 —— 表现是「代码在，看着没生效」，最难查的那种。
             */
            PredictiveBackHandler(enabled = canGoBack && !selectionMode && fullSection != route &&
                route?.startsWith("casting/") != true && route?.startsWith("recast/") != true &&
                route?.startsWith("groups/") != true && route != "relation" &&
                route?.startsWith("relation-graph/") != true) { progress ->
                /*
                 * progress 这个 Flow **正常走完**，等于「手指抬起、手势成立」；
                 * 半路被取消，等于「手指往回拖，悔棋」。
                 *
                 * ── 这里踩过一个坑 ─────────────────────────────────
                 *
                 * 第一版我以为抬手之后系统会接着把返回派发给下一个回调
                 * （NavHost 自己），所以只复位了缩放、没 pop。实际不是：
                 * 这个 callback 已经在栈顶把事件消费掉了，系统不会往下传。
                 * 表现是「手势有预览、松手页面不动」—— 返回整个失效，而且
                 * 不报错。
                 */
                var completed = false
                try {
                    progress.collect { event ->
                        backScale.snapTo(1f - backShrink * event.progress.coerceIn(0f, 1f))
                    }
                    /* 走到这里 = 手势成立 */
                    completed = true
                } catch (e: CancellationException) {
                    /* 手势取消：不返回，只复位（finally 里做），取消本身继续上抛 */
                    throw e
                } finally {
                    /*
                     * 只在取消时复位。完成时**不要**复位 —— 那一帧是要切走的，
                     * 先弹回原尺寸再 pop 会闪一下。snapTo 没有挂起点，即便协程
                     * 已取消也照样生效。
                     */
                    if (!completed) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { backScale.snapTo(1f) }
                }
                /*
                 * 手势成立时手动 pop —— 这一步不能省，见上面那段。
                 *
                 * pop 之后**必须**把缩放复位：backScale 是图形层上的常量，页面
                 * 换了它不会自己回到 1，不复位的话上一页退场、新页面却停在缩小
                 * 状态里。pop 成功那一帧用户已经在看新页了，直接 snapTo 看不出来；
                 * pop 失败（栈已空 / 目标不存在）才需要动画，否则画面就永远是瘦的。
                 */
                if (nav.popBackStack()) backScale.snapTo(1f) else backScale.animateTo(1f)
            }

            /*
             * MIUI X 的悬浮胶囊：叠在内容之上。
             *
             * 为什么必须在 Box 的最后一个子节点：
             *   - 绘制顺序在 NavHost 之后 → 压住内容，而不是被内容压住；
             *   - 与 NavHost 共享同一坐标系 → drawBackdrop 采样位置对得上，
             *     玻璃才真的「透出下面的内容」，而不是一层灰膜。
             *
             * 离屏幕底 8dp（SukiSU 的取值）+ 系统手势条高度。
             */
            if (showBar && !wide && designLanguage == DesignLanguage.Miuix) {
                MiuixFloatingBar(
                    items = barItems,
                    selectedRoute = route.orEmpty(),
                    onSelect = { onTabClick(it.route) },
                    backdrop = glassBackdrop,
                    /*
                     * 这里**不能再加底部 padding**。
                     *
                     * 上游 IosLiquidGlassNavigationBar 内部已经写死了
                     *     bottomPaddingValue = floatingBarGap(系统底部边距)
                     * 并把它当作 Box 的 padding(bottom=...)。外面再加一份
                     * 同样的量，栏就会被顶高一倍 —— 表现是「底栏太靠上，
                     * 而且 FAB 让位算出来的位置正好落进栏里」。
                     *
                     * 只留 align。底栏离屏幕底的距离完全由上游决定。
                     */
                    modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
                )
            }
        }
        }
    }
}
