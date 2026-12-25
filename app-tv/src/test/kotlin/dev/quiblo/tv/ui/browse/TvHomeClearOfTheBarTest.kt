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

package dev.quiblo.tv.ui.browse

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.quiblo.tv.ui.TvTab
import dev.quiblo.tv.ui.TvTopBar
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-122: *Recently added* was written through the word *quiblo*. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvHomeClearOfTheBarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `without a slider the first heading is under the bar and not behind it`() {
        compose.setContent {
            Box {
                Column {
                    TvHomeHeader(items = emptyList(), onPlay = {}, onToggleFavorite = {}, onRefresh = {})
                    Text(HEADING)
                }
                Box(modifier = Modifier.testTag(BAR)) {
                    TvTopBar(
                        tabs = TvTab.entries,
                        selectedTab = 0,
                        onSelect = {},
                        focusRequester = remember { FocusRequester() },
                        onEnterContent = {},
                        onOpenSettings = {},
                        onSwitchProfile = {},
                        activeProfileName = "Sara",
                        activeProfileAvatar = null,
                    )
                }
            }
        }
        compose.waitForIdle()

        val heading = compose.onNodeWithText(HEADING).fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag(BAR).fetchSemanticsNode().boundsInRoot
        assertTrue("the heading starts at ${heading.top}, the bar ends at ${bar.bottom}", heading.top >= bar.bottom)
    }

    private companion object {
        const val HEADING = "Recently added"
        const val BAR = "bar"
    }
}
