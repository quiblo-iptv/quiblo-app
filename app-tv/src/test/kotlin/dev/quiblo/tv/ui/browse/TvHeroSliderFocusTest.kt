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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.TitleMetadata
import dev.quiblo.feature.browse.HeroItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** The slider on Home, which changes by itself, and the remote that is on it (`BUG-091`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvHeroSliderFocusTest {

    @get:Rule
    val compose = createComposeRule()

    private val items = mutableStateOf(listOf("First", "Second", "Third").mapIndexed(::hero))
    private val played = mutableListOf<String>()

    /** Every eight seconds the title changed and the button under the remote went with the old one. */
    @Test
    fun `the title stays while the remote is on its buttons`() {
        setUp()
        compose.onNodeWithText(PLAY).requestFocus()

        compose.mainClock.advanceTimeBy(3 * CYCLE_MILLIS)

        compose.onNodeWithText(PLAY).assertIsFocused()
        compose.onNodeWithText("First").assertExists()
    }

    @Test
    fun `it goes on changing while the remote is somewhere else`() {
        setUp()

        compose.mainClock.advanceTimeBy(CYCLE_MILLIS + FADE_MILLIS)

        compose.onNodeWithText("Second").assertExists()
        compose.onNodeWithText("First").assertDoesNotExist()
    }

    /** The heart is on the title, so filling it made a new list, and the slider started over with it. */
    @Test
    fun `the heart fills under the remote, on the title it was pressed on`() {
        setUp()
        compose.mainClock.advanceTimeBy(CYCLE_MILLIS + FADE_MILLIS)
        compose.onNodeWithContentDescription(FAVOURITE).requestFocus()

        press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(FADE_MILLIS)

        compose.onNodeWithText("Second").assertExists()
        compose.onNodeWithContentDescription(UNFAVOURITE).assertIsFocused()

        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(listOf("Second"), played)
    }

    private fun setUp() {
        compose.setContent {
            TvHeroSlider(
                items = items.value,
                onPlay = { played += it.name },
                onToggleFavorite = { pressed ->
                    items.value = items.value.map { item ->
                        if (item.channel.id != pressed.id) return@map item
                        item.copy(channel = pressed.copy(isFavorite = !pressed.isFavorite))
                    }
                },
            )
        }
    }

    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }

    private companion object {
        const val PLAY = "Play"
        const val FAVOURITE = "Add to favourites"
        const val UNFAVOURITE = "Remove from favourites"
        const val CYCLE_MILLIS = 8_000L
        const val FADE_MILLIS = 1_000L
    }
}

private fun hero(index: Int, name: String) = HeroItem(
    channel = Channel(
        id = index.toLong(),
        sourceId = 1L,
        name = name,
        streamUrl = "xtream:movie/$index.mkv",
        kind = MediaKind.VOD,
    ),
    metadata = TitleMetadata(overview = "What it is about."),
)
