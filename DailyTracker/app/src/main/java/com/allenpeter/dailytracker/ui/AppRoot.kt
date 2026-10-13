package com.allenpeter.dailytracker.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.ui.calendar.CalendarScreen
import com.allenpeter.dailytracker.ui.daybook.DaybookScreen
import com.allenpeter.dailytracker.ui.entry.EntryScreen
import com.allenpeter.dailytracker.ui.entry.EntryViewModel
import com.allenpeter.dailytracker.ui.settings.SettingsScreen
import com.allenpeter.dailytracker.ui.tasks.TasksScreen
import java.time.LocalDate

object Routes {
    const val TASKS = "tasks"
    const val CALENDAR = "calendar"
    const val DAYBOOK = "daybook"
    const val SETTINGS = "settings"
    const val ENTRY =
        "entry?${EntryViewModel.ARG_ID}={${EntryViewModel.ARG_ID}}" +
            "&${EntryViewModel.ARG_DAY}={${EntryViewModel.ARG_DAY}}" +
            "&${EntryViewModel.ARG_TYPE}={${EntryViewModel.ARG_TYPE}}"

    fun newEntry(day: LocalDate? = null, type: TxType? = null): String = buildString {
        append("entry?")
        append(EntryViewModel.ARG_DAY).append('=').append(day?.toEpochDay() ?: EntryViewModel.NO_DAY)
        if (type != null) append('&').append(EntryViewModel.ARG_TYPE).append('=').append(type.name)
    }

    fun editEntry(id: Long): String = "entry?${EntryViewModel.ARG_ID}=$id"
}

private data class Tab(val route: String, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val tabs = listOf(
    Tab(Routes.TASKS, "Tasks", Icons.Rounded.CheckBox, Icons.Outlined.CheckBox),
    Tab(Routes.CALENDAR, "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    Tab(Routes.DAYBOOK, "Daybook", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    Tab(Routes.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
fun AppRoot(
    shortcut: ShortcutAction?,
    onShortcutHandled: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val messenger = remember(scope, snackbar) { Messenger(scope, snackbar) }
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }
    var focusTaskField by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(shortcut) {
        when (shortcut) {
            ShortcutAction.ADD_ENTRY -> navController.navigate(Routes.newEntry()) { launchSingleTop = true }
            ShortcutAction.ADD_TASK -> {
                navController.navigateTab(Routes.TASKS)
                focusTaskField = true
            }
            null -> Unit
        }
        if (shortcut != null) onShortcutHandled()
    }

    CompositionLocalProvider(LocalMessenger provides messenger) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navController.navigateTab(tab.route) },
                                icon = { Icon(if (selected) tab.selected else tab.unselected, contentDescription = null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.TASKS,
                modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(160)) },
            ) {
                composable(Routes.TASKS) {
                    TasksScreen(focusAddField = focusTaskField, onFocusHandled = { focusTaskField = false })
                }
                composable(Routes.CALENDAR) {
                    CalendarScreen(
                        onAddEntry = { day -> navController.navigate(Routes.newEntry(day)) },
                        onOpenEntry = { id -> navController.navigate(Routes.editEntry(id)) },
                    )
                }
                composable(Routes.DAYBOOK) {
                    DaybookScreen(
                        onAddEntry = { navController.navigate(Routes.newEntry()) },
                        onOpenEntry = { id -> navController.navigate(Routes.editEntry(id)) },
                    )
                }
                composable(Routes.SETTINGS) { SettingsScreen() }
                composable(
                    route = Routes.ENTRY,
                    arguments = listOf(
                        navArgument(EntryViewModel.ARG_ID) {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                        navArgument(EntryViewModel.ARG_DAY) {
                            type = NavType.LongType
                            defaultValue = EntryViewModel.NO_DAY
                        },
                        navArgument(EntryViewModel.ARG_TYPE) {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                    enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(280)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(240)) },
                ) {
                    EntryScreen(onDone = {
                        // Guard against a double pop (Close tapped while a save is finishing).
                        if (navController.currentBackStackEntry?.destination?.route == Routes.ENTRY) {
                            navController.popBackStack()
                        }
                    })
                }
            }
        }
    }
}

/** Bottom-bar navigation: one copy of each tab, with its scroll state kept when switching. */
private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
