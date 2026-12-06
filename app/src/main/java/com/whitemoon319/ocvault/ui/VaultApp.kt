package com.whitemoon319.ocvault.ui

import android.widget.Toast
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.whitemoon319.ocvault.R
import com.whitemoon319.ocvault.ui.text.tr
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.whitemoon319.ocvault.ui.profile.OcEditScreen
import com.whitemoon319.ocvault.ui.profile.ProfileScreen
import com.whitemoon319.ocvault.ui.project.ProjectScreen
import com.whitemoon319.ocvault.ui.quiz.QuizScreen
import com.whitemoon319.ocvault.ui.relation.RelationEditScreen
import com.whitemoon319.ocvault.ui.relation.RelationScreen
import com.whitemoon319.ocvault.ui.settings.SettingsScreen
import com.whitemoon319.ocvault.ui.world.WorldEditScreen
import com.whitemoon319.ocvault.ui.world.WorldScreen

private data class Tab(
    val route: String,
    /* 存资源 id 而不是已经取好的字符串：TABS 是顶层 val，取资源得在 composition 里 */
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val TABS = listOf(
    Tab("projects", R.string.tab_projects, Icons.Outlined.Dashboard),
    Tab("profile", R.string.tab_profile, Icons.Outlined.Person),
    Tab("world", R.string.tab_world, Icons.Outlined.Public),
    Tab("relation", R.string.tab_relation, Icons.Outlined.Hub),
    Tab("quiz", R.string.tab_quiz, Icons.Outlined.Psychology),
)

@Composable
fun VaultApp(vm: VaultViewModel = viewModel()) {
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
    LaunchedEffect(Unit) { vm.autoSync() }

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
    LaunchedEffect(vm) {
        vm.hint.collect { msg ->
            Toast.makeText(appCtx, msg, Toast.LENGTH_SHORT).show()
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
            vm.autoSync()
        }
    }

    // 编辑页全屏，不显示底栏 —— 写东西的时候底部那排图标只是噪音
    val showBar = TABS.any { it.route == route }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) {
                NavigationBar(
                    // 底部栏比卡片高一档：它要压住内容，不能和列表卡片同色
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp,
                ) {
                    TABS.forEach { tab ->
                        val selected = route == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (selected) {
                                    /*
                                     * 已经在这个 Tab 上，再点一次回到它的根页面。
                                     *
                                     * 原来这里是 `if (!selected) {...}` —— 点当前 Tab
                                     * 什么都不做。于是「档案 → 某个角色 → 想回列表」
                                     * 只能靠返回键，点底部那颗「档案」是死的。
                                     */
                                    nav.popBackStack(tab.route, inclusive = false)
                                } else {
                                    /*
                                     * 切 Tab。
                                     *
                                     * ── 为什么去掉了 saveState / restoreState ──
                                     *
                                     * 原来是这个组合：
                                     *
                                     *   popUpTo(findStartDestination().id) { saveState = true }
                                     *   launchSingleTop = true
                                     *   restoreState = true
                                     *
                                     * 从「企划」进到「档案」之后（栈：[projects, profile]），
                                     * 再点底部那颗「企划」，会先 pop 掉 profile 并把它的
                                     * 状态存进 backStackMap，然后 navigate("projects")。
                                     * 问题就出在这里：restoreState 会在导航到 projects 时
                                     * 尝试恢复 projects 的已保存状态，而 popUpTo 的目标
                                     * 恰好也是 projects —— 两者撞在一起，等价于「把刚 pop
                                     * 掉的那一段又原样放回来」，于是屏幕上还是档案页，
                                     * 表现就是「点企划永远点不进去」。
                                     *
                                     * 现在只保留「清到根 + 单例」，行为可以一步步推：
                                     *   popUpTo(projects, inclusive = false)  → 栈变成 [projects]
                                     *   launchSingleTop                        → 复用栈顶，不再压一层
                                     *
                                     * 代价是各 Tab 的子页面不再跨 Tab 保留（在角色页切走，
                                     * 回来会回到列表）。这个代价换来的是「点哪儿去哪儿」，
                                     * 比状态保留重要。
                                     */
                                    nav.navigate(tab.route) {
                                        popUpTo(nav.graph.findStartDestination().id) {
                                            inclusive = false
                                        }
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tr(tab.labelRes)) },
                            label = { Text(tr(tab.labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "projects",
            /*
             * 只吃底栏高度。
             *
             * 顶部一像素都不要拿 —— 状态栏那块由每个屏幕自己的 TopAppBar
             * 处理（它的 windowInsets 默认就含 statusBar）。两边都要就是
             * 吃两次，标题会被推下去一大截。
             */
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
        ) {
            /* 第一屏：选企划。点进去之后其余四个 Tab 才有内容 */
            composable("projects") {
                ProjectScreen(
                    vm = vm,
                    onOpenProject = { nav.navigate("profile") },
                    onOpenSettings = { nav.navigate("settings") },
                )
            }

            /*
             * 设置是全局页，不属于任何企划，也不进底栏。
             *
             * 不在 TABS 里 → showBar 为 false → 自动不显示底部导航栏，
             * 也不用吃底栏高度。低频动作占一个常驻 Tab 是浪费。
             */
            composable("settings") {
                SettingsScreen(vm = vm, onBack = { nav.popBackStack() })
            }

            composable("profile") {
                ProfileScreen(
                    vm = vm,
                    onOpen = { nav.navigate("oc/$it") },
                )
            }
            composable("oc/{id}") { back ->
                OcEditScreen(
                    vm = vm,
                    ocId = back.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            }

            composable("world") {
                WorldScreen(
                    vm = vm,
                    onOpen = { nav.navigate("world/$it") },
                )
            }
            composable("world/{id}") { back ->
                WorldEditScreen(
                    vm = vm,
                    id = back.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            }

            composable("relation") {
                RelationScreen(
                    vm = vm,
                    onOpen = { nav.navigate("relation/$it") },
                    onCreate = { a, b, created -> nav.navigate("relation/$created") },
                )
            }
            composable("relation/{id}") { back ->
                RelationEditScreen(
                    vm = vm,
                    id = back.arguments?.getString("id").orEmpty(),
                    onBack = { nav.popBackStack() },
                )
            }

            composable("quiz") { QuizScreen(vm) }
        }
    }
}