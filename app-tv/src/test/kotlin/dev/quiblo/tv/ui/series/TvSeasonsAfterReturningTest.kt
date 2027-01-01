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

package dev.quiblo.tv.ui.series

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import dev.quiblo.core.data.MERGED_SEASON_NUMBER
import dev.quiblo.core.data.SeriesPreference
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Episode
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Season
import dev.quiblo.core.model.SeriesDetails
import dev.quiblo.feature.series.SeriesDetailUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** Changing how a series is laid out, having come back to it from an episode (`BUG-094`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvSeasonsAfterReturningTest {

    @get:Rule
    val compose = createComposeRule()

    private val seasons = listOf(season(1), season(2), season(3))
    private var state by mutableStateOf(state(SeriesPreference(), seasons))

    @Test
    fun `merging the seasons shows every episode`() {
        returnTo("3-1")
        assertListed("Episode 3-1")

        state = state(
            SeriesPreference(isMerged = true),
            listOf(Season(MERGED_SEASON_NUMBER, "", seasons.flatMap { it.episodes })),
        )

        assertListed("Episode 1-1")
        assertListed("Episode 3-1")
    }

    /** Turned over, the same season is somewhere else in the row. */
    @Test
    fun `newest first stays on the season that was open`() {
        returnTo("3-1")

        state = state(SeriesPreference(isDescending = true), seasons.reversed())

        assertListed("Episode 3-1")
    }

    private fun returnTo(episodeId: String) {
        compose.setContent {
            Loaded(
                state = state,
                onPlayEpisode = { _, _, _ -> },
                onToggleFavorite = {},
                onToggleWatched = {},
                onWatchedChangeRead = {},
                onRemoveFromHistory = {},
                onRefreshMetadata = {},
                onRate = {},
                onMerged = {},
                onDescending = {},
                onSelectVersion = {},
                focusEpisodeId = episodeId,
            )
        }
        compose.waitForIdle()
    }

    /** Scrolled to, because the list only builds what is on screen. Fails when it is not in it. */
    private fun assertListed(title: String) {
        compose.onAllNodes(hasScrollToNodeAction()).onFirst()
            .performScrollToNode(hasText(title, substring = true))
    }

    private fun state(preference: SeriesPreference, arranged: List<Season>) = SeriesDetailUiState.Success(
        channel = Channel(
            id = 1L,
            sourceId = 1L,
            name = "A Series",
            streamUrl = "xtream:series/1",
            kind = MediaKind.SERIES,
        ),
        details = SeriesDetails(seriesId = "1", title = "A Series", seasons = seasons),
        preference = preference,
        seasons = arranged,
    )

    private fun season(number: Int) = Season(
        seasonNumber = number,
        name = "Season $number",
        episodes = (1..3).map { episode ->
            Episode(
                id = "$number-$episode",
                title = "Episode $number-$episode",
                seasonNumber = number,
                episodeNumber = episode,
                streamUrl = "xtream:series/$number$episode.mkv",
            )
        },
    )
}
