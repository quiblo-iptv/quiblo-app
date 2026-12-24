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

package dev.quiblo.tv.ui.common

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** Where the first letter typed into a field that already holds something goes (`BUG-098`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvTextFieldCursorTest {

    @get:Rule
    val compose = createComposeRule()

    private var text by mutableStateOf(ADDRESS)

    @Test
    fun `typing carries on after what is there`() {
        edit()

        compose.onNode(hasSetTextAction()).performTextInput("/list.m3u")

        assertEquals("$ADDRESS/list.m3u", text)
    }

    @Test
    fun `the cursor can still be walked back into the text`() {
        edit()

        press(Key.DirectionLeft)
        compose.onNode(hasSetTextAction()).performTextInput("X")
        compose.onNode(hasSetTextAction()).performTextInput("Y")

        assertEquals(ADDRESS.dropLast(1) + "XY" + ADDRESS.last(), text)
    }

    /** The clear button beside the search field empties it from outside, while it is being edited. */
    @Test
    fun `a field emptied from outside starts again`() {
        edit()

        text = ""
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("new")

        assertEquals("new", text)
    }

    private fun edit() {
        compose.setContent { TvTextField(value = text, onValueChange = { text = it }, label = "Address") }
        compose.onNodeWithText(ADDRESS).requestFocus()
        press(Key.DirectionCenter)
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private companion object {
        const val ADDRESS = "https://example.invalid"
    }
}
