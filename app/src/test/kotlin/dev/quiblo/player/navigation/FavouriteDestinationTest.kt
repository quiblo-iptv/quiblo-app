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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What opening a favourite does, for each kind of thing that can be one (`BUG-099`). */
class FavouriteDestinationTest {

    @Test
    fun `a series opens its own screen and remembers where from`() {
        assertEquals(
            SeriesDetailRoute(channelId = ID, origin = "FAVOURITE"),
            favouriteDestination(favourite(MediaKind.SERIES)),
        )
    }

    @Test
    fun `a film and a channel start at once, as before`() {
        val player = PlayerRoute(channelId = ID, origin = "FAVOURITE")

        assertEquals(player, favouriteDestination(favourite(MediaKind.VOD)))
        assertEquals(player, favouriteDestination(favourite(MediaKind.LIVE)))
    }

    private fun favourite(kind: MediaKind) = Channel(
        id = ID,
        sourceId = 1L,
        name = "A favourite",
        streamUrl = "https://example.invalid/1",
        kind = kind,
    )

    private companion object {
        const val ID = 7L
    }
}
