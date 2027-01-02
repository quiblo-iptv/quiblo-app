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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Programme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    private var isFavourite by mutableStateOf(false)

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

    /** There was nowhere on the television to say that a channel is a favourite (`BUG-147`). */
    @Test
    fun `up from what is on now is the heart, and down goes back`() {
        schedule.value = listing(firstId = 1)
        open()

        press(Key.DirectionUp)
        compose.onNodeWithText(ADD).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText(REMOVE).assertIsFocused()
        assertTrue(isFavourite)

        press(Key.DirectionDown)
        compose.onNode(isFocused()).assertTextContains("Programme 1")
    }

    @Test
    fun `without a listing the heart is what the remote is on`() {
        open()

        compose.onNodeWithText(ADD).assertIsFocused()
    }

    /** The panel opens while OK is still down, and the rest of that press is nobody's in it. */
    @Test
    fun `holding OK to open it presses nothing in it`() {
        open(
            press = {
                keyDown(Key.DirectionCenter)
                advanceEventTime(HELD_MILLIS)
                keyUp(Key.DirectionCenter)
            },
        )

        compose.onNodeWithText(ADD).assertIsFocused()
        assertFalse(isFavourite)
        press(Key.DirectionCenter)
        assertTrue(isFavourite)
    }

    @Test
    fun `a listing that arrives late leaves the remote where it is being used`() {
        open()
        press(Key.DirectionCenter)

        schedule.value = listing(firstId = 1)
        compose.waitForIdle()

        compose.onNodeWithText(REMOVE).assertIsFocused()
        compose.onNodeWithText("On now").assertIsDisplayed()
    }

    private fun open(press: KeyInjectionScope.() -> Unit = { pressKey(Key.Enter) }) {
        compose.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    BEHIND,
                    modifier = Modifier.combinedClickable(onLongClick = { isOpen = true }) { isOpen = true },
                )
                if (isOpen) {
                    TvGuidePanel(
                        channel = Channel(id = 1, sourceId = 1, name = "One", streamUrl = "http://example.invalid/1"),
                        schedule = schedule,
                        isFavourite = isFavourite,
                        onToggleFavourite = { isFavourite = !isFavourite },
                        onOpen = {},
                        onDismiss = { isOpen = false },
                    )
                }
            }
        }
        compose.onNodeWithText(BEHIND).requestFocus()
        compose.onNode(isFocused()).performKeyInput(press)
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
        const val ADD = "Add to favourites"
        const val REMOVE = "Remove from favourites"

        /** Long past what opens the panel, so that the key repeats into it. */
        const val HELD_MILLIS = 1_500L
    }
}
