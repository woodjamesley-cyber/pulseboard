package com.pulseboard.analytics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.PulseboardApp
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.auth.AuthScreen
import com.pulseboard.analytics.ui.components.AvatarCircle
import com.pulseboard.analytics.ui.components.PulseLogo
import com.pulseboard.analytics.ui.components.Wordmark
import com.pulseboard.analytics.ui.connections.ConnectionsScreen
import com.pulseboard.analytics.ui.content.TopContentScreen
import com.pulseboard.analytics.ui.dashboard.DashboardScreen
import com.pulseboard.analytics.ui.platforms.PlatformDetailScreen
import com.pulseboard.analytics.ui.platforms.PlatformsScreen
import com.pulseboard.analytics.ui.revenue.RevenueScreen
import com.pulseboard.analytics.ui.settings.SettingsScreen
import com.pulseboard.analytics.ui.analytics.AnalyticsScreen
import com.pulseboard.analytics.ui.theme.PulseboardTheme
import com.pulseboard.analytics.ui.theme.pulseColors
import kotlinx.coroutines.launch

class AppNav(private val navController: NavController) {
    fun dashboard() = navController.navigateTop(Routes.DASHBOARD)
    fun platforms() = navController.navigateTop(Routes.PLATFORMS)
    fun analytics() = navController.navigateTop(Routes.ANALYTICS)
    fun revenue() = navController.navigateTop(Routes.REVENUE)
    fun content() = navController.navigateTop(Routes.CONTENT)
    fun connections() = navController.navigate(Routes.CONNECTIONS)
    fun settings() = navController.navigate(Routes.SETTINGS)
    fun platform(platform: Platform) = navController.navigate(Routes.platformDetail(platform.id))
    fun back() {
        if (!navController.popBackStack()) navController.navigateTop(Routes.DASHBOARD)
    }
}

private fun NavController.navigateTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun PulseboardRoot() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as PulseboardApp).container }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val session by container.session.state.collectAsStateWithLifecycle()

    PulseboardTheme(themeMode = settings.themeMode) {
        if (session.authenticated) {
            MainShell(container = container)
        } else {
            AuthScreen(container = container)
        }
    }
}

@Composable
private fun MainShell(container: AppContainer) {
    val navController = rememberNavController()
    val nav = remember(navController) { AppNav(navController) }
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val widthDp = LocalConfiguration.current.screenWidthDp
    val tablet = widthDp >= 760
    val c = pulseColors()
    val shellVm = appViewModel(container) { ShellViewModel(it) }
    val scope = rememberCoroutineScope()

    if (tablet) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            SideNav(
                route = route,
                userName = shellVm.user?.displayName ?: "Creator",
                avatarUrl = shellVm.user?.avatarUrl,
                connectedCount = shellVm.connectedCount,
                onSelect = { item ->
                    when (item.route) {
                        Routes.CONNECTIONS -> nav.connections()
                        Routes.SETTINGS -> nav.settings()
                        else -> navController.navigateTop(item.route)
                    }
                },
                onLogout = { scope.launch { shellVm.logout() } },
            )
            Box(Modifier.weight(1f)) {
                AppNavHost(navController, container, nav, shellVm, Modifier.fillMaxSize())
            }
        }
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                PhoneNavBar(
                    route = route,
                    onSelect = { item -> navController.navigateTop(item.route) },
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                AppNavHost(navController, container, nav, shellVm, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun AppNavHost(
    navController: NavHostController,
    container: AppContainer,
    nav: AppNav,
    shellVm: ShellViewModel,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.DASHBOARD,
        modifier = modifier,
    ) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(container = container, nav = nav, shellVm = shellVm)
        }
        composable(Routes.PLATFORMS) {
            PlatformsScreen(container = container, nav = nav)
        }
        composable(
            route = Routes.PLATFORM_DETAIL,
            arguments = listOf(navArgument("platformId") { type = NavType.StringType }),
        ) { entry ->
            val platform = Platform.fromId(entry.arguments?.getString("platformId")) ?: Platform.YOUTUBE
            PlatformDetailScreen(container = container, nav = nav, platform = platform)
        }
        composable(Routes.ANALYTICS) {
            AnalyticsScreen(container = container, nav = nav)
        }
        composable(Routes.REVENUE) {
            RevenueScreen(container = container, nav = nav)
        }
        composable(Routes.CONTENT) {
            TopContentScreen(container = container, nav = nav)
        }
        composable(Routes.CONNECTIONS) {
            ConnectionsScreen(container = container, nav = nav)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container = container, nav = nav, shellVm = shellVm)
        }
    }
}

@Composable
private fun SideNav(
    route: String?,
    userName: String,
    avatarUrl: String?,
    connectedCount: Int,
    onSelect: (NavItem) -> Unit,
    onLogout: () -> Unit,
) {
    val c = pulseColors()
    Column(
        modifier = Modifier
            .width(248.dp)
            .fillMaxHeight()
            .background(c.card.copy(alpha = if (c.isDark) 0.45f else 0.6f))
            .padding(horizontal = 14.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
            PulseLogo(size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "Pulseboard",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    "Creator analytics",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        (primaryNavItems + secondaryNavItems).forEach { item ->
            SideNavItem(
                item = item,
                selected = route == item.route || (item.route == Routes.PLATFORMS && route == Routes.PLATFORM_DETAIL),
                onClick = { onSelect(item) },
            )
            Spacer(Modifier.height(3.dp))
        }
        Spacer(Modifier.weight(1f))
        if (connectedCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent.copy(alpha = 0.10f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$connectedCount account${if (connectedCount == 1) "" else "s"} syncing",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.accent,
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.card)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AvatarCircle(name = userName, imageUrl = avatarUrl, size = 34.dp)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    userName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("Signed in", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
            }
            IconButton(onClick = onLogout, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Logout, contentDescription = "Sign out", tint = c.textSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SideNavItem(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val c = pulseColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) c.accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            tint = if (selected) c.accent else c.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(11.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) MaterialTheme.colorScheme.onSurface else c.textSecondary,
        )
        if (selected) {
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(c.accent)
            )
        }
    }
}

@Composable
private fun PhoneNavBar(route: String?, onSelect: (NavItem) -> Unit) {
    val c = pulseColors()
    NavigationBar(
        containerColor = c.card,
        tonalElevation = 0.dp,
        modifier = Modifier.navigationBarsPadding(),
    ) {
        primaryNavItems.forEach { item ->
            val selected = route == item.route || (item.route == Routes.PLATFORMS && route == Routes.PLATFORM_DETAIL)
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(item) },
                icon = {
                    Icon(item.icon, contentDescription = item.label, modifier = Modifier.size(20.dp))
                },
                label = {
                    Text(item.shortLabel, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp)
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.accent,
                    selectedTextColor = c.accent,
                    unselectedIconColor = c.textTertiary,
                    unselectedTextColor = c.textTertiary,
                    indicatorColor = c.accent.copy(alpha = 0.14f),
                ),
            )
        }
    }
}

@Composable
fun ScreenScaffold(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val c = pulseColors()
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (onBack != null) 6.dp else 20.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = c.textSecondary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { actions() }
        }
        content()
    }
}
