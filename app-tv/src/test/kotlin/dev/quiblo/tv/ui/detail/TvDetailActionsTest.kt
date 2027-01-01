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

package dev.quiblo.tv.ui.detail

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.WatchedChange
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.WATCHED_NOTICE_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** A row of pictures, and the line under them that says which one the remote is on (`FEAT-054`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvDetailActionsTest {

    @get:Rule
    val compose = createComposeRule()

    private var isSeen by mutableStateOf(false)
    private var change by mutableStateOf<WatchedChange?>(null)

    @Before
    fun setUp() {
        compose.setContent {
            Column(modifier = Modifier.size(width = 672.dp, height = 444.dp)) {
                DetailActions(change = change, onChangeRead = { change = null }) {
                    DetailButton(label = PLAY, icon = Icons.Filled.PlayArrow, onClick = {}, isPrimary = true)
                    DetailButton(icon = Icons.Filled.FavoriteBorder, contentDescription = HEART, onClick = {})
                    WatchedButton(
                        isWatched = isSeen,
                        onToggle = {
                            isSeen = !isSeen
                            change = WatchedChange(FILM, removed = emptyList())
                        },
                    )
                }
                Text(text = BELOW)
            }
        }
        compose.onNodeWithText(PLAY).requestFocus()
        compose.waitForIdle()
    }

    @Test
    fun `the line names the button the remote is on, when the button does not`() {
        compose.onNodeWithText(HEART).assertDoesNotExist()

        press(Key.DirectionRight)
        compose.onNodeWithText(HEART).assertIsDisplayed()

        press(Key.DirectionRight)
        compose.onNodeWithText("Mark as watched").assertIsDisplayed()

        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.onNodeWithText(HEART).assertDoesNotExist()
    }

    @Test
    fun `pressing the eye says where the title went, and then what pressing it again would do`() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.mainClock.autoAdvance = false
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Moved to Watched").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(WATCHED_NOTICE_MILLIS)
        compose.onNodeWithText("Moved to Watched").assertDoesNotExist()
        compose.onNodeWithText("Remove from Watched").assertIsDisplayed()
    }

    @Test
    fun `moving on is an answer to it`() {
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.mainClock.autoAdvance = false
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(500)

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionLeft) }
        compose.mainClock.advanceTimeBy(500)

        compose.onNodeWithText("Moved to Watched").assertDoesNotExist()
        compose.onNodeWithText(HEART).assertIsDisplayed()
    }

    /** The page scrolls, and everything under the actions would be moved by a line that came and went. */
    @Test
    fun `nothing under the line moves when it has something to say`() {
        val before = compose.onNodeWithText(BELOW).getUnclippedBoundsInRoot()
        press(Key.DirectionRight)
        assertEquals(before, compose.onNodeWithText(BELOW).getUnclippedBoundsInRoot())
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private companion object {
        const val PLAY = "Play"
        const val HEART = "Add to favourites"
        const val BELOW = "An episode"
        val FILM = Channel(
            id = 1L,
            sourceId = 1L,
            name = "A Film",
            streamUrl = "http://host.invalid/1",
            kind = MediaKind.VOD,
        )
    }
}
