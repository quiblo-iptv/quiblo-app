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

package dev.quiblo.tv.ui.search

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.SearchUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-128: Right on the last of a few results went up to *Advanced*. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvResultsRowEndsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `right and left stop at the ends of the results`() {
        show()
        compose.onNodeWithText(FIRST).requestFocus()

        press(Key.DirectionRight)
        compose.onNodeWithText(SECOND).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText(SECOND).assertIsFocused()

        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.onNodeWithText(FIRST).assertIsFocused()
    }

    @Test
    fun `up still leaves them`() {
        show()
        compose.onNodeWithText(FIRST).requestFocus()

        press(Key.DirectionUp)

        compose.onNodeWithText(FIRST).assertIsNotFocused()
    }

    private fun show() {
        val films = listOf(film(1, FIRST), film(2, SECOND))
        compose.setContent {
            TvSearchPanel(
                state = SearchUiState(query = "harbour", movies = films),
                onOpen = { _, _ -> },
                onQueryChange = {},
                onSelectGenre = {},
                onSelectYear = {},
                onToggleIncludeHidden = {},
                onToggleIncludeLive = {},
                onToggleAdvanced = {},
                onClear = {},
                onResultVisible = {},
            )
        }
        compose.waitForIdle()
    }

    private fun film(id: Long, name: String) = Channel(
        id = id,
        sourceId = 1L,
        name = name,
        streamUrl = "http://host.invalid/$id",
        kind = MediaKind.VOD,
    )

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private companion object {
        const val FIRST = "Salt Harbour Road"
        const val SECOND = "Harbour Clerks"
    }
}
