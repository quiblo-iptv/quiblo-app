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

package dev.quiblo.source.xtream

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Base64

/** Telling an encoded programme title from a plain one (`BUG-084`). */
class GuideTextTest {

    /** Every one of these is valid base64, and none of them was encoded. */
    @Test
    fun `a plain title is left alone though it could be decoded`() {
        listOf(
            "News", "Kids", "Golf", "Football", "Cinema", "Up", "Today", "Baseball", "Panorama", "Newsroom",
            "Telefoot", "Tatort", "1917", "2012", "24", "Shrek", "Live Football", "9-1-1", "الأخبار", "",
        ).forEach { assertEquals(it, it.decodedGuideText()) }
    }

    @Test
    fun `an encoded title is decoded, in any language`() {
        listOf(
            "Morning News", "The Late Show", "Up", "24", "U.S.", "9-1-1", "M*A*S*H", "ESPN+", "Q&A", "7/7",
            "CSI: NY", "Météo", "أخبار الجزيرة", "Матч", "First line\nsecond line",
        ).forEach { assertEquals(it, encoded(it).decodedGuideText()) }
    }

    @Test
    fun `padding a panel left off is not missed`() {
        assertEquals("The Weather", encoded("The Weather").trimEnd('=').decodedGuideText())
    }

    private fun encoded(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray())
}
