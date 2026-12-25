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

package dev.quiblo.tv.ui.live

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Programme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-123: beside the categories, what is on a channel had the width of two letters. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvChannelRowTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `what is on now can be read beside the categories`() {
        show(Programme(1, sourceId = 1, channelKey = "one", ON_NOW, startEpochMillis = 0, endEpochMillis = 1))

        // From where it starts to where the row ends: Robolectric draws no letters, so the text itself has no width.
        val start = compose.onNodeWithText(ON_NOW, useUnmergedTree = true).getUnclippedBoundsInRoot().left
        val room = BESIDE_THE_CATEGORIES - ROW_PADDING - start
        assertTrue("it has $room and needs $READABLE", room >= READABLE)
    }

    @Test
    fun `without a guide the name has the row to itself`() {
        show(null)

        val width = compose.onNodeWithText(NAME, useUnmergedTree = true).getUnclippedBoundsInRoot().width
        assertTrue("it has $width and needs $ALONE", width >= ALONE)
    }

    private fun show(programme: Programme?) {
        compose.setContent {
            Box(modifier = Modifier.width(BESIDE_THE_CATEGORIES)) {
                ChannelRow(
                    number = 1,
                    channel = Channel(id = 1, sourceId = 1, name = NAME, streamUrl = "http://example.invalid/1"),
                    nowPlaying = programme,
                    onFocused = {},
                    onClick = {},
                    onLongClick = {},
                    focusRequester = null,
                )
            }
        }
        compose.waitForIdle()
    }

    private companion object {
        const val ON_NOW = "The Evening News And The Weather For Tomorrow"
        const val NAME = "UK | A Channel With Quite A Long Name Of Its Own HD"

        /** What the list has on a panel 960 wide once the categories have theirs. */
        val BESIDE_THE_CATEGORIES = 540.dp
        val ROW_PADDING = 16.dp
        val READABLE = 130.dp
        val ALONE = 300.dp
    }
}
