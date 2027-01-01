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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Episode
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Season
import dev.quiblo.core.model.SeriesDetails
import dev.quiblo.feature.series.SeriesDetailUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** A series that is begun is begun at its beginning, whatever is stored for its first episode (`BUG-146`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvSeriesFromTheStartTest {

    @get:Rule
    val compose = createComposeRule()

    private val episodes = (1..2).map { number ->
        Episode(
            id = "$number",
            title = "Episode $number",
            seasonNumber = 1,
            episodeNumber = number,
            streamUrl = "xtream:series/$number.mkv",
        )
    }
    private val series = SeriesDetailUiState.Success(
        channel = Channel(
            id = 1L,
            sourceId = 1L,
            name = "A Series",
            streamUrl = "xtream:series/1",
            kind = MediaKind.SERIES,
        ),
        details = SeriesDetails(seriesId = "1", title = "A Series", seasons = listOf(Season(1, "", episodes))),
        firstEpisode = episodes[0],
    )
    private val played = mutableListOf<Pair<String, Long?>>()

    @Test
    fun `from the start is the beginning of the first episode`() {
        show(series.copy(resumeEpisode = episodes[1], resumePositionMillis = 90_000L))

        compose.onAllNodes(hasContentDescription("From the start")).onFirst().performClick()

        assertEquals(listOf("1" to 0L), played)
    }

    @Test
    fun `and so is play`() {
        show(series)

        compose.onAllNodes(hasText("Play")).onFirst().performClick()

        assertEquals(listOf("1" to 0L), played)
    }

    @Test
    fun `and watch again, once it was seen`() {
        show(series.copy(watchedAtEpochMillis = 1L))

        compose.onAllNodes(hasText("Watch again")).onFirst().performClick()

        assertEquals(listOf("1" to 0L), played)
    }

    private fun show(state: SeriesDetailUiState.Success) {
        compose.setContent {
            Loaded(
                state = state,
                onPlayEpisode = { episode, _, startAt -> played += episode.id to startAt },
                onToggleFavorite = {},
                onToggleWatched = {},
                onWatchedChangeRead = {},
                onRemoveFromHistory = {},
                onRefreshMetadata = {},
                onRate = {},
                onMerged = {},
                onDescending = {},
                onSelectVersion = {},
                focusEpisodeId = null,
            )
        }
        compose.waitForIdle()
    }
}
