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
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Quiblo Remote types into the field the remote is on (FEAT-052). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvTypingTest {

    @get:Rule
    val compose = createComposeRule()

    private val typing = TvTyping()
    private var first by mutableStateOf("one")
    private var second by mutableStateOf("two")

    @Test
    fun `it goes into the field with the remote, without the television's keyboard`() {
        show()

        compose.runOnIdle {
            // Two pieces of one long text, before anything is drawn again.
            typing.type(" أهلا")
            typing.type(" بيك")
        }

        compose.waitForIdle()
        assertEquals("one أهلا بيك" to "two", first to second)
        assertFalse(typing.isEditing)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun `it goes where the cursor is in a field that was pressed`() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        assertTrue(typing.isEditing)

        compose.runOnIdle { typing.type("X") }
        compose.runOnIdle { typing.type("Y") }
        compose.waitForIdle()
        assertEquals("onXYe", first)

        compose.runOnIdle { typing.erase() }
        compose.waitForIdle()
        assertEquals("onXe", first)
    }

    @Test
    fun `it follows the remote`() {
        show()
        press(Key.DirectionDown)

        compose.runOnIdle { typing.erase() }

        compose.waitForIdle()
        assertEquals("one" to "tw", first to second)
    }

    @Test
    fun `a letter goes whole, a selection goes at once, and nothing goes from nothing`() {
        fun at(text: String, start: Int, end: Int = start) = TextFieldValue(text, TextRange(start, end))

        assertEquals(at("a", 1), at("a😀", 3).typed(null))
        assertEquals(at("ad", 1), at("abcd", 1, 3).typed(null))
        assertEquals(at("a!d", 2), at("abcd", 3, 1).typed("!"))
        assertEquals(at("ab", 0), at("ab", 0).typed(null))
    }

    private fun show() {
        compose.setContent {
            CompositionLocalProvider(LocalTvTyping provides typing) {
                Column {
                    TvTextField(value = first, onValueChange = { first = it }, label = "first")
                    TvTextField(value = second, onValueChange = { second = it }, label = "second")
                }
            }
        }
        compose.onNodeWithText("one").requestFocus()
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }
}
