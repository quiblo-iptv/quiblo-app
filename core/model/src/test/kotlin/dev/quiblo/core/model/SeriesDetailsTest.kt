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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeriesDetailsTest {

    @Test
    fun `episode constructs with expected fields and default logoUrl`() {
        val episode = Episode(
            id = "ep101",
            title = "Episode 1",
            seasonNumber = 1,
            episodeNumber = 1,
            streamUrl = "http://stream.example.invalid/ep101.mp4",
        )

        assertEquals("ep101", episode.id)
        assertEquals("Episode 1", episode.title)
        assertEquals(1, episode.seasonNumber)
        assertEquals(1, episode.episodeNumber)
        assertEquals("http://stream.example.invalid/ep101.mp4", episode.streamUrl)
        assertNull(episode.logoUrl)
    }

    @Test
    fun `season holds ordered list of episodes`() {
        val ep1 = Episode("1", "E1", 1, 1, "http://url1")
        val ep2 = Episode("2", "E2", 1, 2, "http://url2")
        val season = Season(seasonNumber = 1, name = "Season 1", episodes = listOf(ep1, ep2))

        assertEquals(1, season.seasonNumber)
        assertEquals("Season 1", season.name)
        assertEquals(2, season.episodes.size)
        assertEquals("E1", season.episodes[0].title)
        assertEquals("E2", season.episodes[1].title)
    }

    @Test
    fun `series details defaults to empty seasons and null optional fields`() {
        val details = SeriesDetails(seriesId = "s123", title = "My Show")

        assertEquals("s123", details.seriesId)
        assertEquals("My Show", details.title)
        assertNull(details.overview)
        assertNull(details.coverUrl)
        assertTrue(details.seasons.isEmpty())
    }

    /** A panel may send the newest first, so the last in the list is not the last of the series. */
    @Test
    fun `the last episode is the last by number, whatever order they came in`() {
        val details = series(episode(2, 2), episode(2, 1), episode(1, 9))

        assertTrue(details.isLastEpisode("2x2"))
        assertFalse(details.isLastEpisode("1x9"))
        assertFalse(details.isLastEpisode("somebody else's"))
    }

    @Test
    fun `a special is not how a series ends, unless specials are all there is`() {
        assertTrue(series(episode(1, 8), episode(0, 12)).isLastEpisode("1x8"))
        assertFalse(series(episode(1, 8), episode(0, 12)).isLastEpisode("0x12"))
        assertTrue(series(episode(0, 1), episode(0, 2)).isLastEpisode("0x2"))
        assertFalse(series().isLastEpisode("1x1"))
    }

    @Test
    fun `the last episode listed twice ends the series from either listing`() {
        val details = series(episode(1, 2), episode(1, 2).copy(streamUrl = "1x2 in 4K"), episode(1, 1))

        assertTrue(details.isLastEpisode("1x2"))
        assertTrue(details.isLastEpisode("1x2 in 4K"))
    }

    private fun episode(season: Int, number: Int) = Episode(
        id = "$season-$number",
        title = "E$number",
        seasonNumber = season,
        episodeNumber = number,
        streamUrl = "${season}x$number",
    )

    private fun series(vararg episodes: Episode) = SeriesDetails(
        seriesId = "s1",
        title = "Night Ferry",
        seasons = episodes.groupBy { it.seasonNumber }.map { (number, held) -> Season(number, "Season $number", held) },
    )
}
