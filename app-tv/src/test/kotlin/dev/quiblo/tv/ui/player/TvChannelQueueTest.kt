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

package dev.quiblo.tv.ui.player

import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What up and down on the remote move through, from a list that holds more than channels (`BUG-092`). */
class TvChannelQueueTest {

    private val favourites = listOf(
        item(1L, MediaKind.VOD),
        item(2L, MediaKind.LIVE),
        item(3L, MediaKind.SERIES),
        item(4L, MediaKind.LIVE),
        item(5L, MediaKind.VOD),
        item(6L, MediaKind.LIVE),
    )

    @Test
    fun `the channel keys pass over films and series`() {
        val chosen = TvPlaybackRequest.Live.chosenFrom(favourites, index = 3)

        assertEquals(4L, chosen.channel.id)
        assertEquals(6L, chosen.zappedBy(1).channel.id)
        assertEquals(2L, chosen.zappedBy(-1).channel.id)
        // Round the end, still among channels.
        assertEquals(2L, chosen.zappedBy(2).channel.id)
    }

    @Test
    fun `a list of channels is walked as it is`() {
        val channels = (1L..5L).map { item(it, MediaKind.LIVE) }

        assertEquals(TvPlaybackRequest.Live(channels[2], channels, 2), TvPlaybackRequest.Live.chosenFrom(channels, 2))
    }

    @Test
    fun `the only channel in a list has nowhere to go`() {
        val chosen = TvPlaybackRequest.Live.chosenFrom(favourites.take(3), index = 1)

        assertEquals(chosen, chosen.zappedBy(1))
    }

    private fun item(id: Long, kind: MediaKind) =
        Channel(id = id, sourceId = 1L, name = "Item $id", streamUrl = "xtream:live/$id", kind = kind)
}
