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

package dev.quiblo.feature.settings

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.MetadataScanState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * Button labels in the settings cards read across, on a narrow phone (`BUG-068`).
 *
 * The film information card put *Save and check*, *Turn off* and *Get a key* in one row. On a
 * 360dp phone the three are wider than the card, and a row hands whatever is left to its last
 * child — so *Get a key* was drawn one or two letters to a line down the card's right edge. The
 * buttons now flow onto a second line; these draw the cards at that width and count the lines
 * each label was laid out in.
 *
 * Lines rather than pixels, because "one line" is the property a viewer sees, and it survives any
 * later change to the button's padding or the type scale.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
// Native graphics: real fonts measure real text. The legacy mode measures every string as if it
// had no width, so a label squeezed to a letter a line would pass as one line.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NarrowSettingsButtonsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the film information buttons are each one line on a narrow phone`() {
        show { FilmInformation() }

        assertEquals(1, compose.labelLines("Save and check"))
        assertEquals(1, compose.labelLines("Turn off"))
        assertEquals(1, compose.labelLines("Get a key"))
    }

    @Test
    fun `the film information buttons stay one line at a large font size`() {
        show(fontScale = LARGE_FONT) { FilmInformation() }

        assertEquals(1, compose.labelLines("Save and check"))
        assertEquals(1, compose.labelLines("Turn off"))
        assertEquals(1, compose.labelLines("Get a key"))
    }

    @Test
    fun `the profile buttons stay one line at a large font size`() {
        show(fontScale = LARGE_FONT) {
            ProfileCard(name = "Sam", isGuest = false, onSwitch = {}, onManage = {})
        }

        assertEquals(1, compose.labelLines("Switch profile"))
        assertEquals(1, compose.labelLines("Manage profiles"))
    }

    /** The card as the screenshot in the report had it: a key saved and accepted, no scan running. */
    @Composable
    private fun FilmInformation() {
        MetadataSettingsCard(
            savedKey = "0123456789abcdef0123456789abcdef",
            check = TmdbCheck.Accepted,
            onSave = {},
            onClear = {},
            scan = MetadataScanState.Idle,
            cachedTitles = 27,
            onStartScan = {},
            onCancelScan = {},
            onDismissScan = {},
        )
    }

    /** Inside the settings list's own 16dp margin, at [fontScale]. */
    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) { content() }
        }
    }
}

/** How many lines the text [label] was laid out in: the label's own node, not its button's. */
private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.labelLines(label: String): Int =
    onNodeWithText(label, useUnmergedTree = true).lineCount()

private fun SemanticsNodeInteraction.lineCount(): Int {
    val layouts = mutableListOf<TextLayoutResult>()
    fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    return layouts.single().lineCount
}

/** A large font size: what most phones called Largest before Android 14 added steps up to double. */
private const val LARGE_FONT = 1.3f
