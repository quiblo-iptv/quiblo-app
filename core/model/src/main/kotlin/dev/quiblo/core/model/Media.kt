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
 * The three kinds of content Quiblo handles (docs/FREEZE.md §3).
 *
 * M3U playlists do not distinguish these; everything from an M3U is [LIVE] unless a
 * future heuristic says otherwise. Xtream reports the kind explicitly.
 */
enum class MediaKind {
    LIVE,
    VOD,
    SERIES,
}

/** How a [Source] obtains its content. */
enum class SourceKind {
    /** An M3U/M3U8 playlist, fetched from a URL or read from a local file. */
    M3U,

    /** An Xtream Codes panel, authenticated with a username and password. */
    XTREAM,
}

/**
 * A user-configured content source.
 *
 * Quiblo ships with none of these and never creates one on the user's behalf
 * (docs/FREEZE.md §2). Credentials are never stored on this type — they live encrypted
 * in `:core:datastore`, keyed by [id] (AC-XT-04).
 *
 * @property id stable local identifier, assigned by the database.
 * @property name the user's own label for this source.
 * @property kind whether this is an M3U playlist or an Xtream account.
 * @property url the playlist URL, the local document URI, or the Xtream base URL.
 * @property createdAtEpochMillis when the user added it.
 * @property lastRefreshedEpochMillis when its content was last successfully loaded, or
 *   null if it has never been refreshed.
 */
data class Source(
    val id: Long,
    val name: String,
    val kind: SourceKind,
    val url: String,
    val createdAtEpochMillis: Long,
    val lastRefreshedEpochMillis: Long? = null,
    /** Which container live channels are asked for (`BUG-043`). Only an Xtream account has a choice. */
    val liveFormat: LiveFormat = LiveFormat.AUTO,
    /**
     * The live containers the provider says this account may use, lower-case (`m3u8`, `ts`), or
     * null when it has not said. Read at each refresh.
     */
    val allowedLiveFormats: Set<String>? = null,
) {
    companion object {
        /** The id used for a source that has not been persisted yet. */
        const val UNSAVED_ID: Long = 0L
    }
}

/**
 * The source on the screens: the first there is. Choosing between several is post-v1.
 *
 * The first that has ever loaded, when one has (`BUG-138`). A source whose first load failed is kept, so
 * that it can be tried again, and there is nothing in it: with a mistyped address in front of the right
 * one, every screen was empty.
 */
fun List<Source>.active(): Source? = firstOrNull { it.lastRefreshedEpochMillis != null } ?: firstOrNull()

/**
 * A grouping of channels, from an M3U `group-title` attribute or an Xtream category.
 *
 * @property title the display name. Entries carrying no group are collected under
 *   [UNGROUPED_TITLE] rather than being hidden (AC-PL-06).
 */
data class Category(
    val id: Long,
    val sourceId: Long,
    /** The provider's own name. The stable identity, and what an override is keyed by. */
    val title: String,
    val itemCount: Int = 0,
    /** A local rename, or null to use the provider's name. Never sent anywhere. */
    val customName: String? = null,
    val isHidden: Boolean = false,
    /**
     * Where the viewer has put this category, or null if they have not moved it.
     *
     * Ordered categories come first, in this order; everything else keeps the provider's own
     * order behind them. Null rather than a default position because "not moved" and "moved to
     * the top" are different facts, and only one of them should survive a provider reshuffling
     * its own list.
     */
    val userOrder: Int? = null,
) {
    /** What to put on screen. */
    val displayTitle: String get() = customName?.takeIf { it.isNotBlank() } ?: title

    companion object {
        /**
         * The single bucket for entries with no `group-title`.
         *
         * Not localised on purpose: it is a stable storage key. The UI substitutes a
         * translated label at render time (AC-NFR-08).
         */
        const val UNGROUPED_TITLE: String = "__ungrouped__"
    }
}

/**
 * One playable item: a live channel, a movie, or a series episode.
 *
 * @property tvgId the provider's stable identifier, from the M3U `tvg-id` attribute.
 *   This is what lets a favourite survive a refresh in which the stream URL changed
 *   (AC-FAV-03), so it is preferred over [streamUrl] for identity.
 * @property streamUrl the URL to hand to the player. Not an identity field: providers
 *   rotate these.
 * @property logoUrl from `tvg-logo`. Load failures must never block a row (AC-PL-03).
 * @property groupTitle the raw group this item belongs to.
 */
data class Channel(
    val id: Long,
    val sourceId: Long,
    val name: String,
    val streamUrl: String,
    val kind: MediaKind = MediaKind.LIVE,
    val tvgId: String? = null,
    val logoUrl: String? = null,
    val groupTitle: String = Category.UNGROUPED_TITLE,
    val isFavorite: Boolean = false,
    /**
     * The provider's own stream identifier, when it has one.
     *
     * Xtream needs this to be asked for a channel's guide. M3U supplies nothing
     * equivalent, which is precisely why an M3U source shows no guide (AC-EPG-04).
     */
    val providerStreamId: String? = null,
    /**
     * Where this item's category sat in the provider's own category list.
     *
     * Kept because a category's position cannot be recovered from the items in it. Panels
     * return their category list in a deliberate order, then return the *streams* in some
     * other order entirely, so inferring category order from the first item of each group
     * gets films and series wrong. Null when the source has no category list of its own —
     * an M3U invents groups from `group-title` as it reads.
     */
    val categoryIndex: Int? = null,
    /**
     * When the provider put this title on the service, or null when it does not say.
     *
     * Only Xtream supplies it — `added` on a film, `added` or `last_modified` on a series —
     * and it arrives inside the stream lists the app already fetches, so it costs no extra
     * request. An M3U playlist carries no equivalent and every entry from one is null here,
     * which is why the screen built on this has an empty state rather than a fabricated
     * order.
     *
     * Meaningless for [MediaKind.LIVE]: a channel is not something a provider adds this week.
     */
    val addedAtEpochMillis: Long? = null,
) {
    /**
     * The identity used to match this item across refreshes.
     *
     * Falls back to the stream URL only when the provider supplied no `tvg-id`, which is
     * common in hand-written playlists.
     */
    val stableKey: String get() = tvgId?.takeIf { it.isNotBlank() } ?: streamUrl
}

/**
 * Which container a live channel is requested in (`BUG-043`).
 *
 * Xtream panels serve live as raw MPEG-TS (`.ts`) or as HLS (`.m3u8`), and an account may be limited
 * to one of them. Asking for the wrong one fails every live channel on that account.
 */
enum class LiveFormat {
    /** HLS when the provider says the account may use it, otherwise TS. */
    AUTO,
    HLS,
    TS,
}
