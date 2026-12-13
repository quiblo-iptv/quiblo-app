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

package dev.quiblo.feature.browse

import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.MediaKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The phone's Home shelves, built from what the For You feed hands every screen.
 *
 * The television answers the same three questions from the same ViewModel, so most of what is
 * checked here is that the phone agrees with it: the order, the absence of an empty shelf, and an
 * unavailable title keeping its place in a ranking.
 */
class HomeRowsTest {

    @Test
    fun `nothing to show is no shelves at all`() {
        assertEquals(emptyList<HomeRow>(), homeRows(recent = emptyList(), extras = emptyList()))
    }

    @Test
    fun `the shelves are in the television's order`() {
        val rows = homeRows(
            recent = listOf(film(1)),
            // Deliberately out of order: the screen's order is its own, not the feed's.
            extras = listOf(
                FeedRow(FeedRowId.YOU_MAY_LIKE, listOf(FeedRowItem.Playable(film(2), caption = "Heat"))),
                FeedRow(FeedRowId.POPULAR_SERIES, listOf(FeedRowItem.Playable(series(3), rank = 1))),
                FeedRow(FeedRowId.POPULAR_MOVIES, listOf(FeedRowItem.Playable(film(4), rank = 1))),
            ),
        )

        assertEquals(
            listOf(
                HomeRowId.POPULAR_MOVIES,
                HomeRowId.POPULAR_SERIES,
                HomeRowId.RECENTLY_ADDED,
                HomeRowId.YOU_MAY_LIKE,
            ),
            rows.map { it.id },
        )
    }

    @Test
    fun `an empty shelf is not drawn`() {
        val rows = homeRows(
            recent = emptyList(),
            extras = listOf(
                FeedRow(FeedRowId.POPULAR_MOVIES, emptyList()),
                FeedRow(FeedRowId.YOU_MAY_LIKE, listOf(FeedRowItem.Playable(film(2), caption = "Heat"))),
            ),
        )

        assertEquals(listOf(HomeRowId.YOU_MAY_LIKE), rows.map { it.id })
    }

    @Test
    fun `recently added alone is a home screen`() {
        val rows = homeRows(recent = listOf(film(1), series(2)), extras = emptyList())

        val shelf = rows.single()
        assertEquals(HomeRowId.RECENTLY_ADDED, shelf.id)
        assertEquals(listOf("Film 1", "Series 2"), shelf.tiles.map { it.title })
        assertEquals(listOf(MediaKind.VOD, MediaKind.SERIES), shelf.tiles.map { it.kind })
        assertTrue(shelf.tiles.all { it.isPlayable && it.rank == null && it.becauseOf == null })
        assertEquals(0, shelf.captionLines)
    }

    @Test
    fun `a title the provider does not carry keeps its place in the ranking`() {
        val rows = homeRows(
            recent = emptyList(),
            extras = listOf(
                FeedRow(
                    FeedRowId.POPULAR_MOVIES,
                    listOf(
                        FeedRowItem.Playable(film(1), rank = 1),
                        FeedRowItem.Unavailable(
                            key = "missing-2",
                            title = "Not Here",
                            kind = MediaKind.VOD,
                            posterUrl = "https://image.invalid/2.jpg",
                            rank = 2,
                        ),
                        FeedRowItem.Playable(film(3), rank = 3),
                    ),
                ),
            ),
        )

        val tiles = rows.single().tiles
        assertEquals(listOf(1, 2, 3), tiles.map { it.rank })
        val missing = tiles[1]
        assertFalse(missing.isPlayable)
        assertNull(missing.channel)
        assertEquals("Not Here", missing.title)
        assertEquals("https://image.invalid/2.jpg", missing.artworkUrl)
    }

    @Test
    fun `a ranked row always keeps the one line a tapped unavailable tile answers in`() {
        val rows = homeRows(
            recent = emptyList(),
            extras = listOf(FeedRow(FeedRowId.POPULAR_SERIES, listOf(FeedRowItem.Playable(series(1), rank = 1)))),
        )

        assertEquals(1, rows.single().captionLines)
    }

    /** Two lines, because "Because you watched X" on one line of a phone's poster loses the X. */
    @Test
    fun `a suggestion names the title that caused it, with room to read it`() {
        val rows = homeRows(
            recent = emptyList(),
            extras = listOf(
                FeedRow(FeedRowId.YOU_MAY_LIKE, listOf(FeedRowItem.Playable(film(1), caption = "Heat"))),
            ),
        )

        val shelf = rows.single()
        assertEquals("Heat", shelf.tiles.single().becauseOf)
        assertEquals(2, shelf.captionLines)
    }

    @Test
    fun `the provider's own artwork is what a tile starts from`() {
        val withArt = film(1).copy(logoUrl = "https://image.invalid/own.jpg")
        val blank = film(2).copy(logoUrl = "  ")

        val tiles = homeRows(recent = listOf(withArt, blank), extras = emptyList()).single().tiles

        assertEquals("https://image.invalid/own.jpg", tiles[0].artworkUrl)
        // Blank is no artwork, so the screen falls through to the metadata service's poster.
        assertNull(tiles[1].artworkUrl)
    }

    /**
     * A lazy row with two equal keys does not draw wrongly, it crashes — and the same title on two
     * shelves, or one ranking resolving two entries to one catalogue row, is ordinary.
     */
    @Test
    fun `every key on the screen is unique, whatever the feed repeats`() {
        val shared = film(1)
        val rows = homeRows(
            recent = listOf(shared, film(2)),
            extras = listOf(
                FeedRow(
                    FeedRowId.POPULAR_MOVIES,
                    listOf(
                        FeedRowItem.Playable(shared, rank = 1),
                        FeedRowItem.Playable(shared, rank = 2),
                    ),
                ),
                FeedRow(
                    FeedRowId.YOU_MAY_LIKE,
                    listOf(
                        FeedRowItem.Playable(shared, caption = "Heat"),
                        FeedRowItem.Playable(shared, caption = "Ronin"),
                    ),
                ),
            ),
        )

        val keys = rows.flatMap { row -> row.tiles.map { it.key } }
        assertEquals(keys.distinct(), keys)
        // A ranking keeps both places; a list of suggestions keeps the first reason.
        assertEquals(2, rows.first { it.id == HomeRowId.POPULAR_MOVIES }.tiles.size)
        assertEquals(listOf("Heat"), rows.first { it.id == HomeRowId.YOU_MAY_LIKE }.tiles.map { it.becauseOf })
    }

    private fun film(id: Long) = Channel(
        id = id,
        sourceId = SOURCE_ID,
        name = "Film $id",
        streamUrl = "http://host.invalid/movie/$id",
        kind = MediaKind.VOD,
    )

    private fun series(id: Long) = Channel(
        id = id,
        sourceId = SOURCE_ID,
        name = "Series $id",
        streamUrl = "http://host.invalid/series/$id",
        kind = MediaKind.SERIES,
    )

    private companion object {
        const val SOURCE_ID = 1L
    }
}
