/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.quiblo.core.data.LaunchSync
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.designsystem.AmbientColours
import dev.quiblo.designsystem.LocalAmbientArtwork
import dev.quiblo.designsystem.ambientBackdrop
import dev.quiblo.designsystem.driftingGlow
import dev.quiblo.designsystem.rememberAmbient
import dev.quiblo.player.R
import dev.quiblo.player.navigation.MovieDetailRoute
import dev.quiblo.player.navigation.PickRoute
import dev.quiblo.player.navigation.PlayerRoute
import dev.quiblo.player.navigation.QuibloNavHost
import dev.quiblo.player.navigation.RemoteRoute
import dev.quiblo.player.navigation.SeriesDetailRoute
import dev.quiblo.player.navigation.SettingsRoute
import dev.quiblo.player.navigation.TopLevelDestination
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.reflect.KClass

/**
 * The app shell: top bar, bottom navigation and the navigation host.
 *
 * Playback is chrome-free — when the player is on screen the bars are hidden, which is
 * the behaviour AC-PLAY-10 will build on in M2.
 */
@Composable
fun QuibloApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()

    /*
     * The bar as this viewer has arranged it (`029` #5).
     *
     * Read from the repository rather than through a ViewModel of its own: the shell has no state
     * of its own to hold and a ViewModel wrapping one flow would be a class that only forwards.
     * It follows the active profile, so switching person redraws the bar.
     */
    val settings: PlayerSettingsRepository = koinInject()
    val hiddenTabs by settings.hiddenTabs.collectAsStateWithLifecycle(emptySet())
    val destinations = remember(hiddenTabs) { TopLevelDestination.visible(hiddenTabs) }
    val currentDestination = backStackEntry?.destination
    val isPlayer = currentDestination.matches(PlayerRoute::class)

    // Detail screens carry their own app bar, with the item's title and a back arrow. The
    // shell drawing a second one above them stacked two bars and showed "Quiblo" over a
    // screen that already said what it was — a whole row of a tablet's height spent
    // repeating the app's own name.
    val isWholeScreen = currentDestination.isWholeScreen()
    val ownsItsAppBar = isWholeScreen || currentDestination.isTitlePage()

    /*
     * Off a tab that has just been switched off (`029` #5).
     *
     * A viewer who hides the tab they are standing on would otherwise be left on a screen with no
     * way back to it in the bar. The graph opens on Home, which cannot be switched off, so this is
     * only ever that — and Home, always first, is where it lands them.
     *
     * Only the top-level tabs are checked. A film opened from a hidden shelf is not a tab, and a
     * viewer reading one should not be thrown out of it because a switch changed underneath.
     */
    val strandedOn = destinations.takeIf { it.isNotEmpty() }?.let { visible ->
        TopLevelDestination.entries
            .firstOrNull { it !in visible && currentDestination.matches(it.route::class) }
            ?.let { visible.first() }
    }
    LaunchedEffect(strandedOn) {
        strandedOn?.let { navController.navigateSingleTop(it.route) }
    }

    /*
     * The room the catalogue sits in, and it is the shell's to paint.
     *
     * A detail screen knows which poster is on it; only this knows how big the window is.
     * `drawBehind` clips to the node it is on and the pools are sized as fractions of it, so
     * when the film screen painted its own backdrop it painted it inside the Scaffold's content
     * padding — light that stopped in a hard edge under the status bar and above the navigation
     * bar, with plain surface colour either side. Same seam the television had, same answer:
     * one full-bleed layer at the root, fed from wherever. See [LocalAmbientArtwork].
     */
    var ambientArtwork: String? by remember { mutableStateOf(null) }
    val ambient = rememberAmbient(ambientArtwork)

    // Cleared on the way out of any screen that lit it, so backing out of a film does not leave
    // its colours behind an unrelated list.
    DisposableEffect(currentDestination) { onDispose { ambientArtwork = null } }

    /*
     * Who is watching, for the face at the end of the bar.
     *
     * Tapping it puts the chooser back, which is what the television's face does: the chooser is
     * the only place a profile is picked, and `ProfileGate` already stands it in front of the app
     * the moment nobody is active. On a scope that outlives this composition, because signing out
     * is exactly what removes it.
     */
    val profiles: ProfileRepository = koinInject()
    val activeProfile by profiles.activeProfile.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    /*
     * Coming back to the app asks the providers what is new, as opening it does (`BUG-069`).
     *
     * A phone keeps this process for days, so most opens are a return rather than a launch and
     * show no splash. `LaunchSync.checkOnReturn` has a floor of its own, which is what makes it
     * safe to call from every start — a rotation and a glance at a notification included.
     *
     * Not on the player: coming back to a film should cost that film nothing.
     */
    val launchSync: LaunchSync = koinInject()
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!isPlayer) scope.launch { launchSync.checkOnReturn() }
    }

    val isSettings = currentDestination.isInSettings()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        RoomLight(
            ambient = ambient,
            // Light from nowhere when nothing on screen has given any — the television's search
            // glow, spent on the phone's whole catalogue. A phone has no focused poster to light
            // the room from, so without this every tab was the black-on-black the television's
            // ambient light was invented to get away from. The player is the exception: nothing
            // may move behind a picture somebody is watching.
            drift = !isPlayer && ambient == AmbientColours.None,
        )

        CompositionLocalProvider(LocalAmbientArtwork provides { ambientArtwork = it }) {
            Scaffold(
                // Transparent, so the light painted behind this reaches the screen rather than stopping
                // at the Scaffold's own opaque surface.
                containerColor = Color.Transparent,
                // Said outright because it can no longer be worked out (#90). The content colour is
                // derived from the container's, and transparent matches no colour in the scheme, so
                // it fell back to the default of black: every icon nothing tinted — Search, the
                // grid toggle — was drawn black on the dark theme's background. The background
                // behind the transparent container is `background`, so this is its partner.
                contentColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    if (!ownsItsAppBar) {
                        QuibloTopBar(
                            title = stringResource(currentDestination.titleRes()),
                            // Settings is somewhere you go, not a tab you are on, so it gets the
                            // way back that a tab does not need.
                            onBack = if (isSettings) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            onOpenSettings = if (isSettings) {
                                null
                            } else {
                                { navController.navigateSingleTop(SettingsRoute) }
                            },
                            profileName = activeProfile?.name,
                            profileAvatar = activeProfile?.avatar,
                            onSwitchProfile = { scope.launch { profiles.signOut() } },
                            settingsLabel = stringResource(R.string.destination_settings),
                            switchProfileLabel = stringResource(R.string.bar_switch_profile),
                            backLabel = stringResource(R.string.bar_back),
                        )
                    }
                },
                bottomBar = {
                    if (!isWholeScreen) {
                        QuibloTabBar(
                            items = destinations.map { TabBarItem(stringResource(it.labelRes), it.icon) },
                            selectedIndex = destinations.indexOfFirst { currentDestination.matches(it.route::class) },
                            onSelect = { index -> navController.navigateSingleTop(destinations[index].route) },
                        )
                    }
                },
            ) { innerPadding ->
                QuibloNavHost(
                    navController = navController,
                    // Hiding the bars is not enough to reach the screen edges. Scaffold still
                    // reports the window insets in its content padding, so the player was inset by
                    // the status bar height and drew a strip of surface colour above the video.
                    // Full screen has to mean ignoring that padding, not just removing the bars.
                    modifier = if (isPlayer) Modifier else Modifier.padding(innerPadding),
                )
            }
        }
    }
}

