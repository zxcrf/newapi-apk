@file:OptIn(ExperimentalMaterial3Api::class)

package com.newapi.admin.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.newapi.admin.Graph
import com.newapi.admin.data.alerts.AlertRules
import com.newapi.admin.data.ops.ChannelFocus
import com.newapi.admin.data.ops.UpstreamFocus
import com.newapi.admin.ui.channels.ChannelEditScreen
import com.newapi.admin.ui.channels.ChannelFilter
import com.newapi.admin.ui.channels.ChannelFilterRequest
import com.newapi.admin.ui.follows.FollowsRequest
import com.newapi.admin.ui.options.OptionsRequest
import com.newapi.admin.ui.upstream.UpstreamRequest
import com.newapi.admin.ui.users.UserFilter
import com.newapi.admin.ui.users.UserFilterRequest
import com.newapi.admin.ui.channels.ChannelsScreen
import com.newapi.admin.ui.common.StepUpHost
import com.newapi.admin.ui.dashboard.DashboardScreen
import com.newapi.admin.ui.follows.FollowsScreen
import com.newapi.admin.ui.login.LoginScreen
import com.newapi.admin.data.model.LogType
import com.newapi.admin.ui.logs.LogFilter
import com.newapi.admin.ui.logs.LogFilterRequest
import com.newapi.admin.ui.logs.LogsScreen
import com.newapi.admin.ui.logs.TimeRange
import com.newapi.admin.ui.more.AccessTokensScreen
import com.newapi.admin.ui.more.MoreScreen
import com.newapi.admin.ui.options.OptionsScreen
import com.newapi.admin.ui.pricing.PricingScreen
import com.newapi.admin.ui.redemptions.RedemptionsScreen
import com.newapi.admin.ui.tokens.TokensScreen
import com.newapi.admin.ui.upstream.UpstreamScreen
import com.newapi.admin.ui.users.UsersScreen
import kotlinx.coroutines.flow.MutableStateFlow

object Routes {
    const val DASHBOARD = "dashboard"
    const val CHANNELS = "channels"
    const val LOGS = "logs"
    const val USERS = "users"
    const val MORE = "more"
    const val TOKENS = "tokens"
    const val REDEMPTIONS = "redemptions"
    const val PRICING = "pricing"
    const val OPTIONS = "options"
    const val FOLLOWS = "follows"
    const val ACCESS_TOKENS = "access_tokens"
    const val UPSTREAM = "upstream"
    const val CHANNEL_EDIT = "channel_edit/{id}"
    fun channelEdit(id: Int) = "channel_edit/$id"
}

/** A screen asked for from outside the UI, by tapping a notification. It waits here while nobody is signed in. */
object RouteRequest {
    val pending = MutableStateFlow<String?>(null)

    /**
     * Takes the route a notification carries, a screen and after a `#` optionally what the alert was about, so that the
     * tap lands on the rows the notification spoke of. False for anything a notification of this app would not ask for.
     */
    fun follow(route: String): Boolean {
        val screen = route.substringBefore('#')
        val about = route.substringAfter('#', "")
        if (screen !in listOf(Routes.UPSTREAM, Routes.CHANNELS, Routes.DASHBOARD)) return false
        when {
            screen == Routes.UPSTREAM -> UpstreamFocus.entries.firstOrNull { it.name == about }?.let { UpstreamRequest.pending.value = it }
            screen == Routes.CHANNELS && about.startsWith(AlertRules.ROUTE_GROUPS) -> ChannelFilterRequest.pending.value = ChannelFilter(
                focus = ChannelFocus.GROUP_FAULT,
                focusGroups = about.removePrefix(AlertRules.ROUTE_GROUPS).split(AlertRules.ROUTE_SEPARATOR).filter { it.isNotBlank() },
            )
            screen == Routes.CHANNELS -> ChannelFocus.entries.firstOrNull { it.name == about && it != ChannelFocus.GROUP_FAULT }?.let { ChannelFilterRequest.pending.value = ChannelFilter(focus = it) }
        }
        pending.value = screen
        return true
    }
}

data class TopLevel(val route: String, val label: String, val icon: ImageVector)

val topLevelDestinations = listOf(
    TopLevel(Routes.DASHBOARD, "概览", Icons.Default.Dashboard),
    TopLevel(Routes.CHANNELS, "渠道", Icons.Default.Dns),
    TopLevel(Routes.LOGS, "日志", Icons.Default.ReceiptLong),
    TopLevel(Routes.USERS, "用户", Icons.Default.People),
    TopLevel(Routes.MORE, "更多", Icons.Default.MoreHoriz),
)

@Composable
fun AppRoot() {
    val auth by Graph.store.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        Graph.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(Unit) {
        Graph.client.sessionLost.collect { reason ->
            Graph.store.clearSession()
            Graph.notify(reason)
        }
    }

    if (!auth.isLoggedIn) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Box(Modifier.padding(padding)) { LoginScreen() }
        }
    } else {
        // A site reached under another address starts over on the overview, so every screen loads from that address.
        key(auth.baseUrl) { MainScaffold(snackbar) }
        StepUpHost()
    }
}

