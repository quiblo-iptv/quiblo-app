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

package dev.quiblo.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Which of several playlists the screens show, when one of them was mistyped (`BUG-138`). */
class ActiveSourceTest {

    @Test
    fun `it is the first one there is`() {
        assertNull(emptyList<Source>().active())
        assertEquals(1L, listOf(source(1, isLoaded = true), source(2, isLoaded = true)).active()?.id)
    }

    @Test
    fun `one that has never loaded does not stand in front of one that has`() {
        assertEquals(2L, listOf(source(1, isLoaded = false), source(2, isLoaded = true)).active()?.id)
    }

    @Test
    fun `and is still there to be tried again when nothing else is`() {
        assertEquals(1L, listOf(source(1, isLoaded = false), source(2, isLoaded = false)).active()?.id)
    }

    private fun source(id: Long, isLoaded: Boolean) = Source(
        id = id,
        name = "Source $id",
        kind = SourceKind.M3U,
        url = "http://list.example.invalid/$id.m3u",
        createdAtEpochMillis = id,
        lastRefreshedEpochMillis = id.takeIf { isLoaded },
    )
}
