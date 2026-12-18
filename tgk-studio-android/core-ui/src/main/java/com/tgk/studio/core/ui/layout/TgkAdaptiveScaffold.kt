package com.tgk.studio.core.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.TgkStudioTheme

@Immutable
data class StudioNavItem(
    val route: TgkRoute,
    val label: String,
    val icon: ImageVector,
    val isPrimaryBar: Boolean = false,
)

fun resolveStudioLayoutMode(
    widthSizeClass: WindowWidthSizeClass,
    heightSizeClass: WindowHeightSizeClass,
    isLandscape: Boolean,
): StudioLayoutMode = when {
    widthSizeClass == WindowWidthSizeClass.Expanded && isLandscape -> StudioLayoutMode.TABLET_LANDSCAPE
    widthSizeClass == WindowWidthSizeClass.Expanded -> StudioLayoutMode.TABLET_PORTRAIT
    widthSizeClass == WindowWidthSizeClass.Medium && !isLandscape -> StudioLayoutMode.TABLET_PORTRAIT
    isLandscape || heightSizeClass == WindowHeightSizeClass.Compact -> StudioLayoutMode.PHONE_LANDSCAPE
    else -> StudioLayoutMode.PHONE_PORTRAIT
}

/**
 * Independent portrait & landscape adaptive chrome for phones and tablets:
 * - Phone Portrait: Bottom NavigationBar (5 primary studio tabs)
 * - Phone Landscape / Tablet Portrait: Compact NavigationRail along the left edge
 * - Tablet Landscape: Permanent NavigationDrawer showing all 11 studio modules
 */
@Composable
fun TgkAdaptiveScaffold(
    layoutMode: StudioLayoutMode,
    navItems: List<StudioNavItem>,
    currentRoute: TgkRoute,
    onSelectRoute: (TgkRoute) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (StudioLayoutMode) -> Unit,
) {
    val colors = TgkStudioTheme.colors

    when (layoutMode) {
        StudioLayoutMode.TABLET_LANDSCAPE -> {
            PermanentNavigationDrawer(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .safeDrawingPadding(),
                drawerContent = {
                    PermanentDrawerSheet(
                        modifier = Modifier.width(248.dp),
                        drawerContainerColor = colors.panelSurface,
                        drawerContentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "TGK STUDIO",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.neonCyan,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                            HorizontalDivider(color = colors.hairlineBorder)
                            Spacer(modifier = Modifier.height(8.dp))
                            navItems.forEach { item ->
                                val selected = item.route == currentRoute
                                NavigationDrawerItem(
                                    selected = selected,
                                    onClick = { onSelectRoute(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1) },
                                    colors = NavigationDrawerItemDefaults.colors(
                                        selectedContainerColor = colors.elevatedSurface,
                                        selectedIconColor = colors.neonCyan,
                                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unselectedContainerColor = colors.panelSurface,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                },
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    content(layoutMode)
                }
            }
        }

        StudioLayoutMode.PHONE_LANDSCAPE,
        StudioLayoutMode.TABLET_PORTRAIT,
        -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .safeDrawingPadding(),
            ) {
                NavigationRail(
                    containerColor = colors.panelSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    navItems.filter { it.isPrimaryBar }.forEach { item ->
                        val selected = item.route == currentRoute
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onSelectRoute(item.route) },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label, maxLines = 1) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = colors.neonCyan,
                                selectedTextColor = colors.neonCyan,
                                indicatorColor = colors.elevatedSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
                VerticalDivider(color = colors.hairlineBorder)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    content(layoutMode)
                }
            }
        }

        StudioLayoutMode.PHONE_PORTRAIT -> {
            Scaffold(
                modifier = modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    Column {
                        HorizontalDivider(color = colors.hairlineBorder)
                        NavigationBar(
                            containerColor = colors.panelSurface,
                            tonalElevation = 0.dp,
                        ) {
                            navItems.filter { it.isPrimaryBar }.forEach { item ->
                                val selected = item.route == currentRoute
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onSelectRoute(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colors.neonCyan,
                                        selectedTextColor = colors.neonCyan,
                                        indicatorColor = colors.neonCyan.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    content(layoutMode)
                }
            }
        }
    }
}

/**
 * Honest architectural foundation screen container used in Phase 1.
 * Explicitly communicates module ownership and upcoming engine wiring with zero fake streaming buttons.
 */
@Composable
fun StudioModuleFoundationView(
    moduleName: String,
    title: String,
    summary: String,
    layoutMode: StudioLayoutMode,
    contracts: List<String>,
    modifier: Modifier = Modifier,
) {
    val colors = TgkStudioTheme.colors
    val spacing = TgkStudioTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = "$moduleName · ${layoutMode.name}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.neonCyan,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panelSurface, MaterialTheme.shapes.medium)
                .border(1.dp, colors.hairlineBorder, MaterialTheme.shapes.medium)
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text(
                text = "Verified Architectural Contracts",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            contracts.forEach { contract ->
                Text(
                    text = "• $contract",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
