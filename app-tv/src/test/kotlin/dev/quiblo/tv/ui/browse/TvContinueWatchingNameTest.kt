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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** *Continue watching* was the one row with the provider's own spelling of a name (`BUG-139`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvContinueWatchingNameTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a film has the name it has on every other screen`() {
        compose.setContent {
            TvContinueWatchingRow(entries = listOf(FILM), posters = emptyMap(), onClick = {}, onRemove = {})
        }

        compose.onNodeWithText("Midnight at Pump Nine").assertExists()
    }

    private companion object {
        val FILM = HistoryEntry(
            stableKey = "xtream-vod-1",
            sourceId = 1L,
            kind = MediaKind.VOD,
            title = "Midnight at Pump Nine [SD] 2003",
            artworkUrl = null,
            positionMillis = 60_000L,
            durationMillis = 600_000L,
        )
    }
}
