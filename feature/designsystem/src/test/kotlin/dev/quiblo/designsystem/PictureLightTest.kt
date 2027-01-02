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

package dev.quiblo.designsystem

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * That light comes from where its colour is (`BUG-148`).
 *
 * The light it replaced passed every test there was of it, because none of them asked *where*. These ask nothing else:
 * a frame with a colour in one place, and which part of the bars that colour may reach.
 */
class PictureLightTest {

    private val film = PictureBars(isStacked = true, bar = 138f, picture = 804f, screenHeight = 1080f)
    private val channel = PictureBars(isStacked = false, bar = 240f, picture = 1440f, screenHeight = 1080f)

    @Test
    fun `a colour lights the part of the bar it stands beside`() {
        // Red on the left half and blue on the right.
        val strip = lightStrip(frame { x, _ -> if (x < SEEN_WIDTH / 2) RED else BLUE }, film, isFirst = true)
        for (row in 0 until STRIP_ACROSS) {
            val left = strip[row * STRIP_ALONG + STRIP_ALONG / 4]
            val right = strip[row * STRIP_ALONG + STRIP_ALONG * 3 / 4]
            assertTrue(left.red > 0 && left.blue == 0, "row $row on the left is ${left.toUInt().toString(16)}")
            assertTrue(right.blue > 0 && right.red == 0, "row $row on the right is ${right.toUInt().toString(16)}")
        }
    }

    @Test
    fun `each bar is lit by its own side of the picture`() {
        val sky = frame { _, y -> if (y < SEEN_HEIGHT / 2) BLUE else RED }
        assertTrue(lightStrip(sky, film, isFirst = true).all { it.blue > 0 && it.red == 0 })
        assertTrue(lightStrip(sky, film, isFirst = false).all { it.red > 0 && it.blue == 0 })

        val lamp = frame { x, _ -> if (x < SEEN_WIDTH / 2) BLUE else RED }
        assertTrue(lightStrip(lamp, channel, isFirst = true).all { it.blue > 0 && it.red == 0 })
        assertTrue(lightStrip(lamp, channel, isFirst = false).all { it.red > 0 && it.blue == 0 })
    }

    @Test
    fun `beside a channel a colour stays at its height`() {
        val strip = lightStrip(frame { _, y -> if (y < SEEN_HEIGHT / 2) RED else BLUE }, channel, isFirst = false)
        for (column in 0 until STRIP_ACROSS) {
            assertTrue(strip[STRIP_ALONG / 4 * STRIP_ACROSS + column].let { it.red > 0 && it.blue == 0 })
            assertTrue(strip[STRIP_ALONG * 3 / 4 * STRIP_ACROSS + column].let { it.blue > 0 && it.red == 0 })
        }
    }

    @Test
    fun `light is brightest at the picture and dims all the way out`() {
        val white = frame { _, _ -> WHITE }
        val above = lightStrip(white, film, isFirst = true).downTheFirstColumn()
        val below = lightStrip(white, film, isFirst = false).downTheFirstColumn()
        assertEquals(above.sorted(), above)
        assertEquals(above.reversed(), below)
        assertTrue(above.last() in 150 until 200, "${above.last()} at the picture")
        assertTrue(above.first() > 0)
    }

    @Test
    fun `a colour spreads further the further it goes`() {
        val strip = lightStrip(frame { x, _ -> if (x in 15..16) WHITE else BLACK }, film, isFirst = false)
        val widths = List(STRIP_ACROSS) { row -> (0 until STRIP_ALONG).count { strip[row * STRIP_ALONG + it].red > 0 } }
        assertTrue(widths.last() > widths.first(), "$widths")
    }

    @Test
    fun `a dark edge throws no light however bright the rest is`() {
        val strip = lightStrip(frame { _, y -> if (y < 4) BLACK else WHITE }, film, isFirst = true)
        assertTrue(strip.all { it.red == 0 })
    }

    @Test
    fun `a flash arrives by halves`() {
        val dark = frame { _, _ -> BLACK }
        val flash = frame { _, _ -> WHITE }
        assertArrayEquals(flash, settle(null, flash))
        assertEquals(128, settle(dark, flash).first().red)
    }

    @Test
    fun `shrinking takes the mean of every pixel`() {
        val wide = SEEN_WIDTH * COPIED_TIMES
        // One in two is white, so a copy of any few of them would be one or the other.
        val checks = IntArray(wide * SEEN_HEIGHT * COPIED_TIMES) {
            if ((it % wide + it / wide) % 2 == 0) WHITE else BLACK
        }
        assertTrue(shrink(checks).all { it.red == 128 })
    }

    @Test
    fun `bars are found above, beside, and not at all`() {
        val above = PictureBars.around(1f to 0.744f, screenWidth = 1920f, screenHeight = 1080f)
        assertNotNull(above)
        assertTrue(above!!.isStacked)
        assertEquals(138.2f, above.bar, 0.1f)

        val beside = PictureBars.around(0.75f to 1f, screenWidth = 1920f, screenHeight = 1080f)
        assertEquals(PictureBars(isStacked = false, bar = 240f, picture = 1440f, screenHeight = 1080f), beside)

        assertNull(PictureBars.around(1f to 1f, 1920f, 1080f))
        // 1920x1088, and a picture grown past the screen.
        assertNull(PictureBars.around(0.9926f to 1f, 1920f, 1080f))
        assertNull(PictureBars.around(1.33f to 1f, 1920f, 1080f))
    }

    private fun frame(colour: (Int, Int) -> Int) =
        IntArray(SEEN_WIDTH * SEEN_HEIGHT) { colour(it % SEEN_WIDTH, it / SEEN_WIDTH) }

    private fun IntArray.downTheFirstColumn() = List(STRIP_ACROSS) { this[it * STRIP_ALONG].red }

    private val Int.red get() = (this shr 16) and 0xFF
    private val Int.blue get() = this and 0xFF

    private companion object {
        val RED = 0xFFFF0000.toInt()
        val BLUE = 0xFF0000FF.toInt()
        val WHITE = 0xFFFFFFFF.toInt()
        val BLACK = 0xFF000000.toInt()
    }
}
