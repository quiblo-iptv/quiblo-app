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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Programme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-124: the listing over the channels neither said what was on nor kept the remote. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvGuidePanelTest {

    @get:Rule
    val compose = createComposeRule()

    private val schedule = MutableStateFlow(emptyList<Programme>())
    private var isOpen by mutableStateOf(false)

    @Test
    fun `it still says what is on now once the whole listing has arrived`() {
        schedule.value = listing(firstId = 1)
        open()

        // The provider's full answer is stored again from the start, under ids of its own.
        schedule.value = listing(firstId = 100)
        compose.waitForIdle()

        compose.onNodeWithText("On now").assertIsDisplayed()
    }

    @Test
    fun `the remote does not walk the list behind it`() {
        schedule.value = listing(firstId = 1)
        open()

        press(Key.DirectionUp)
        press(Key.DirectionDown)
        repeat(9) { press(Key.DirectionLeft) }

        compose.onNodeWithText(BEHIND).assertIsNotFocused()
    }

    @Test
    fun `nor when there is no listing to walk`() {
        open()

        compose.onNodeWithText(BEHIND).assertIsNotFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText(BEHIND).assertIsNotFocused()
    }

    private fun open() {
        compose.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(BEHIND, modifier = Modifier.clickable { isOpen = true })
                if (isOpen) {
                    TvGuidePanel(
                        channel = Channel(id = 1, sourceId = 1, name = "One", streamUrl = "http://example.invalid/1"),
                        schedule = schedule,
                        onOpen = {},
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithText(BEHIND).requestFocus()
        press(Key.Enter)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** Three hours round now, an hour each. */
    private fun listing(firstId: Long): List<Programme> {
        val from = System.currentTimeMillis() - HOUR_MILLIS * 3 / 2
        return List(3) { index ->
            Programme(
                id = firstId + index,
                sourceId = 1,
                channelKey = "one",
                title = "Programme $index",
                startEpochMillis = from + index * HOUR_MILLIS,
                endEpochMillis = from + (index + 1) * HOUR_MILLIS,
            )
        }
    }

    private companion object {
        const val BEHIND = "The channel it belongs to"
        const val HOUR_MILLIS = 3_600_000L
    }
}
