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

package dev.quiblo.tv.ui.remote

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import dev.quiblo.core.remote.KnownPhone
import dev.quiblo.core.remote.ReceiverState
import dev.quiblo.core.remote.SharedKey
import dev.quiblo.tv.remote.RadioState
import dev.quiblo.tv.remote.TvReceiverState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page of Quiblo Remote, with the remote alone (FEAT-052). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvRemoteScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(TvReceiverState(RadioState.ON))
    private val done = mutableListOf<String>()

    @Test
    fun `it shows where the app is, and then the number with the remote on Yes`() {
        show()
        compose.onNodeWithContentDescription("QR code to open on your phone").assertIsDisplayed()
        compose.onNodeWithText("Back").assertIsFocused()

        state = state.copy(near = ReceiverState(ReceiverState.Question("Pixel", "048213")))
        compose.waitForIdle()

        compose.onNodeWithText("048 213").assertIsDisplayed()
        compose.onNodeWithText("Pixel wants to be the remote. Does it show this number?").assertIsDisplayed()
        compose.onNodeWithText("Yes, the same number").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("true", "false"), done)
    }

    @Test
    fun `it lists the phones, and forgetting one leaves the remote somewhere`() {
        state = TvReceiverState(
            RadioState.ON,
            phones = listOf(phone("Pixel"), phone("Galaxy")),
            near = ReceiverState(connected = listOf("Galaxy")),
        )
        show()
        compose.onNodeWithText("It is the remote now.").assertExists()
        compose.onNodeWithText("It is not connected.").assertExists()

        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("Pixel"), done)
        state = state.copy(phones = state.phones.drop(1))
        compose.waitForIdle()

        compose.onNodeWithText("Back").assertIsFocused()
        compose.onNodeWithText("Pixel").assertDoesNotExist()
    }

    @Test
    fun `it asks for the permission only when it is pressed, and says already where the app is`() {
        state = TvReceiverState(RadioState.NOT_ALLOWED)
        show()
        assertEquals(emptyList<String>(), done)
        compose.onNodeWithContentDescription("QR code to open on your phone").assertExists()

        compose.onNodeWithText("Allow").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf("allow"), done)
    }

    private fun phone(name: String) = KnownPhone(name, SharedKey(ByteArray(SharedKey.BYTES)))

    private fun show() {
        compose.setContent {
            TvRemotePage(
                state = state,
                onAnswer = { done += "$it" },
                onForget = { done += it.name },
                onAllow = { done += "allow" },
                onBack = {},
            )
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }
}
