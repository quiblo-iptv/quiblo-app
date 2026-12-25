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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric 4.16 ships an image for. See `PlayerTopBarTest`. */
private const val ROBOLECTRIC_SDK = 34

/** A drag along the timeline is one seek, and the bar follows the finger until then (`BUG-102`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
// As the other screens that are touched in a test: see `ProfileChooserTest` in `:app`.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeekBarTest {

    @get:Rule
    val compose = createComposeRule()

    private val seeks = mutableListOf<Long>()
    private val dragging = mutableListOf<Boolean>()

    @Test
    fun `dragging asks for one place, where the finger lifted`() {
        compose.setContent {
            SeekBar(
                positionMillis = 0L,
                durationMillis = DURATION,
                onSeek = { seeks += it },
                onDragging = { dragging += it },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val bar = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

        bar.performTouchInput { down(percentOffset(x = 0.25f, y = 0.5f)) }
        repeat(STEPS) {
            bar.performTouchInput { moveBy(Offset(width / 2f / STEPS, 0f)) }
            compose.waitForIdle()
        }

        assertTrue("the film moved before the finger lifted: $seeks", seeks.isEmpty())
        val shown = bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertTrue("the bar stayed at ${shown.current}", shown.current > DURATION / 2)

        bar.performTouchInput { up() }
        compose.waitForIdle()

        assertEquals(listOf(shown.current.toLong()), seeks)
        assertEquals(listOf(true, false), dragging)
    }

    private companion object {
        const val DURATION = 3_600_000L
        const val STEPS = 10
    }
}
