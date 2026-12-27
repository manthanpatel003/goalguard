package com.goalguard.app.ui

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

/** Every place in the app. The first four are the tabs. */
object Routes {
    const val HOME = "home"
    const val LIMITS = "limits"
    const val WEBSITES = "websites"
    const val SETTINGS = "settings"
    const val REMINDER = "reminder"
    const val PROTECTION = "protection"
    const val LAPTOP = "laptop"
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME(Routes.HOME, "Home", GoalIcons.Home),
    LIMITS(Routes.LIMITS, "Limits", GoalIcons.Timer),
    WEBSITES(Routes.WEBSITES, "Websites", GoalIcons.Globe),
    SETTINGS(Routes.SETTINGS, "Settings", GoalIcons.Gear),
}

/** What each destination draws. Kept as slots so navigation knows nothing about app logic. */
class Screens(
    val home: @Composable (open: (String) -> Unit) -> Unit,
    val limits: @Composable (open: (String) -> Unit) -> Unit,
    val websites: @Composable (open: (String) -> Unit) -> Unit,
    val settings: @Composable (open: (String) -> Unit) -> Unit,
    val reminder: @Composable (back: () -> Unit) -> Unit,
    val protection: @Composable (back: () -> Unit) -> Unit,
    val laptop: @Composable (back: () -> Unit) -> Unit,
)

/**
 * Four tabs and three pages behind them. A bar at the bottom on phones, a rail on the side from 600dp, where there is
 * room for it. [start] is only for previews and screenshots.
 */
@Composable
fun AppRoot(screens: Screens, snackbar: SnackbarHostState, start: String = Routes.HOME) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: start
    val tab = Tab.entries.firstOrNull { it.route == route }
    // A page behind a tab still belongs to that tab, which stays marked on the rail.
    val owner = tab ?: Tab.entries.firstOrNull { it.route == nav.previousBackStackEntry?.destination?.route }
    fun select(t: Tab) = nav.navigate(t.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    // A row on one tab can lead to another tab, which is a switch and not a new page.
    fun open(target: String) = Tab.entries.firstOrNull { it.route == target }?.let(::select) ?: nav.navigate(target) { launchSingleTop = true }
    // Only a page behind a tab can go back. A second tap during the animation must not take the tab away too.
    val back: () -> Unit = { if (Tab.entries.none { it.route == nav.currentDestination?.route }) nav.popBackStack() }
    // On the rail, the marked tab leads back to its own first page.
    fun choose(t: Tab) { if (tab == null && t == owner) nav.popBackStack(t.route, inclusive = false) else select(t) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize()) {
            // Clear of the camera cutout too, which sits on this side when the phone is turned.
            val railInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
            if (rail) NavigationRail(
                containerColor = MaterialTheme.colorScheme.surfaceContainer, header = { BrandMark(Modifier.padding(top = Space.m)) }, windowInsets = railInsets,
            ) {
                Spacer(Modifier.weight(1f))
                for (t in Tab.entries) NavigationRailItem(t == owner, { choose(t) }, { Icon(t.icon, null) }, label = { Text(t.label) })
                Spacer(Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).then(if (rail) Modifier.consumeWindowInsets(railInsets.only(WindowInsetsSides.Start)) else Modifier)) {
                val bar = !rail && tab != null
                Box(Modifier.weight(1f).then(if (bar) Modifier.consumeWindowInsets(NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)) else Modifier)) {
                    NavHost(
                        nav, start, Modifier.fillMaxSize(),
                        enterTransition = { if (isDetail(targetState)) slideInHorizontally(Motion.spatial()) { it / 3 } + fadeIn(Motion.effects()) else fadeIn(Motion.effects()) },
                        exitTransition = { fadeOut(Motion.effects()) },
                        popEnterTransition = { fadeIn(Motion.effects()) },
                        popExitTransition = { if (isDetail(initialState)) slideOutHorizontally(Motion.spatial()) { it / 3 } + fadeOut(Motion.effects()) else fadeOut(Motion.effects()) },
                    ) {
                        composable(Routes.HOME) { screens.home(::open) }
                        composable(Routes.LIMITS) { screens.limits(::open) }
                        composable(Routes.WEBSITES) { screens.websites(::open) }
                        composable(Routes.SETTINGS) { screens.settings(::open) }
                        composable(Routes.REMINDER) { screens.reminder(back) }
                        composable(Routes.PROTECTION) { screens.protection(back) }
                        composable(Routes.LAPTOP) { screens.laptop(back) }
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = Space.maxContent))
                }
                // Four labels share the width, so very large text stops growing here and stays whole.
                if (bar) CompositionLocalProvider(LocalDensity provides LocalDensity.current.let { Density(it.density, minOf(it.fontScale, 1.3f)) }) {
                    NavigationBar {
                        for (t in Tab.entries) NavigationBarItem(t == tab, { select(t) }, { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) })
                    }
                }
            }
        }
    }
}

private fun isDetail(entry: NavBackStackEntry) = Tab.entries.none { it.route == entry.destination.route }