@Composable
private fun MainScaffold(snackbar: SnackbarHostState) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val isTopLevel = topLevelDestinations.any { d -> destination?.hierarchy?.any { it.route == d.route } == true }

    // Hide the bottom navigation while the user scrolls down through content and bring it back on the
    // first upward scroll, so lists get the full screen height.
    var barsVisible by remember { mutableStateOf(true) }
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -4f) barsVisible = false else if (available.y > 4f) barsVisible = true
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(destination?.route) { barsVisible = true }
    // The graph exists only once the NavHost below has been composed, hence the wait for a destination.
    LaunchedEffect(destination != null) {
        if (destination != null) RouteRequest.pending.collect { route ->
            if (route != null) {
                RouteRequest.pending.value = null
                if (topLevelDestinations.any { it.route == route }) navigateTopLevel(nav, route) else nav.navigate(route) { launchSingleTop = true }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            // Screens draw their own top bars; applying the system-bar insets here as well would double the
            // status-bar gap (the inner TopAppBar already pads for it).
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                AnimatedVisibility(
                    visible = !wide && isTopLevel && barsVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + expandVertically(expandFrom = Alignment.Top),
                    exit = slideOutVertically(targetOffsetY = { it }) + shrinkVertically(shrinkTowards = Alignment.Top),
                ) {
                    // 60dp instead of 80: icon and label still fit, and every page gains the difference.
                    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    NavigationBar(Modifier.height(60.dp + inset)) {
                        topLevelDestinations.forEach { d ->
                            val selected = destination?.hierarchy?.any { it.route == d.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(nav, d.route) },
                                icon = { Icon(d.icon, contentDescription = d.label) },
                                label = { Text(d.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .nestedScroll(scrollConnection),
            ) {
                if (wide) {
                    NavigationRail {
                        topLevelDestinations.forEach { d ->
                            val selected = destination?.hierarchy?.any { it.route == d.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(nav, d.route) },
                                icon = { Icon(d.icon, contentDescription = d.label) },
                                label = { Text(d.label) },
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxSize()) { AppNavHost(nav) }
            }
        }
    }
}

private fun navigateTopLevel(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Switches to the channel tab, on what one alert is about when [filter] is given. */
private fun openChannels(nav: NavHostController, filter: ChannelFilter?) {
    if (filter != null) ChannelFilterRequest.pending.value = filter
    navigateTopLevel(nav, Routes.CHANNELS)
}

private fun openUsers(nav: NavHostController, filter: UserFilter?) {
    if (filter != null) UserFilterRequest.pending.value = filter
    navigateTopLevel(nav, Routes.USERS)
}

/** Switches to the log tab with [filter] already applied. */
private fun openLogs(nav: NavHostController, filter: LogFilter) {
    LogFilterRequest.pending.value = filter
    navigateTopLevel(nav, Routes.LOGS)
}

@Composable
private fun AppNavHost(nav: NavHostController) {
    NavHost(navController = nav, startDestination = Routes.DASHBOARD) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                onOpenChannels = { filter -> openChannels(nav, filter) },
                onOpenLogs = { filter -> openLogs(nav, filter) },
                onOpenUsers = { filter -> openUsers(nav, filter) },
                onOpenFollows = { dueOnly -> FollowsRequest.dueOnly.value = dueOnly; nav.navigate(Routes.FOLLOWS) },
                onOpenUpstream = { focus -> UpstreamRequest.pending.value = focus; nav.navigate(Routes.UPSTREAM) },
                onOpenOption = { key -> OptionsRequest.keyword.value = key; nav.navigate(Routes.OPTIONS) },
            )
        }
        composable(Routes.CHANNELS) { ChannelsScreen(onEdit = { id -> nav.navigate(Routes.channelEdit(id)) }, onOpenLogs = { id, errorsOnly -> openLogs(nav, LogFilter(channel = id.toString(), type = if (errorsOnly) LogType.ERROR else LogType.ALL)) }) }
        composable(
            Routes.CHANNEL_EDIT,
            arguments = listOf(navArgument("id") { type = NavType.IntType }),
        ) { entry ->
            val id = entry.arguments?.getInt("id") ?: 0
            ChannelEditScreen(channelId = id, onBack = { nav.popBackStack() })
        }
        composable(Routes.LOGS) { LogsScreen() }
        composable(Routes.USERS) { UsersScreen(onOpenFollows = { nav.navigate(Routes.FOLLOWS) }, onOpenLogs = { name -> openLogs(nav, LogFilter(range = TimeRange.DAYS7, username = name)) }) }
        composable(Routes.MORE) {
            MoreScreen(onNavigate = { route -> nav.navigate(route) })
        }
        composable(Routes.TOKENS) { TokensScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.REDEMPTIONS) { RedemptionsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.PRICING) { PricingScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.FOLLOWS) {
            FollowsScreen(onBack = { nav.popBackStack() }, onAddUsers = { nav.popBackStack(); navigateTopLevel(nav, Routes.USERS) })
        }
        composable(Routes.UPSTREAM) { UpstreamScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.OPTIONS) { OptionsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ACCESS_TOKENS) { AccessTokensScreen(onBack = { nav.popBackStack() }) }
    }
}
