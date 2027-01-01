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

/**
 * An individual episode of a TV series.
 *
 * @property id stable episode identifier from the provider.
 * @property title title of the episode.
 * @property seasonNumber season number.
 * @property episodeNumber episode number within the season.
 * @property streamUrl playable URL for the episode stream.
 * @property logoUrl optional thumbnail or cover artwork for the episode.
 */
data class Episode(
    val id: String,
    val title: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val streamUrl: String,
    val logoUrl: String? = null,
    /**
     * How long this episode runs, or null when the panel did not say.
     *
     * Null rather than zero: "we were not told" and "it is over in no time" are different
     * facts, and a row showing `0m` states the second when it means the first.
     */
    val durationSeconds: Int? = null,
)

/**
 * A season containing an ordered list of [Episode] items.
 */
data class Season(
    val seasonNumber: Int,
    val name: String,
    val episodes: List<Episode>,
)

/**
 * Detailed information for a TV series including overview, cover art, and [Season] list.
 */
data class SeriesDetails(
    val seriesId: String,
    val title: String,
    val overview: String? = null,
    val coverUrl: String? = null,
    val seasons: List<Season> = emptyList(),
    /**
     * The year the series began, as the panel gives it, or null.
     *
     * A year rather than a date. A film's release date is a day and a series' is not — a run
     * spanning six years has no single one — so the fact worth showing is the fact both kinds
     * share.
     */
    val releaseYear: Int? = null,
) {

    /**
     * Whether [streamUrl] is the last episode there is, so that finishing it is finishing the series.
     *
     * By season and number rather than by place in the list: a panel may send them newest first. Specials are
     * season zero and come after nothing, unless they are all there is.
     */
    fun isLastEpisode(streamUrl: String): Boolean {
        val episodes = seasons.flatMap { it.episodes }
        val numbered = episodes.filter { it.seasonNumber > 0 }.ifEmpty { episodes }
        val last = numbered.maxWithOrNull(compareBy({ it.seasonNumber }, { it.episodeNumber })) ?: return false
        // Two listings of one episode are both the last one.
        return numbered.any {
            it.streamUrl == streamUrl && it.seasonNumber == last.seasonNumber && it.episodeNumber == last.episodeNumber
        }
    }
}
