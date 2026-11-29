package com.pulseboard.analytics.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

object Routes {
    const val DASHBOARD = "dashboard"
    const val PLATFORMS = "platforms"
    const val PLATFORM_DETAIL = "platform/{platformId}"
    const val ANALYTICS = "analytics"
    const val REVENUE = "revenue"
    const val CONTENT = "content"
    const val CONNECTIONS = "connections"
    const val SETTINGS = "settings"

    fun platformDetail(platformId: String) = "platform/$platformId"
}

data class NavItem(
    val route: String,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
)

/** Primary destinations used by both the phone bottom bar and the tablet sidebar. */
val primaryNavItems: List<NavItem> = listOf(
    NavItem(Routes.DASHBOARD, "Dashboard", "Home", Icons.Filled.Dashboard),
    NavItem(Routes.PLATFORMS, "Platforms", "Apps", Icons.Filled.GridView),
    NavItem(Routes.ANALYTICS, "Analytics", "Stats", Icons.Filled.BarChart),
    NavItem(Routes.REVENUE, "Revenue", "Money", Icons.Filled.Payments),
    NavItem(Routes.CONTENT, "Top Content", "Content", Icons.Filled.Leaderboard),
)

val secondaryNavItems: List<NavItem> = listOf(
    NavItem(Routes.CONNECTIONS, "Connections", "Links", Icons.Filled.Link),
    NavItem(Routes.SETTINGS, "Settings", "Settings", Icons.Filled.Settings),
)
