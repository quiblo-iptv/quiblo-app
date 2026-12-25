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

package dev.quiblo.tv.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.quiblo.tv.ui.common.insistOnFocus
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * BUG-125: back on Home, the bar had the remote and did not show it.
 *
 * Home draws a bar of its own, so going there takes one bar away and puts another on the screen. Android gives the
 * focus to the new one while the old one is being taken away, before anything the new one has started is running,
 * and it was told of the focus by an event that nothing was listening for yet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvBarShowsItsFocusTest {

    @get:Rule
    val compose = createComposeRule()

    private var isHome by mutableStateOf(false)
    private lateinit var focusManager: FocusManager

    @Test
    fun `the bar shows that it has the remote after the way back to Home`() {
        compose.setContent {
            focusManager = LocalFocusManager.current
            Shell()
        }
        compose.waitForIdle()

        isHome = true
        compose.waitForIdle()
        compose.onNode(isFocused()).assertExists()
        val focused = picture()
        compose.runOnUiThread { focusManager.clearFocus(force = true) }
        compose.waitForIdle()

        assertFalse("The bar looks the same with the remote and without it.", focused.looksLike(picture()))
    }

    @Composable
    private fun Shell() {
        val bar = remember { FocusRequester() }
        LaunchedEffect(isHome) { bar.insistOnFocus() }
        Box(modifier = Modifier.fillMaxSize()) {
            if (isHome) {
                Bar(TvTab.FOR_YOU, bar)
            } else {
                Column { Bar(TvTab.LIVE, bar) }
                // Android's part of it, at the moment Android does it.
                DisposableEffect(Unit) { onDispose { bar.requestFocus() } }
            }
        }
    }

    @Composable
    private fun Bar(tab: TvTab, focusRequester: FocusRequester) = TvTopBar(
        tabs = TvTab.entries,
        selectedTab = tab.ordinal,
        onSelect = {},
        focusRequester = focusRequester,
        onEnterContent = {},
        onOpenSettings = {},
        onSwitchProfile = {},
        activeProfileName = null,
        activeProfileAvatar = null,
    )

    private fun picture(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    private fun PixelMap.looksLike(other: PixelMap): Boolean =
        (0 until height).all { y -> (0 until width).all { x -> this[x, y] == other[x, y] } }
}
