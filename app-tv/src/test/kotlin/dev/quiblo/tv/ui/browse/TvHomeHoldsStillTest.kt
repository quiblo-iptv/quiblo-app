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

package dev.quiblo.tv.ui.browse

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** Where Home's rows stand, and that they stay there. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvHomeHoldsStillTest {

    @get:Rule
    val compose = createComposeRule()

    /**
     * A series has an episode under its name and a film has not, and the row is as tall as the tallest of what is in
     * sight. Going along it from one to the other moved everything below it up and down by a line.
     */
    @Test
    fun `the row is as tall for a film as it is for an episode`() {
        var entries by mutableStateOf(listOf(EPISODE))
        compose.setContent {
            Box(Modifier.testTag("row")) {
                TvContinueWatchingRow(entries = entries, posters = emptyMap(), onClick = {}, onRemove = {})
            }
        }
        val withAnEpisode = heightOfRow()

        entries = listOf(FILM)
        assertEquals(withAnEpisode, heightOfRow())

        entries = listOf(FILM.copy(title = "النمر هاني"))
        assertEquals(withAnEpisode, heightOfRow())
    }

    private fun heightOfRow() = compose.onNodeWithTag("row").getUnclippedBoundsInRoot().height

    @Test
    fun `the way into Pick for me is in the middle of the page`() {
        compose.setContent {
            Box(Modifier.fillMaxWidth()) {
                TvPickTiles(kinds = listOf(MediaKind.VOD, MediaKind.SERIES), coversOf = { emptyList() }, onPick = {})
            }
        }
        val page = compose.onRoot().getUnclippedBoundsInRoot()
        val film = compose.onNodeWithText("Random movie").getUnclippedBoundsInRoot()
        val series = compose.onNodeWithText("Random series").getUnclippedBoundsInRoot()

        assertEquals((page.width - (series.right - film.left)) / 2, film.left)
    }

    private companion object {
        val FILM = HistoryEntry(
            stableKey = "xtream-vod-1",
            sourceId = 1L,
            kind = MediaKind.VOD,
            title = "Midnight at Pump Nine",
            artworkUrl = null,
            positionMillis = 60_000L,
            durationMillis = 600_000L,
        )
        val EPISODE = FILM.copy(
            stableKey = "xtream-episode-1",
            kind = MediaKind.SERIES,
            title = "Night Ferry",
            seasonNumber = 2,
            episodeNumber = 2,
        )
    }
}
