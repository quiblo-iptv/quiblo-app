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

package dev.quiblo.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.data.AppStartup
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.SourceSyncPhase
import dev.quiblo.core.data.StartupState
import dev.quiblo.core.model.Appearance
import dev.quiblo.designsystem.QuibloSplashHost
import dev.quiblo.designsystem.QuibloSplashScreen
import dev.quiblo.designsystem.phone.QuibloTheme
import dev.quiblo.feature.sources.AskForHomeNetwork
import dev.quiblo.player.ui.ConsentGate
import dev.quiblo.player.ui.ProfileGate
import dev.quiblo.player.ui.QuibloApp
import org.koin.android.ext.android.inject

/**
 * The single activity hosting the whole Compose UI.
 */
class MainActivity : ComponentActivity() {

    private val appearanceRepository: PlayerSettingsRepository by inject()
    private val appStartup: AppStartup by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // Saved, not remembered: the activity is recreated on a rotation and on a theme
            // change, and a splash that replays every time one happens is a five-second wall in
            // front of an app the viewer is already inside.
            var showSplash by rememberSaveable { mutableStateOf(true) }

            // Before anything loads: a playlist in the viewer's own home has a question to be asked first.
            AskForHomeNetwork()

            val startupState by appStartup.state.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                if (showSplash) appStartup.ensureSplashReady()
            }

            // Collected here rather than inside the theme so the whole tree recomposes
            // against one value, and a change applies without restarting the app.
            val appearance by appearanceRepository.appearance.collectAsStateWithLifecycle(Appearance())
            QuibloTheme(appearance = appearance) {
                // Flies into the app rather than fading to it. See `QuibloSplashHost`.
                QuibloSplashHost(
                    showSplash = showSplash,
                    splash = { reveal ->
                        QuibloSplashScreen(
                            versionName = BuildConfig.VERSION_NAME,
                            durationMillis = SPLASH_CEILING_MILLIS,
                            isReady = startupState.isReady,
                            isCriticalWorkDone = startupState.isCriticalWorkDone,
                            statusText = startupStatusText(startupState),
                            minDurationMillis = SPLASH_FLOOR_MILLIS,
                            onPrepareReveal = reveal.onPrepare,
                            onRevealStart = reveal.onStart,
                            onSplashComplete = { showSplash = false },
                        )
                    },
                ) {
                    // The gates draw bare columns of text. Without a surface under them their text
                    // is the default content colour, black, which vanished when the phone turned
                    // ink (`BUG-067`). The surface sets the background and `onBackground` for
                    // everything below, the app's own `Scaffold` included.
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        ConsentGate {
                            ProfileGate { QuibloApp() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun startupStatusText(state: StartupState): String? = when (state) {
    StartupState.MigratingDatabase -> stringResource(R.string.splash_migrating)
    is StartupState.IndexingCatalogue -> stringResource(R.string.splash_indexing, state.done, state.total)
    is StartupState.PreparingLibrary -> when (val phase = state.syncPhase) {
        is SourceSyncPhase.Fetching -> stringResource(R.string.splash_fetching, phase.sourceName)
        is SourceSyncPhase.Merging -> stringResource(R.string.splash_merging, phase.itemCount, phase.sourceName)
        null -> stringResource(R.string.splash_preparing)
    }
    StartupState.Ready -> null
}

/**
 * The shortest the splash runs: the mark, the hit, the name and the dive. A launch whose providers
 * have answered by then — or that has none to ask — leaves here, as every launch used to.
 */
private const val SPLASH_FLOOR_MILLIS = 2300L

/**
 * The longest it waits for a provider before showing the app anyway. The television's number, for
 * the television's reason: a server that does not answer is not a phone stuck on a logo.
 */
private const val SPLASH_CEILING_MILLIS = 5000L
