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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.quiblo.core.model.AspectRatioMode
import dev.quiblo.core.model.SeekInterval
import dev.quiblo.tv.ui.TvTab
import dev.quiblo.tv.ui.TvTopBar
import dev.quiblo.tv.ui.player.TvControlActions
import dev.quiblo.tv.ui.player.TvControlsState
import dev.quiblo.tv.ui.player.TvPlayerControls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The remote on a television set to Arabic, where every row starts from the right (`BUG-093`).
 *
 * What is asked throughout is that an arrow goes where it points. The app's words are English whatever
 * the device speaks, so nothing here is about text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvRightToLeftTest {

    @get:Rule
    val compose = createComposeRule()

    private var selected by mutableIntStateOf(TvTab.FOR_YOU.ordinal)
    private var seekedTo = 0L

    @Test
    fun `left on the bar goes to the tab on the left`() {
        mirrored { Bar() }
        val home = compose.onNodeWithText("Home").fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithText("Search").fetchSemanticsNode().boundsInRoot
        assertTrue("the bar is laid out from the right", search.right <= home.left)

        press(Key.DirectionLeft)
        assertEquals(TvTab.SEARCH.ordinal, selected)

        press(Key.DirectionRight)
        assertEquals(TvTab.FOR_YOU.ordinal, selected)
    }

    @Test
    fun `every button of the player can be reached and left`() {
        mirrored { Controls() }

        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Back 10 seconds").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Forward 10 seconds").assertIsFocused()

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Subtitles").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Audio").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Subtitles").assertIsFocused()
    }

    /** Left was back in time here before this, on a bar that ran the other way. */
    @Test
    fun `left on the timeline is back`() {
        mirrored { Controls() }
        press(Key.DirectionDown)

        press(Key.DirectionLeft)
        compose.mainClock.advanceTimeBy(COMMIT_MILLIS)

        assertEquals(POSITION - STEP_MILLIS, seekedTo)
    }

    @Test
    fun `a row's keys are turned and the rest are not`() {
        val rtl = LayoutDirection.Rtl

        assertEquals(Key.DirectionRight, Key.DirectionLeft.alongTheRow(rtl))
        assertEquals(Key.DirectionLeft, Key.DirectionRight.alongTheRow(rtl))
        assertEquals(Key.DirectionDown, Key.DirectionDown.alongTheRow(rtl))
        assertEquals(Key.DirectionLeft, Key.DirectionLeft.alongTheRow(LayoutDirection.Ltr))
    }

    private fun mirrored(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Composable
    private fun Bar() {
        val focus = remember { FocusRequester() }
        TvTopBar(
            tabs = TvTab.entries,
            selectedTab = selected,
            onSelect = { selected = it },
            focusRequester = focus,
            onEnterContent = {},
            onOpenSettings = {},
            onSwitchProfile = {},
            activeProfileName = null,
            activeProfileAvatar = null,
        )
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    @Composable
    private fun Controls() {
        val focus = remember { FocusRequester() }
        Box(modifier = Modifier.size(width = 960.dp, height = 540.dp)) {
            TvPlayerControls(
                state = TvControlsState(
                    title = "A film",
                    isPlaying = true,
                    isSeekable = true,
                    isLive = false,
                    positionMillis = POSITION,
                    durationMillis = 2_400_000L,
                    seekInterval = SeekInterval.TEN,
                    aspectRatioMode = AspectRatioMode.FIT,
                    hasAudioChoice = true,
                    hasSubtitleChoice = true,
                    hasNextEpisode = false,
                    hasPreviousEpisode = false,
                ),
                actions = ACTIONS.copy(seekTo = { seekedTo = it }),
                playPauseFocus = focus,
            )
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    private companion object {
        const val POSITION = 60_000L
        const val STEP_MILLIS = 10_000L
        const val COMMIT_MILLIS = 5_000L

        val ACTIONS = TvControlActions(
            playPause = {},
            skip = {},
            seekTo = {},
            nextEpisode = {},
            previousEpisode = {},
            openAudio = {},
            openSubtitles = {},
            cycleAspect = {},
        )
    }
}
