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

/**
 * Which shelf of the phone's Home a row is.
 *
 * Its own enum rather than [FeedRowId], because Home has one row that is not a feed row: Recently
 * Added arrives as the feed's `items`, and the other three as `extraRows`. The screen draws all
 * four the same way and should not have to know which of two lists each came from.
 */
internal enum class HomeRowId(
    /** Whether the row is a ranking, and so draws a number beside each tile. */
    val isRanked: Boolean,
    /**
     * Prefixed to every tile key on the row, so one title on two shelves keeps two keys.
     *
     * Not display text: a lazy-list key, never rendered.
     */
    val keyPrefix: String,
) {
    POPULAR_MOVIES(isRanked = true, keyPrefix = "pm"),
    POPULAR_SERIES(isRanked = true, keyPrefix = "ps"),
    RECENTLY_ADDED(isRanked = false, keyPrefix = "ra"),
    YOU_MAY_LIKE(isRanked = false, keyPrefix = "ym"),
}

/**
 * One tile on a Home shelf, whether or not there is anything behind it.
 *
 * [channel] is null for a ranked title this provider does not carry. It keeps its place, its name
 * and the artwork the ranking supplied, because a top five with its missing places quietly removed
 * is a top five a viewer cannot read — the same decision the television's row makes, for the same
 * reason. The screen is what says "not available" when one is tapped.
 */
internal data class HomeTile(
    /** Unique across the whole screen, not only the row. See [HomeRowId.keyPrefix]. */
    val key: String,
    val title: String,
    val kind: MediaKind,
    /** The provider's own artwork, or the ranking's for a tile with no channel. */
    val artworkUrl: String?,
    val channel: Channel?,
    /** The title's place in its ranking. Only a ranked row has one. */
    val rank: Int? = null,
    /** The watched title that caused a suggestion. Only You May Like has one. */
    val becauseOf: String? = null,
) {
    val isPlayable: Boolean get() = channel != null
}

/** One shelf, in the order it is drawn. */
internal data class HomeRow(val id: HomeRowId, val tiles: List<HomeTile>) {

    /**
     * How many lines every tile on the row keeps under its title, whether or not it uses them.
     *
     * **Two on a row with any suggestion reason.** "Because you watched Low Tide" is wider than a
     * phone's poster, and on one line it came out as "Because you watc…" — the sentence with its
     * whole point cut off. Two lines put the title it names on a line of its own.
     *
     * **One on a ranked row**, because that line is where a tapped unavailable tile answers, and
     * "Not available yet" fits it. **None anywhere else.** Reserved for every tile rather than
     * drawn by the ones that need it, so a row has an even foot rather than a ragged one.
     */
    val captionLines: Int
        get() = when {
            tiles.any { it.becauseOf != null } -> 2
            id.isRanked -> 1
            else -> 0
        }
}

/**
 * The phone's Home shelves, from what the For You feed hands every screen.
 *
 * **The television's order, deliberately**: popular films, popular series, what the provider
 * added, then what this viewer may like. The two apps answer the same three questions from the
 * same ViewModel, and a household that has both should find the shelves where it left them.
 *
 * **A shelf with nothing on it is not drawn** — `020`'s rule, and the whole of how "no metadata
 * key", "an unscanned catalogue" and "a fresh profile" are rendered.
 *
 * Outside the composable because it is the one part of the screen with real branching in it, and
 * because it can then be checked without a device.
 */
internal fun homeRows(recent: List<Channel>, extras: List<FeedRow>): List<HomeRow> {
    val byId = extras.associateBy { it.id }

    fun extra(feedId: FeedRowId, homeId: HomeRowId): HomeRow? =
        byId[feedId]?.items?.map { it.toTile(homeId) }?.let { tiles -> shelf(homeId, tiles) }

    return listOfNotNull(
        extra(FeedRowId.POPULAR_MOVIES, HomeRowId.POPULAR_MOVIES),
        extra(FeedRowId.POPULAR_SERIES, HomeRowId.POPULAR_SERIES),
        shelf(HomeRowId.RECENTLY_ADDED, recent.map { it.toTile(HomeRowId.RECENTLY_ADDED) }),
        extra(FeedRowId.YOU_MAY_LIKE, HomeRowId.YOU_MAY_LIKE),
    )
}

/**
 * A row, or nothing when it would be empty.
 *
 * Keys are made unique here rather than trusted to be. A lazy row with two equal keys does not
 * draw wrongly, it crashes, and two ranking entries resolving to the same catalogue title is a
 * thing a cleaned-title match can do. The first occurrence keeps its place.
 */
private fun shelf(id: HomeRowId, tiles: List<HomeTile>): HomeRow? =
    tiles.distinctBy { it.key }.takeIf { it.isNotEmpty() }?.let { HomeRow(id, it) }

private fun FeedRowItem.toTile(row: HomeRowId): HomeTile = when (this) {
    is FeedRowItem.Playable -> channel.toTile(row, rank = rank, becauseOf = caption)

    is FeedRowItem.Unavailable -> HomeTile(
        key = tileKey(row, rank, "missing-$key"),
        title = title,
        kind = kind,
        artworkUrl = posterUrl,
        channel = null,
        rank = rank,
    )
}

private fun Channel.toTile(row: HomeRowId, rank: Int? = null, becauseOf: String? = null) = HomeTile(
    key = tileKey(row, rank, stableKey),
    title = name,
    kind = kind,
    artworkUrl = logoUrl?.takeIf { it.isNotBlank() },
    channel = this,
    rank = rank,
    becauseOf = becauseOf,
)

/** The row, then the rank when there is one, then the title's own identity. */
private fun tileKey(row: HomeRowId, rank: Int?, identity: String): String =
    listOfNotNull(row.keyPrefix, rank?.toString(), identity).joinToString(KEY_SEPARATOR)

private const val KEY_SEPARATOR = "/"
