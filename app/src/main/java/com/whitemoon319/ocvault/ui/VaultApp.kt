package com.whitemoon319.ocvault.ui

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
import androidx.compose.runtime.getValue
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

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("projects", "企划", Icons.Outlined.Dashboard),
    Tab("profile", "档案", Icons.Outlined.Person),
    Tab("world", "世界", Icons.Outlined.Public),
    Tab("relation", "关系", Icons.Outlined.Hub),
    Tab("quiz", "每日", Icons.Outlined.Psychology),
)

@Composable
fun VaultApp(vm: VaultViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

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
                                if (!selected) {
                                    nav.navigate(tab.route) {
                                        // 切 Tab 不堆栈，回到已有的那个实例
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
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