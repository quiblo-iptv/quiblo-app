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

package dev.quiblo.remote.link

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A field on the television that follows one on the phone (FEAT-052). */
class TypingTest {

    @Test
    fun `only what changed is sent`() {
        assertEquals(Typing(0, "ة"), Typing.between("قنا", "قناة"))
        assertEquals(Typing(1, ""), Typing.between("قناة", "قنا"))
        assertEquals(Typing(2, "lp"), Typing.between("hero", "help"))
        assertEquals(Typing(0, ""), Typing.between("same", "same"))
        assertEquals(Typing(4, ""), Typing.between("gone", ""))
    }

    @Test
    fun `a letter of two characters is one letter, and is never cut in half`() {
        assertEquals(Typing(1, ""), Typing.between("a😀", "a"))
        assertEquals(Typing(1, "😁"), Typing.between("😀", "😁"))
    }
}
