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

package dev.quiblo.tv.remote

import android.app.Application
import android.media.AudioManager
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import dev.quiblo.core.remote.ButtonState
import dev.quiblo.core.remote.RemoteButton
import dev.quiblo.tv.ui.common.TvTyping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** A phone's presses as the remote's own keys (FEAT-052). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ActivityHandsTest {

    private val activity = Robolectric.buildActivity(Heard::class.java).setup().get()
    private val typing = TvTyping()
    private val hands = ActivityHands(activity, typing)

    @Test
    fun `a press that is held is one key that repeats`() {
        press(RemoteButton.DOWN, ButtonState.DOWN, ButtonState.REPEAT, ButtonState.REPEAT, ButtonState.UP)

        assertEquals(List(4) { KeyEvent.KEYCODE_DPAD_DOWN }, activity.keys.map { it.keyCode })
        assertEquals(listOf(0, 1, 2, 0), activity.keys.map { it.repeatCount })
        assertEquals(KeyEvent.ACTION_UP, activity.keys.last().action)
        assertEquals(1, activity.keys.map { it.downTime }.distinct().size)
    }

    @Test
    fun `every button but the ones that are no keys is a key of its own`() {
        val keys = RemoteButton.entries.filter {
            activity.keys.clear()
            press(it, ButtonState.DOWN, ButtonState.UP)
            activity.keys.isNotEmpty()
        }

        val sound = setOf(RemoteButton.VOLUME_UP, RemoteButton.VOLUME_DOWN, RemoteButton.MUTE)
        assertEquals(RemoteButton.entries - sound - RemoteButton.ERASE, keys)
    }

    @Test
    fun `Back that nobody takes goes back once, and one that is taken does nothing more`() {
        var backs = 0
        activity.onBackPressedDispatcher.addCallback(
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    backs++
                }
            },
        )

        press(RemoteButton.BACK, ButtonState.DOWN, ButtonState.UP)
        assertEquals(1, backs)

        activity.takes = true
        press(RemoteButton.BACK, ButtonState.DOWN, ButtonState.UP)
        assertEquals(1, backs)
    }

    @Test
    fun `OK in a field that is being filled in is Enter, down and up`() {
        val field = TvTyping.Field(isEditing = true) {}
        typing.take(field)
        press(RemoteButton.OK, ButtonState.DOWN)
        typing.leave(field)
        press(RemoteButton.OK, ButtonState.UP)

        assertEquals(List(2) { KeyEvent.KEYCODE_ENTER }, activity.keys.map { it.keyCode })
    }

    @Test
    fun `erasing goes on while it is held`() {
        val typed = mutableListOf<String?>()
        typing.take(TvTyping.Field(isEditing = false) { typed += it })

        press(RemoteButton.ERASE, ButtonState.DOWN, ButtonState.REPEAT, ButtonState.UP)
        hands.type("a")

        assertEquals(listOf(null, null, "a"), typed)
    }

    @Test
    fun `volume is the television's own`() {
        val audio = activity.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)

        press(RemoteButton.VOLUME_UP, ButtonState.DOWN, ButtonState.REPEAT, ButtonState.UP)

        assertEquals(7, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertTrue(RemoteButton.VOLUME_UP in hands.buttons)
    }

    @Test
    fun `the screen stays on for a moment after a press`() {
        val view = activity.window.decorView
        press(RemoteButton.UP, ButtonState.DOWN)
        assertTrue(view.keepScreenOn)

        ShadowLooper.idleMainLooper(11, TimeUnit.SECONDS)
        assertFalse(view.keepScreenOn)
    }

    private fun press(button: RemoteButton, vararg states: ButtonState) = states.forEach { hands.press(button, it) }

    class Heard : ComponentActivity() {
        val keys = mutableListOf<KeyEvent>()
        var takes = false

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            keys += event
            return takes
        }
    }
}
