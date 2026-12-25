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

package dev.quiblo.tv.ui.player

import android.app.Activity
import android.app.Application
import android.view.KeyEvent
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.tv.di.tvModules
import dev.quiblo.tv.ui.common.TvTextField
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * BUG-131: from Android 16 one press of Back reaches the view on its way down and the dispatcher on its way up.
 *
 * [fromAndroid16] and [beforeAndroid16] are what each of them does with a press, because Robolectric has no Android 16
 * to press it on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvBackIsOneStepTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var activity: Activity
    private lateinit var dispatcher: OnBackPressedDispatcher
    private var timesLeft = 0
    private var text by mutableStateOf("")

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `the player's controls go first and the player at the next press`() {
        showPlayerWithControls()

        fromAndroid16()
        compose.onNodeWithContentDescription(INFORMATION).assertDoesNotExist()
        assertEquals(0, timesLeft)

        fromAndroid16()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `and so they do where the key is all there is`() {
        showPlayerWithControls()

        beforeAndroid16()
        compose.onNodeWithContentDescription(INFORMATION).assertDoesNotExist()
        assertEquals(0, timesLeft)

        beforeAndroid16()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `a field that is being typed in is put down, and its form stays`() {
        showFieldBeingEdited()

        fromAndroid16()

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(0, timesLeft)
    }

    @Test
    fun `and so it is where the key is all there is`() {
        showFieldBeingEdited()

        beforeAndroid16()

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(0, timesLeft)
    }

    /** With the app's own graph, and an address nothing answers at: the controls do not wait for a picture. */
    private fun showPlayerWithControls() {
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(tvModules)
        }
        val request = TvPlaybackRequest.Live(CHANNEL, queue = listOf(CHANNEL), index = 0)
        show { TvPlayerScreen(request, onBack = { timesLeft++ }, onZap = {}, onStepEpisode = {}) }
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription(INFORMATION).assertExists()
    }

    private fun showFieldBeingEdited() {
        show {
            BackHandler { timesLeft++ }
            TvTextField(value = text, onValueChange = { text = it }, label = LABEL)
        }
        compose.onNodeWithText(LABEL).requestFocus()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertExists()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            activity = checkNotNull(LocalActivity.current)
            dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            content()
        }
        compose.waitForIdle()
    }

    private fun fromAndroid16() {
        send(KeyEvent.ACTION_DOWN)
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun beforeAndroid16() {
        send(KeyEvent.ACTION_DOWN)
        send(KeyEvent.ACTION_UP)
    }

    /** A finger is slower than a frame, so what one half of the press changed is on screen before the other. */
    private fun send(action: Int) {
        compose.runOnIdle { activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK)) }
        compose.waitForIdle()
    }

    private companion object {
        const val LABEL = "Address"

        /** From `tv_player_info`, a button that is there whatever is playing. */
        const val INFORMATION = "Playback info"

        val CHANNEL = Channel(
            id = 1L,
            sourceId = 1L,
            name = "News",
            streamUrl = "https://example.invalid/1",
            kind = MediaKind.LIVE,
        )
    }
}
