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

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The player's title reads across on a portrait phone (`BUG-068`).
 *
 * Back and five buttons shared one bar with the title, which was given whatever width was left —
 * about one letter's on a portrait phone — so *Dandadan - Dandadan S01E01* ran down the screen a
 * character to a line, and dragged the buttons into the middle of the picture with it. A narrow
 * bar now puts the buttons on a line of their own under the title.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class)
// Native graphics: real fonts measure real text. The legacy mode measures every string as if it
// had no width, so a label squeezed to a letter a line would pass as one line.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerTopBarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `on a portrait phone the title has the width of the bar and at most two lines`() {
        show(isLockTopLeft = true)

        val title = compose.onNodeWithText(TITLE, useUnmergedTree = true)
        val lines = title.lineCount()
        assertTrue("the title was laid out in $lines lines", lines in 1..2)
        val width = title.fetchSemanticsNode().size.width / density()
        assertTrue("the title was given ${width}dp", width > MIN_TITLE_WIDTH_DP)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `on a portrait phone the buttons sit on a line below the title`() {
        show(isLockTopLeft = true)

        val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val action = compose.onNodeWithContentDescription("action 0").fetchSemanticsNode().boundsInRoot
        assertTrue("the buttons started at ${action.top}, above the foot of Back", action.top >= back.bottom)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `on a landscape phone the title stays beside the buttons, on one line`() {
        show(isLockTopLeft = true)

        assertEquals(1, compose.onNodeWithText(TITLE, useUnmergedTree = true).lineCount())
        val back = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val action = compose.onNodeWithContentDescription("action 0").fetchSemanticsNode().boundsInRoot
        assertEquals(back.top, action.top, 1f)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `with the lock parked on the right, the last button keeps clear of it`() {
        show(isLockTopLeft = false)

        val rootWidth = compose.onRoot().fetchSemanticsNode().size.width
        val last = compose.onNodeWithContentDescription("action ${ACTIONS - 1}").fetchSemanticsNode().boundsInRoot
        // The lock is a 48dp button 16dp in from the edge; the bar leaves it 56dp, as on the left.
        val gap = rootWidth - last.right
        assertTrue("the last button ends ${gap / density()}dp from the edge", gap >= LOCK_CLEARANCE_DP * density())
    }

    private fun show(isLockTopLeft: Boolean) = compose.setContent {
        Box(modifier = Modifier.fillMaxSize()) {
            TopBar(title = TITLE, isLockTopLeft = isLockTopLeft, onBack = {}) {
                repeat(ACTIONS) { index ->
                    IconButton(onClick = {}) {
                        Icon(imageVector = Icons.Filled.Star, contentDescription = "action $index")
                    }
                }
            }
        }
    }

    private fun density(): Float = compose.density.density

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.lineCount(): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single().lineCount
    }

    private companion object {
        /** The title in the report. */
        const val TITLE = "Dandadan - Dandadan S01E01"

        /** Start over, lock side, aspect ratio, tracks and info: everything a film shows. */
        const val ACTIONS = 5

        /** Wider than any squeeze could leave it: the whole bar less Back and the lock's margin. */
        const val MIN_TITLE_WIDTH_DP = 200f

        /** What the bar leaves for the lock on its side. */
        const val LOCK_CLEARANCE_DP = 56
    }
}
