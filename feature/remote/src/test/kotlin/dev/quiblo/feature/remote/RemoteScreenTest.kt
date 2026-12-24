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

package dev.quiblo.feature.remote

import android.bluetooth.BluetoothClass
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(AndroidJUnit4::class)
@Config(sdk = [ROBOLECTRIC_SDK], qualifiers = "w360dp-h740dp")
class RemoteScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val set = Television("00:00:00:00:00:01", "Living room")

    @Test
    fun `what the permission is for is said before it is asked for`() {
        var asked = 0
        compose.setContent { AskForBluetooth(wasRefused = false, onAllow = { asked++ }, onOpenSettings = {}) }

        compose.onNodeWithText("looks for nothing", substring = true).assertIsDisplayed()
        assertEquals(0, asked)
        compose.onNodeWithText("Allow Bluetooth").performClick()
        assertEquals(1, asked)
    }

    @Test
    fun `a refusal leaves the way through the system's settings`() {
        compose.setContent { AskForBluetooth(wasRefused = true, onAllow = {}, onOpenSettings = {}) }

        compose.onNodeWithText("Open settings").assertIsDisplayed()
    }

    @Test
    fun `a set it knows is one press away`() {
        var chosen: Television? = null
        compose.setContent {
            Connect(LinkState.Waiting(listOf(set)), onTurnOn = {}, onBeFound = {}, onConnect = { chosen = it })
        }

        compose.onNodeWithText("Living room").performClick()

        assertEquals(set, chosen)
    }

    @Test
    fun `Bluetooth that is off can be turned on from here`() {
        var turnedOn = false
        compose.setContent {
            Connect(LinkState.BluetoothOff, onTurnOn = { turnedOn = true }, onBeFound = {}, onConnect = {})
        }

        compose.onNodeWithText("Turn on Bluetooth").performClick()

        assertTrue(turnedOn)
    }

    @Test
    fun `each key of the pad sends its own`() {
        val pressed = mutableListOf<RemoteKey>()
        compose.setContent { Pad(onPress = { pressed += it }) }

        listOf("Up", "Left", "Right", "Down", "Back", "Home", "Rewind", "Play or pause", "Fast forward", "Mute")
            .forEach { compose.onNodeWithContentDescription(it).performScrollTo().performClick() }
        compose.onNodeWithText("OK").performScrollTo().performClick()

        val expected = listOf(
            RemoteKey.UP, RemoteKey.LEFT, RemoteKey.RIGHT, RemoteKey.DOWN, RemoteKey.BACK, RemoteKey.HOME,
            RemoteKey.REWIND, RemoteKey.PLAY_PAUSE, RemoteKey.FORWARD, RemoteKey.MUTE, RemoteKey.OK,
        )
        assertEquals(expected, pressed)
    }

    @Test
    fun `a whole text is sent at once`() {
        val typed = mutableListOf<String>()
        compose.setContent { Pad(onType = { text, _ -> typed += text }) }

        compose.onNodeWithText("Type on the television").performTextInput("http://example.invalid")
        compose.onNodeWithText("Send").performClick()

        assertEquals(listOf("http://example.invalid"), typed)
    }

    @Test
    fun `headphones are not offered as a television, and a box that says nothing is`() {
        assertFalse(mayBeATelevision(deviceClass(BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES)))
        assertFalse(mayBeATelevision(deviceClass(BluetoothClass.Device.WEARABLE_WRIST_WATCH)))
        assertTrue(mayBeATelevision(deviceClass(BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER)))
        assertTrue(mayBeATelevision(null))
    }

    @Composable
    private fun Pad(onPress: (RemoteKey) -> Unit = {}, onType: (String, () -> Unit) -> Unit = { _, _ -> }) = RemotePad(
        name = set.name,
        isUntypable = false,
        onPress = onPress,
        onType = onType,
        modifier = Modifier.verticalScroll(rememberScrollState()),
    )

    /** The constructor takes the whole class of a device and is not public. */
    private fun deviceClass(value: Int): BluetoothClass =
        ReflectionHelpers.callConstructor(BluetoothClass::class.java, ClassParameter.from(Int::class.java, value))
}

/** The newest the runner takes without opening the JDK's own modules to it. */
private const val ROBOLECTRIC_SDK = 34
