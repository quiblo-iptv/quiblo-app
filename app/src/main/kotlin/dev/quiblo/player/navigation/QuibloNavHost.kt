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

package dev.quiblo.player.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.WatchOrigin
import dev.quiblo.feature.browse.HomeScreen
import dev.quiblo.feature.browse.PickScreen
import dev.quiblo.feature.favorites.MyListScreen
import dev.quiblo.feature.live.LiveScreen
import dev.quiblo.feature.player.PlayerScreen
import dev.quiblo.feature.remote.RemoteScreen
import dev.quiblo.feature.series.SeriesDetailScreen
import dev.quiblo.feature.series.SeriesScreen
import dev.quiblo.feature.settings.SettingsScreen
import dev.quiblo.feature.sources.SourcesScreen
import dev.quiblo.feature.vod.MovieDetailScreen
import dev.quiblo.feature.vod.VodScreen

/**
 * The single navigation graph for the app.
 *
 * Every destination is an empty screen at M0. The graph exists now so that adding real
 * content in later milestones is a change to one feature module, not to navigation.
 */
@Composable
fun QuibloNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        // Home, as on the television: where the app opens and where Back comes to rest.
        startDestination = HomeRoute,
        modifier = modifier,
    ) {
        val play: (Channel) -> Unit = { channel ->
            navController.navigate(PlayerRoute(channel.id))
        }

        /*
         * Any title, opened the way its own tab opens it.
         *
         * Home is the one screen holding films, series and — through continue-watching — both at
         * once, so it cannot pick one destination the way Movies or Series do. Deciding by kind
         * here rather than in the screen is what keeps a film opened from Home and the same film
         * opened from Movies arriving on the same screen.
         */
        val open: (Channel) -> Unit = { channel ->
            when (channel.kind) {
                MediaKind.LIVE -> play(channel)
                MediaKind.VOD -> navController.navigate(MovieDetailRoute(channel.id))
                MediaKind.SERIES -> navController.navigate(SeriesDetailRoute(channel.id))
            }
        }

        composable<HomeRoute> {
            HomeScreen(
                onOpen = open,
                // A route's argument, not display text.
                onPick = { kind -> navController.navigate(PickRoute(kind.name)) },
            )
        }
        composable<PickRoute> { entry ->
            PickScreen(
                kind = runCatching { MediaKind.valueOf(entry.toRoute<PickRoute>().kind) }.getOrDefault(MediaKind.VOD),
                onBack = { navController.popBackStack() },
                // Its page said everything a film's page would, and the button on it said Play. A series has
                // no one thing to play, and its page is where the episodes are.
                onPlay = { channel -> if (channel.kind == MediaKind.SERIES) open(channel) else play(channel) },
            )
        }
        composable<LiveRoute> { LiveScreen(onItemClick = play) }
        // Movies open a detail screen rather than playing immediately: resuming should be
        // a choice, and there is nowhere else to offer a plot.
        composable<VodRoute> {
            VodScreen(onItemClick = { channel -> navController.navigate(MovieDetailRoute(channel.id)) })
        }
        composable<MovieDetailRoute> { entry ->
            val route = entry.toRoute<MovieDetailRoute>()
            MovieDetailScreen(
                channelId = route.channelId,
                onBack = { navController.popBackStack() },
                // Another copy of the same film — the 4K one, the subtitled one. It replaces
                // this screen rather than stacking on it: two detail screens for one film is
                // two presses of Back to leave a film the viewer opened once.
                onOpenVersion = { versionId ->
                    navController.navigate(route.copy(channelId = versionId)) {
                        popUpTo(route) { inclusive = true }
                    }
                },
                onPlay = { channel, startMillis ->
                    navController.navigate(
                        PlayerRoute(
                            channelId = channel.id,
                            origin = route.origin,
                            startPositionMillis = startMillis,
                        ),
                    )
                },
            )
        }
        composable<SeriesRoute> {
            SeriesScreen(
                onItemClick = { channel ->
                    navController.navigate(SeriesDetailRoute(channel.id))
                },
            )
        }
        composable<SeriesDetailRoute> { entry ->
            val route = entry.toRoute<SeriesDetailRoute>()
            SeriesDetailScreen(
                channelId = route.channelId,
                onBack = { navController.popBackStack() },
                // Replaces rather than stacks, for the reason the film screen's does.
                onOpenVersion = { versionId ->
                    navController.navigate(route.copy(channelId = versionId)) {
                        popUpTo(route) { inclusive = true }
                    }
                },
                onEpisodeClick = { episode, seriesChannel, startMillis ->
                    navController.navigate(
                        PlayerRoute(
                            channelId = seriesChannel.id,
                            origin = route.origin,
                            streamUrl = episode.streamUrl,
                            title = "${seriesChannel.name} - ${episode.title}",
                            startPositionMillis = startMillis,
                            seasonNumber = episode.seasonNumber,
                            episodeNumber = episode.episodeNumber,
                        ),
                    )
                },
            )
        }
        composable<MyListRoute> {
            MyListScreen(
                onOpen = { channel, section -> navController.navigate(myListDestination(channel, section)) },
            )
        }
        composable<SourcesRoute> { SourcesScreen() }
        composable<SettingsRoute> { SettingsScreen(onOpenRemote = { navController.navigate(RemoteRoute) }) }
        composable<RemoteRoute> { RemoteScreen() }
        composable<PlayerRoute> { entry ->
            val route = entry.toRoute<PlayerRoute>()
            PlayerScreen(
                channelId = route.channelId,
                streamUrl = route.streamUrl,
                title = route.title,
                startPositionMillis = route.startPositionMillis,
                seasonNumber = route.seasonNumber,
                episodeNumber = route.episodeNumber,
                // Unknown names fall back to the ordinary case rather than crashing a player: a
                // route is a serialized string, and a signal is not worth a stack trace.
                origin = runCatching { WatchOrigin.valueOf(route.origin) }.getOrDefault(WatchOrigin.ROW),
                onBack = { navController.popBackStack() },
            )
        }
    }
}
