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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.LiveFormat
import dev.quiblo.feature.settings.TmdbCheck
import dev.quiblo.tv.ui.settings.TmdbKeyRow
import dev.quiblo.tv.ui.sources.TvAddSourceForm
import dev.quiblo.tv.ui.sources.TvEditSourceForm
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * Down from the last field, then OK, is how a form is sent with a remote (`BUG-117`).
 *
 * The button nearest to the middle of a wide field was the one that throws the form away.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvFormButtonsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `down from the password lands on save`() {
        show { TvAddSourceForm(remember { FocusRequester() }, { _, _ -> true }, { _, _, _, _ -> true }, onCancel = {}) }
        leave("Password (Xtream only)", Key.DirectionDown)

        compose.onNodeWithText("Save").assertIsFocused()
    }

    @Test
    fun `right from save is still the button beside it`() {
        show { TvAddSourceForm(remember { FocusRequester() }, { _, _ -> true }, { _, _, _, _ -> true }, onCancel = {}) }
        leave("Password (Xtream only)", Key.DirectionDown)
        press(Key.DirectionRight)

        compose.onNodeWithText("Cancel").assertIsFocused()
    }

    @Test
    fun `down from the address of a playlist being changed lands on save`() {
        show {
            TvEditSourceForm(
                focusRequester = remember { FocusRequester() },
                initialName = "Home",
                initialUrl = "http://example.invalid/list.m3u",
                initialUsername = "",
                isAccount = false,
                initialLiveFormat = LiveFormat.AUTO,
                onSave = { _, _, _, _, _ -> true },
                onCancel = {},
            )
        }
        leave("http://example.invalid/list.m3u", Key.DirectionDown)

        compose.onNodeWithText("Save and reload").assertIsFocused()
    }

    @Test
    fun `down from the film database's key lands on save`() {
        show { TmdbKeyRow(currentKey = null, check = TmdbCheck.Idle, onSave = {}, onClear = {}) }
        leave("API key", Key.DirectionDown)

        compose.onNodeWithText("Save").assertIsFocused()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { content() } }
        compose.waitForIdle()
    }

    private fun leave(field: String, key: Key) {
        compose.onNodeWithText(field).requestFocus()
        compose.waitForIdle()
        press(key)
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }
}
