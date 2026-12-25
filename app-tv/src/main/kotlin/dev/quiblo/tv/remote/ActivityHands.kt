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

import android.media.AudioManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import dev.quiblo.core.remote.ButtonState
import dev.quiblo.core.remote.RemoteButton
import dev.quiblo.tv.ui.common.TvTyping

/**
 * A phone's presses as the remote's own keys, given to Quiblo's window and to nothing else on the television.
 *
 * They do not pass through Android, which would want a permission no app can have. So what Android does with a key on
 * its way is done here: Back that nobody takes, and the screen that stays on.
 */
internal class ActivityHands(private val activity: ComponentActivity, private val typing: TvTyping) : RemoteHands {

    private val audio: AudioManager = activity.getSystemService(AudioManager::class.java)
    private val view = activity.window.decorView
    private val held = mutableMapOf<RemoteButton, Held>()

    /** A television whose sound is another box's has nothing to turn up. */
    override val buttons: Set<RemoteButton> =
        if (audio.isVolumeFixed) RemoteButton.entries.toSet() - VOLUME.keys else RemoteButton.entries.toSet()

    override fun press(button: RemoteButton, state: ButtonState) {
        stayAwake()
        val volume = VOLUME[button]
        when {
            volume != null -> if (state != ButtonState.UP) {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, volume, AudioManager.FLAG_SHOW_UI)
            }
            button == RemoteButton.ERASE -> if (state != ButtonState.UP) typing.erase()
            else -> key(button, state)
        }
    }

    override fun type(text: String) {
        stayAwake()
        typing.type(text)
    }

    private fun key(button: RemoteButton, state: ButtonState) {
        val now = SystemClock.uptimeMillis()
        if (state == ButtonState.DOWN) held[button] = Held(codeOf(button), since = now)
        val press = held[button] ?: return
        if (state == ButtonState.UP) held -= button
        val action = if (state == ButtonState.UP) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN
        val repeat = if (state == ButtonState.REPEAT) ++press.repeats else 0
        val event = KeyEvent(
            press.since,
            now,
            action,
            press.code,
            repeat,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            0,
            InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD,
        )
        val isTaken = activity.window.callback.dispatchKeyEvent(event)
        if (!isTaken && button == RemoteButton.BACK && state == ButtonState.UP) {
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }

    /** In a field that is being filled in, the centre key would bring the keyboard up again, and Enter is "done". */
    private fun codeOf(button: RemoteButton): Int =
        if (button == RemoteButton.OK && typing.isEditing) KeyEvent.KEYCODE_ENTER else CODES.getValue(button)

    /** Android counts from the last key of its own. Letting go of the screen starts that count again. */
    private fun stayAwake() {
        view.keepScreenOn = true
        view.removeCallbacks(letSleep)
        view.postDelayed(letSleep, AWAKE_MILLIS)
    }

    private val letSleep = Runnable { view.keepScreenOn = false }

    private class Held(val code: Int, val since: Long) {
        var repeats = 0
    }

    private companion object {
        const val AWAKE_MILLIS = 10_000L

        val VOLUME = mapOf(
            RemoteButton.VOLUME_UP to AudioManager.ADJUST_RAISE,
            RemoteButton.VOLUME_DOWN to AudioManager.ADJUST_LOWER,
            RemoteButton.MUTE to AudioManager.ADJUST_TOGGLE_MUTE,
        )

        val CODES = mapOf(
            RemoteButton.UP to KeyEvent.KEYCODE_DPAD_UP,
            RemoteButton.DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
            RemoteButton.LEFT to KeyEvent.KEYCODE_DPAD_LEFT,
            RemoteButton.RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
            RemoteButton.OK to KeyEvent.KEYCODE_DPAD_CENTER,
            RemoteButton.BACK to KeyEvent.KEYCODE_BACK,
            RemoteButton.PLAY_PAUSE to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            RemoteButton.REWIND to KeyEvent.KEYCODE_MEDIA_REWIND,
            RemoteButton.FORWARD to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            RemoteButton.CHANNEL_UP to KeyEvent.KEYCODE_CHANNEL_UP,
            RemoteButton.CHANNEL_DOWN to KeyEvent.KEYCODE_CHANNEL_DOWN,
        )
    }
}
