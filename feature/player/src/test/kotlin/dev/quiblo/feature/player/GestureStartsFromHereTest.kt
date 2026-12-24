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

package dev.quiblo.feature.player

import android.app.Activity
import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `PlayerTopBarTest`. */
private const val ROBOLECTRIC_SDK = 34
private const val SURFACE = "surface"

/** A drag carries on from where things are, and not from where the last drag left them (`BUG-109`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
class GestureStartsFromHereTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val loudest = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    @Test
    fun `a swipe after the volume keys starts from what the keys left`() {
        val volume = MediaVolume(context)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        compose.setContent {
            Box(
                modifier = Modifier.fillMaxSize().testTag(SURFACE).playerVolumeBrightnessGestures(
                    onFeedback = {},
                    onBrightnessDelta = {},
                    onVolumeDelta = volume::adjustBy,
                    currentBrightness = { 0f },
                    currentVolume = volume::current,
                ),
            )
        }
        swipeOnTheRight { swipe(Offset(right * 0.9f, bottom * 0.9f), Offset(right * 0.9f, bottom * 0.2f)) }
        assertTrue("the first swipe turned it up", volumeNow() > loudest / 2)

        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        swipeOnTheRight { swipe(Offset(right * 0.9f, bottom * 0.5f), Offset(right * 0.9f, bottom * 0.4f)) }

        assertTrue("a small swipe jumped to ${volumeNow()} of $loudest", volumeNow() <= loudest / 4)
    }

    @Test
    fun `the first touch on the brightness starts from the screen as it is`() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        Settings.System.putInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 51)

        val brightness = ScreenBrightness(activity)

        assertEquals(0.2f, brightness.current(), 0.01f)
    }

    private fun swipeOnTheRight(swipe: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag(SURFACE).performTouchInput(swipe)
        compose.waitForIdle()
    }

    private fun volumeNow() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
}
