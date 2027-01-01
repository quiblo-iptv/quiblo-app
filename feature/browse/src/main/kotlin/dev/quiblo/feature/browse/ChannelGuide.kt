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

import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Programme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * What is on, for a list of channels: what is stored, and what is asked of the panel to store it.
 *
 * Its own class since My List (`FEAT-054`) shows channels too. **There is one path to a guide request and it
 * is [onVisible]**; the kind check, the stream-id check, the once-per-session dedupe and the concurrency limit
 * are all behind it, for both.
 */
internal class ChannelGuide(
    private val scope: CoroutineScope,
    private val guideRepository: GuideRepository,
    private val now: () -> Long,
) {
    /**
     * Channels whose guide has already been requested this session.
     *
     * Rows are re-composed constantly while scrolling; without this the same channel
     * would be fetched dozens of times.
     */
    private val requested = RecentKeys()

    /** Caps concurrent guide requests so scrolling cannot stampede a panel. */
    private val limiter = Semaphore(MAX_CONCURRENT_FETCHES)

    /**
     * Channels whose *full* listing has been asked for this session.
     *
     * Kept apart from [requested]: a channel whose now/next is already cached still has
     * a day of listings nobody has fetched, so one set cannot answer both questions.
     */
    private val fullRequested = RecentKeys()

    private val summary = MutableStateFlow<GuideOutcome?>(null)

    /**
     * How the guide requests have gone so far on this feed.
     *
     * Kept as a running summary rather than per channel. Per channel would be more precise and
     * would say nothing more: the two answers worth putting on a screen are "your provider is
     * refusing us" and "your provider has no listings for these channels", and both are facts
     * about the account rather than about one row.
     */
    val outcome: StateFlow<GuideOutcome?> = summary.asStateFlow()

    /** What is airing now, keyed by channel identity. */
    fun observeNowPlaying(sourceId: Long): Flow<Map<String, Programme>> =
        guideRepository.observeNowPlaying(sourceId)

    /**
     * Folds one channel's answer into that summary.
     *
     * The precedence is the point. One channel with listings proves the guide works, so
     * [GuideOutcome.STORED] outranks everything and is never overwritten — otherwise a working
     * guide would report itself broken the moment it met one channel the panel knows nothing
     * about, which on a large account is most of them. Below that, a refusal outranks silence,
     * because it is the one a viewer can do something about.
     */
    private fun record(outcome: GuideOutcome) {
        summary.update { current ->
            when {
                current == GuideOutcome.STORED || outcome == GuideOutcome.STORED -> GuideOutcome.STORED
                current == GuideOutcome.BLOCKED || outcome == GuideOutcome.BLOCKED -> GuideOutcome.BLOCKED
                else -> outcome
            }
        }
    }

    /**
     * Called as a channel scrolls into view.
     *
     * Guide data is fetched for what the user can actually see rather than for the whole
     * account, because a 20,000-channel account would otherwise mean 20,000 requests.
     *
     * Only live channels have a guide. Series carry a `providerStreamId` too — it is the
     * series id, not a stream id — so without the [MediaKind] check, scrolling the Series
     * tab fires a `get_short_epg` per row that can only ever come back empty. Panels
     * count those against their anti-flood rules and start refusing the account, which
     * takes series details and refresh down with it.
     *
     * **Every guide request goes through here, including the top-of-list prefetch.** That
     * prefetch — `017`'s fix for a television list that drew blank until somebody focused a row
     * — used to live in the ViewModel, which could see the whole list. The list is paged now, so
     * the screen is what knows which rows exist and `TvLiveScreen` calls this for the first ten
     * of them.
     */
    fun onVisible(channel: Channel) {
        if (channel.kind != MediaKind.LIVE || channel.providerStreamId == null) return
        if (!requested.add(channel.stableKey)) return

        scope.launch {
            limiter.withPermit {
                val outcome = if (guideRepository.hasGuideFor(channel.sourceId, channel.stableKey)) {
                    // Already cached from an earlier session, and it counts: the screen is
                    // about to draw a programme line, so the guide plainly works here.
                    GuideOutcome.STORED
                } else {
                    guideRepository.refreshGuideFor(channel)
                }
                record(outcome)
            }
        }
    }

    /** Now and next for one channel, for the detail sheet (AC-EPG-02). */
    fun nowNext(channel: Channel): Flow<List<Programme>> =
        guideRepository.observeNowNext(channel.sourceId, channel.stableKey)

    /**
     * Everything stored for one channel across the window a timeline draws (INC-F4).
     *
     * Read from storage, so the timeline opens on whatever was last cached and fills in when
     * [requestFull] answers. With no connection it draws the cache and nothing waits.
     */
    fun schedule(channel: Channel): Flow<List<Programme>> {
        val window = guideWindow(now())
        return guideRepository.observeSchedule(
            sourceId = channel.sourceId,
            channelKey = channel.stableKey,
            fromEpochMillis = window.first,
            toEpochMillis = window.last,
        )
    }

    /**
     * Asks the panel for the whole listing, on an explicit request from the viewer (INC-F4).
     *
     * Deliberately not folded into [onVisible]: this is the heavier `get_simple_data_table`
     * call, and a list makes that request per row it passes. Long-pressing one channel is a
     * viewer asking once, which is the only shape this call is safe in (AC-TV-05).
     *
     * Requested once per channel per session, on the same reasoning as the now/next prefetch —
     * a sheet reopened while scrolling should not ask the panel again for a listing it has.
     */
    fun requestFull(channel: Channel) {
        if (channel.kind != MediaKind.LIVE || channel.providerStreamId == null) return
        if (!fullRequested.add(channel.stableKey)) return

        scope.launch { record(guideRepository.refreshFullGuideFor(channel)) }
    }

    private companion object {
        const val MAX_CONCURRENT_FETCHES = 3
    }
}
