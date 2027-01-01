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

import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.PreviewOutcome
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.TitleMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The scores and the covers a screen of tiles has asked for so far.
 *
 * Its own class since My List (`FEAT-054`) and the pick deck (`FEAT-055`) draw the same tiles as the
 * catalogue: what is asked about, and how seldom, is one set of rules and it has cost this project an account
 * twice to get wrong.
 *
 * Lives as long as the [scope] it was given, which is a ViewModel's.
 */
internal class TitleArtwork(
    private val scope: CoroutineScope,
    private val metadataRepository: TitleMetadataRepository,
    private val channelLogoRepository: ChannelLogoRepository,
) {
    private val ratingsByKey = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val postersByKey = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Scores, by channel identity. See [BrowseUiState.ratings]. */
    val ratings: StateFlow<Map<String, Double>> = ratingsByKey.asStateFlow()

    /** Artwork for what the provider gave none for. See [BrowseUiState.posters]. */
    val posters: StateFlow<Map<String, String>> = postersByKey.asStateFlow()

    /**
     * Titles already asked about this session, and a cap on how many are asked at once.
     *
     * Rows are re-composed constantly while scrolling; without the first the same title would be fetched
     * dozens of times. The service rate-limits per key, which is what the second is for.
     */
    private val requested = RecentKeys()
    private val limiter = Semaphore(MAX_CONCURRENT_FETCHES)

    /** The same guard, for the channel logo index. */
    private val logoRequested = RecentKeys()

    /**
     * Called as a poster comes into view.
     *
     * The kind check keeps live channels out — a television channel is not a title, and asking
     * a film database about one returns whatever film shares its name.
     */
    fun onVisible(channel: Channel) {
        // A live channel gets its logo looked up and nothing else. No guide: a card shows
        // no programme, and a grid holds several times more items than a list, so asking
        // the panel per tile is a burst of requests whose answers nothing renders — the
        // behaviour that got this project's account blocked twice.
        if (channel.kind == MediaKind.LIVE) {
            requestLogo(channel)
            return
        }
        request(channel.stableKey, channel.name, channel.kind)
    }

    /**
     * Looks up a missing logo in the channel reference list.
     *
     * Only for a channel the playlist gave no artwork for, and only when the user has
     * turned the feature on — the repository enforces the second part, and the first is
     * enforced here so a playlist with complete artwork never reaches it at all.
     *
     * Costs no network request per channel: the whole index is one file, downloaded once
     * and then queried locally. Guarded like the metadata lookups because
     * scrolling re-composes the same rows constantly.
     */
    fun requestLogo(channel: Channel) {
        if (!channel.logoUrl.isNullOrBlank()) return
        if (!logoRequested.add(channel.stableKey)) return

        scope.launch {
            val logo = channelLogoRepository.logoFor(channel)
            if (logo == null) {
                // Nothing was found, or nothing was asked because the feature is off.
                // Forgetting the row is what lets logos fill in when the switch is turned
                // on mid-session, rather than staying blank until the app restarts.
                logoRequested.remove(channel.stableKey)
                return@launch
            }
            postersByKey.update { it + (channel.stableKey to logo) }
        }
    }

    /**
     * Fetches a film's or series' score and poster.
     *
     * Per visible tile rather than per category, deliberately. A category can hold
     * thousands of films, and asking about all of them the moment it is opened would spend
     * the user's whole rate limit on titles they scrolled past — the same mistake as
     * requesting a guide for 20,000 channels, made against a service that answers with a
     * hard limit rather than a slow one. There is no batch endpoint that would make the
     * whole-category version cheap; TMDB has no way to ask about many titles at once.
     *
     * Costs one request per title once, then nothing: the answer, including "no match",
     * is cached in the database across launches.
     *
     * The poster comes back in the same response as the score, so filling the very common
     * gap where a panel lists a series with no cover at all costs nothing extra. It is
     * offered rather than applied: the tile still prefers the provider's own artwork and
     * only reaches for this when there is none.
     *
     * @param key what the answer is filed under — a channel's identity, or a history
     *   entry's title key, which for a film are the same string.
     */
    fun request(key: String, title: String, kind: MediaKind) {
        if (!requested.add(key)) return

        scope.launch {
            limiter.withPermit {
                if (!metadataRepository.isEnabled) {
                    // Nothing was asked, so nothing has been answered. Forgetting the row
                    // again is what lets tiles fill in when a user adds a key mid-session,
                    // instead of staying blank until the app is restarted.
                    requested.remove(key)
                    return@withPermit
                }
                val preview = when (val outcome = metadataRepository.previewOutcomeFor(title, kind)) {
                    is PreviewOutcome.Found -> outcome.metadata

                    // The service answered and holds nothing. Remembered, so the tile costs
                    // nothing the next twenty times it scrolls past.
                    PreviewOutcome.NoMatch -> return@withPermit

                    /*
                     * Nothing usable came back — a rate limit, a dropped connection, a panel of
                     * tiles all asking at once on a television that has just woken its Wi-Fi.
                     *
                     * **Forgotten rather than remembered, and that is `030` #2.** A refusal is not
                     * an answer about this title, but the guard above could not tell the two
                     * apart: one failed request left a poster blank for the rest of the session
                     * while the very same title opened with its cover on a detail screen, which
                     * fetches for itself. Forgetting the key lets the next pass over this tile ask
                     * again; a genuine miss is cached in the database, so the cost of being wrong
                     * about which kind of null this was is a local read.
                     */
                    PreviewOutcome.Unanswered -> {
                        requested.remove(key)
                        return@withPermit
                    }
                }
                // update {} rather than `value = value + x`, which is a read-modify-write with
                // four of these in flight. It is safe today only because viewModelScope resumes
                // on Main.immediate — not a property this code should be depending on.
                preview.rating?.let { rating -> ratingsByKey.update { it + (key to rating) } }
                preview.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    postersByKey.update { it + (key to url) }
                }
            }
        }
    }

    /**
     * What is known about one title that is being looked at: the remote is resting on it, or it is on top of
     * the deck.
     *
     * **Local first, and the network only once the viewer has stopped.** The cached record —
     * often the cheap half a poster tile already fetched, with a year and artwork but no plot —
     * is emitted straight away, so a banner keeps up with a held remote for free. The full
     * record is asked for only after [PREVIEW_SETTLE_MILLIS] on the same title, which a caller
     * collecting with the title as its key cancels the moment the remote moves on: walking a row
     * costs no requests at all, and resting on a title costs the one its detail screen would
     * have made anyway, cached across launches like every other answer.
     *
     * Empty for a live channel and when the metadata service is off. Neither has anything to add
     * to the name and the artwork the screen already has.
     */
    fun preview(channel: Channel): Flow<TitleMetadata?> = flow {
        if (channel.kind == MediaKind.LIVE || !metadataRepository.isEnabled) {
            emit(null)
            return@flow
        }
        val cached = metadataRepository.cachedPreviewFor(channel.name, channel.kind)
        emit(cached)
        if (cached != null && !cached.isPartial) return@flow

        delay(PREVIEW_SETTLE_MILLIS)
        // Through the same limiter as the poster lookups: this is the same rate limit.
        val full = limiter.withPermit { metadataRepository.forTitle(channel.name, channel.kind) }
        if (full != null) emit(full)
    }

    private companion object {
        /**
         * Four at a time against the metadata service.
         *
         * Higher than the guide limit because TMDB is a public API sized for this, where
         * the panel on the other end of a guide request is one user's subscription and the
         * thing this project keeps getting blocked by.
         */
        const val MAX_CONCURRENT_FETCHES = 4

        /** How long somebody rests on a title before its plot is asked about. */
        const val PREVIEW_SETTLE_MILLIS = 700L
    }
}
