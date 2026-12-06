package com.whitemoon319.ocvault.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.whitemoon319.ocvault.ui.mine.MineScreen
import com.whitemoon319.ocvault.ui.profile.OcEditScreen
import com.whitemoon319.ocvault.ui.profile.ProfileScreen
import com.whitemoon319.ocvault.ui.quiz.QuizScreen
import com.whitemoon319.ocvault.ui.relation.RelationEditScreen
import com.whitemoon319.ocvault.ui.relation.RelationScreen
import com.whitemoon319.ocvault.ui.world.WorldEditScreen
import com.whitemoon319.ocvault.ui.world.WorldScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("profile", "档案", Icons.Outlined.Person),
    Tab("world", "世界", Icons.Outlined.Public),
    Tab("relation", "关系", Icons.Outlined.Hub),
    Tab("quiz", "每日", Icons.Outlined.Psychology),
    Tab("mine", "我", Icons.Outlined.Tune),
)

@Composable
fun VaultApp(vm: VaultViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    // 编辑页全屏，不显示底栏 —— 写东西的时候底部那排图标只是噪音
    val showBar = TABS.any { it.route == route }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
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
            startDestination = "profile",
            modifier = Modifier.padding(padding),
        ) {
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

            composable("mine") { MineScreen(vm) }
        }
    }
}