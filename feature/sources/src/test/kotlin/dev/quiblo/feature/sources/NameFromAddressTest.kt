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

package dev.quiblo.feature.sources

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** BUG-120: the name offered for a playlist is on the screen, and what is after the `?` may be its password. */
class NameFromAddressTest {

    @ParameterizedTest
    @CsvSource(
        "http://host.example.invalid/lists/home.m3u, home",
        "http://host.example.invalid/lists/home.m3u8, home",
        "http://host.example.invalid/get?user=someone&word=ab/cd, get",
        "http://host.example.invalid/?word=ab/cd, Playlist",
        "http://host.example.invalid/, Playlist",
        "content://documents/tree/42, 42",
    )
    fun `a playlist without a name is called after its file`(address: String, name: String) {
        assertEquals(name, nameFromAddress(address))
    }
}
