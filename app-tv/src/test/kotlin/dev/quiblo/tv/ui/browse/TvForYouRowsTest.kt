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

package dev.quiblo.tv.ui.browse

import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.FeedRow
import dev.quiblo.feature.browse.FeedRowItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What the rows of Home hold, before any of them is drawn. */
class TvForYouRowsTest {

    /**
     * `BUG-090`: *Aladdin* of 2019 and of 1992 are two places in a ranking and one title in a catalogue
     * that does not date them, and the television closed on opening Home.
     */
    @Test
    fun `two places in a ranking that match one title are one tile`() {
        val popular = FeedRow(
            id = FeedRowId.POPULAR_MOVIES,
            items = listOf(
                FeedRowItem.Playable(film(1L), rank = 1),
                FeedRowItem.Playable(film(2L), rank = 2),
                FeedRowItem.Playable(film(1L), rank = 3),
                FeedRowItem.Unavailable("9", "A Film", MediaKind.VOD, posterUrl = null, rank = 4),
            ),
        )

        val (rows, flat) = forYouRows(emptyList(), listOf(popular), HEADINGS, pressedUnavailable = null)

        val tiles = rows.single().items
        assertEquals(listOf(1, 2, 4), tiles.map { it.rank })
        assertEquals(tiles.size, tiles.map { it.tile.key }.toSet().size)
        // What is pressed is still what is opened.
        tiles.mapNotNull { tile -> tile.tile.channel?.let { it to flat[tile.flatIndex] } }
            .forEach { (shown, opened) -> assertEquals(shown, opened) }
    }

    /** One title in two rows is two tiles: a key has to be its own only within its row. */
    @Test
    fun `a title can be in more than one row`() {
        val popular = FeedRow(FeedRowId.POPULAR_MOVIES, listOf(FeedRowItem.Playable(film(1L), rank = 1)))

        val (rows, _) = forYouRows(listOf(film(1L)), listOf(popular), HEADINGS, pressedUnavailable = null)

        assertEquals(listOf(1, 1), rows.map { it.items.size })
    }

    private fun film(id: Long) = Channel(
        id = id,
        sourceId = 1L,
        name = "Film $id",
        streamUrl = "xtream:movie/$id.mkv",
        kind = MediaKind.VOD,
    )

    private companion object {
        val HEADINGS = ForYouHeadings(
            recent = "Recently added",
            popularMovies = "Popular films",
            popularSeries = "Popular series",
            suggestions = "You may like",
            because = "Because",
            notAvailable = "Not available",
        )
    }
}