/**
 * The light in the room: the artwork's colours when a screen has given some, a slow drifting
 * glow when none has.
 *
 * **Its own layer, on purpose.** Both lights redraw every frame while they move — the glow never
 * stops — and drawn on the shell's root they would invalidate the root's layer, which is the layer
 * the whole catalogue is recorded into. A sibling with a layer of its own re-records only itself,
 * and the grid above it is composited, not redrawn.
 */
@Composable
private fun RoomLight(ambient: AmbientColours, drift: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { }
            .ambientBackdrop(ambient)
            .then(if (drift) Modifier.driftingGlow() else Modifier),
    )
}

private fun NavDestination?.matches(route: KClass<*>): Boolean {
    if (this == null) return false
    return hierarchy.any { it.hasRoute(route) }
}

/**
 * The player and Pick for me, which have neither bar (`FEAT-055`).
 *
 * Pick for me is a card, what it is, three answers and the three so far: there is no height left for tabs, and
 * a thumb swiping cards just above them would change tab. Its own bar has the undo in it.
 */
private fun NavDestination?.isWholeScreen(): Boolean = matches(PlayerRoute::class) || matches(PickRoute::class)

/** A film's page or a series'. */
private fun NavDestination?.isTitlePage(): Boolean =
    matches(MovieDetailRoute::class) || matches(SeriesDetailRoute::class)

/** The remote is a page of Settings, and has the same way back. */
private fun NavDestination?.isInSettings(): Boolean = matches(SettingsRoute::class) || matches(RemoteRoute::class)

/** The top-app-bar title for the destination currently on screen. */
private fun NavDestination?.titleRes(): Int {
    TopLevelDestination.entries.forEach { destination ->
        if (matches(destination.route::class)) return destination.labelRes
    }
    return when {
        matches(SettingsRoute::class) -> R.string.destination_settings
        matches(RemoteRoute::class) -> R.string.destination_remote
        else -> R.string.app_name
    }
}

/**
 * Navigates to a top-level destination without stacking duplicates, preserving each
 * destination's own back stack — the standard Material bottom-bar behaviour.
 */
private fun androidx.navigation.NavHostController.navigateSingleTop(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
