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

package dev.quiblo.player.navigation

import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.MyListSection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Where pressing something in My List goes (`BUG-099`, `FEAT-054`). */
class MyListDestinationTest {

    @Test
    fun `a title opens its own page and remembers that it was a favourite`() {
        assertEquals(
            SeriesDetailRoute(channelId = ID, origin = "FAVOURITE"),
            myListDestination(kept(MediaKind.SERIES), MyListSection.FAVOURITES),
        )
        assertEquals(
            MovieDetailRoute(channelId = ID, origin = "FAVOURITE"),
            myListDestination(kept(MediaKind.VOD), MyListSection.FAVOURITES),
        )
    }

    @Test
    fun `a channel has no page, so it starts`() {
        assertEquals(
            PlayerRoute(channelId = ID, origin = "FAVOURITE"),
            myListDestination(kept(MediaKind.LIVE), MyListSection.FAVOURITES),
        )
    }

    /** Having seen something is not having asked for it twice. */
    @Test
    fun `out of Watched is not out of Favourites`() {
        assertEquals(
            MovieDetailRoute(channelId = ID, origin = "ROW"),
            myListDestination(kept(MediaKind.VOD), MyListSection.WATCHED),
        )
    }

    private fun kept(kind: MediaKind) = Channel(
        id = ID,
        sourceId = 1L,
        name = "Something kept",
        streamUrl = "https://example.invalid/1",
        kind = kind,
    )

    private companion object {
        const val ID = 7L
    }
}
