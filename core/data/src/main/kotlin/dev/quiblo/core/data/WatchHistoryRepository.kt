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

package dev.quiblo.core.data

import dev.quiblo.core.database.dao.ResumePositionDao
import dev.quiblo.core.database.entity.ResumePositionEntity
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * One title this viewer has played, and every part of it they have played.
 *
 * @property latest the part last touched, which for a film is the film.
 * @property parts every episode of a series with a place written down; for a film, the film alone.
 */
data class PlayedTitle(val latest: HistoryEntry, val parts: List<HistoryEntry>)

/**
 * What the user has watched, and where they got to in it.
 *
 * Separate from `ChannelRepository`, which answers questions about what a source *offers*.
 * This answers questions about what the user *did*, and the two have nothing in common but
 * the identity strings they both key on: one is refreshed wholesale from a provider every
 * time a playlist reloads, the other must survive exactly that.
 *
 * A resume point and a history entry are deliberately the same record. Two would need a rule
 * for what happens when they disagree, and there is no honest answer to that question — a
 * user who removes something from "continue watching" has said they are not continuing it,
 * so a resume point outliving the removal would be a bug wearing a feature's clothes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistoryRepository(
    private val resumePositionDao: ResumePositionDao,
    /** Whose history this is. Resolved here so no caller can forget to say. */
    private val profiles: ProfileRepository,
    /** What has been seen, which is what stops being something to carry on with (`FEAT-054`). */
    private val watched: WatchedRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /**
     * What the user has been watching, most recent first, one entry per title.
     *
     * A series appears once, at the episode last touched, rather than once per episode:
     * "continue watching" is a list of things, and six rows of the same programme is a list
     * of one thing pretending to be six.
     *
     * The scan is deliberately wider than the result. Collapsing happens after the read, so
     * a series watched through five episodes in a row cannot crowd everything else out of
     * the answer.
     */
    fun observeHistory(
        sourceId: Long,
        kind: MediaKind,
        limit: Int = DEFAULT_HISTORY_LIMIT,
    ): Flow<List<HistoryEntry>> =
        profiles.activeProfile.flatMapLatest { profile ->
            resumePositionDao.observeHistory(
                profileId = profile?.id ?: Profile.NONE_ID,
                sourceId = sourceId,
                kind = kind.name,
                limit = HISTORY_SCAN_LIMIT,
            )
        }
            .map { rows ->
                rows.map { it.toDomain() }
                    .distinctBy { it.titleKey }
                    .take(limit)
            }

    /** The same, for multiple kinds at once. */
    fun observeHistory(
        sourceId: Long,
        kinds: List<MediaKind>,
        limit: Int = DEFAULT_HISTORY_LIMIT,
    ): Flow<List<HistoryEntry>> =
        profiles.activeProfile.flatMapLatest { profile ->
            resumePositionDao.observeHistoryOfKinds(
                profileId = profile?.id ?: Profile.NONE_ID,
                sourceId = sourceId,
                kinds = kinds.map { it.name },
                limit = HISTORY_SCAN_LIMIT,
            )
        }
            .map { rows ->
                rows.map { it.toDomain() }
                    .distinctBy { it.titleKey }
                    .take(limit)
            }

    /**
     * What there is to carry on with: [observeHistory] without the films that were watched to the end
     * (`BUG-105`).
     *
     * Asked separately because the two are different questions. What somebody finished is exactly what a
     * suggestion should be drawn from, and exactly what "continue watching" should not offer.
     *
     * A series stays, at the episode it was left on. Finishing one is how a viewer comes to want the next.
     *
     * **Nor anything they have seen** (`FEAT-054`): a series whose last episode is behind them, or whatever
     * they marked by hand with half of it left. It is here again the moment it is played again, and a series is
     * when the provider adds to it. Nothing is deleted for this, which is what lets a mark be taken back.
     */
    fun observeContinueWatching(sourceId: Long, kinds: List<MediaKind>): Flow<List<HistoryEntry>> =
        combine(observeHistory(sourceId, kinds, limit = HISTORY_SCAN_LIMIT), watched.observeAll()) { entries, seen ->
            entries.filterNot { (it.isFinished && !it.isEpisode) || seen.settles(it) }.take(DEFAULT_HISTORY_LIMIT)
        }

    private fun WatchedTitles.settles(entry: HistoryEntry): Boolean =
        find(entry.sourceId, entry.titleKey, entry.kind, entry.title)?.settles(entry.watchedAtEpochMillis) == true

    /**
     * Everything this viewer has played, one entry a title, for working out what to suggest.
     *
     * **All of it, and the whole of each series** (`BUG-145`). The list on screen is twenty titles long and
     * stands for a series by the episode last touched, and the suggestions were drawn from that: a film
     * finished before the last twenty was suggested again, and somebody thirty episodes into a programme who
     * had just opened the next one had watched three per cent of it.
     */
    suspend fun played(sourceId: Long): List<PlayedTitle> =
        resumePositionDao.observeHistoryOfKinds(
            profileId = profiles.activeProfileId,
            sourceId = sourceId,
            kinds = listOf(MediaKind.VOD.name, MediaKind.SERIES.name),
            limit = PLAYED_SCAN_LIMIT,
        ).first()
            .map { it.toDomain() }
            .groupBy { it.titleKey }
            .map { (_, entries) -> PlayedTitle(latest = entries.first(), parts = entries) }

    /**
     * Where the user got to in this item, or 0 if it has never been played (AC-PLAY-03).
     *
     * Also 0 for one that was watched to the end: playing it again means from the beginning, and what
     * was written down is a few seconds of credits (`BUG-105`).
     *
     * Asked of one source, as everything here is: the key is the provider's own number for a title,
     * and the next provider uses the same numbers for other titles (`BUG-073`).
     */
    suspend fun resumePosition(sourceId: Long, stableKey: String): Long =
        resumePositionDao.find(profiles.activeProfileId, sourceId, stableKey).resumePoint(watched.all())

    /**
     * The same, as a flow, and this is what a detail screen watches.
     *
     * **A single read cannot answer this question correctly.** Coming back from the player, the
     * screen returns to the foreground at the same moment the player is being disposed and is
     * writing the position it finished with. Nothing orders a read against a write in flight, so
     * the button said "Play" for something the viewer was four minutes into — and, having read
     * once, never asked again.
     *
     * A flow does not order them either. It removes the need to: a write that lands a hundred
     * milliseconds late still lands, and the button changes when it does.
     */
    fun observeResumePosition(sourceId: Long, stableKey: String): Flow<Long> =
        combine(
            profiles.activeProfile.flatMapLatest { profile ->
                resumePositionDao.observe(profile?.id ?: Profile.NONE_ID, sourceId, stableKey)
            },
            watched.observeAll(),
        ) { row, seen -> row.resumePoint(seen) }

    /** A film marked as seen with half of it left is not one to resume, unless it was played since. */
    private fun ResumePositionEntity?.resumePoint(seen: WatchedTitles): Long {
        val entry = this?.toDomain()?.takeUnless { it.isFinished } ?: return 0L
        return if (!entry.isEpisode && seen.settles(entry)) 0L else entry.positionMillis
    }

    /**
     * The most recently watched of [stableKeys], with where it stopped.
     *
     * Used to offer "resume" for a container — a series — whose parts are tracked
     * individually. Returns null when none of them has ever been played, and when the series has been seen
     * and not played since (`FEAT-054`): the last episode's last minute is not a place to carry on from.
     *
     * Asked in batches, because a daily programme has more episodes than one query may name
     * (`BUG-076`): see [KEYS_PER_QUERY].
     */
    suspend fun mostRecentlyWatched(sourceId: Long, stableKeys: List<String>): Pair<String, Long>? =
        stableKeys.chunked(KEYS_PER_QUERY)
            .map { resumePositionDao.mostRecentOf(profiles.activeProfileId, sourceId, it) }
            .latest(watched.all())

    /** The same, as a flow, for the reason [observeResumePosition] is one. */
    fun observeMostRecentlyWatched(sourceId: Long, stableKeys: List<String>): Flow<Pair<String, Long>?> =
        if (stableKeys.isEmpty()) {
            flowOf(null)
        } else {
            val latest = profiles.activeProfile.flatMapLatest { profile ->
                val profileId = profile?.id ?: Profile.NONE_ID
                combine(
                    stableKeys.chunked(KEYS_PER_QUERY)
                        .map { resumePositionDao.observeMostRecentOf(profileId, sourceId, it) },
                ) { batches -> batches.asList() }
            }
            combine(latest, watched.observeAll()) { rows, seen -> rows.latest(seen) }
        }

    private fun List<ResumePositionEntity?>.latest(seen: WatchedTitles): Pair<String, Long>? =
        filterNotNull().maxByOrNull { it.updatedAtEpochMillis }
            ?.takeUnless { seen.settles(it.toDomain()) }
            ?.let { it.stableKey to it.positionMillis }

    /**
     * Records where playback stopped, and enough about the item to list it later.
     *
     * One call rather than a position write and a separate history write, because they are
     * one fact. [HistoryEntry.watchedAtEpochMillis] is ignored and stamped here: when
     * something was watched is not the caller's to assert.
     */
    suspend fun saveProgress(entry: HistoryEntry) {
        resumePositionDao.upsert(
            ResumePositionEntity(
                stableKey = entry.stableKey,
                profileId = profiles.activeProfileId,
                positionMillis = entry.positionMillis,
                updatedAtEpochMillis = now(),
                sourceId = entry.sourceId,
                kind = entry.kind.name,
                title = entry.title,
                artworkUrl = entry.artworkUrl,
                durationMillis = entry.durationMillis,
                seriesStableKey = entry.seriesStableKey,
                seasonNumber = entry.seasonNumber,
                episodeNumber = entry.episodeNumber,
            ),
        )
        // A film's credits are its end. An episode's are not the series', and only the caller knows the rest.
        if (entry.isFinished && !entry.isEpisode) watched.add(entry)
    }

    /** Forgets one item, resume point and all. */
    suspend fun removeFromHistory(sourceId: Long, stableKey: String) =
        resumePositionDao.delete(profiles.activeProfileId, sourceId, stableKey)

    /** Forgets every episode of one series — what "remove from history" means on a series. */
    suspend fun removeSeriesFromHistory(sourceId: Long, seriesStableKey: String) =
        resumePositionDao.deleteForSeries(profiles.activeProfileId, sourceId, seriesStableKey)

    private companion object {
        /** How many titles a "continue watching" row offers before it is just a catalogue. */
        const val DEFAULT_HISTORY_LIMIT = 20

        /**
         * How many rows are read before collapsing episodes to their series.
         *
         * Wider than the result on purpose: someone three episodes into two programmes
         * would otherwise see one of them push the other off the end.
         */
        const val HISTORY_SCAN_LIMIT = 200

        /**
         * How many rows [played] reads: some years of a household's evenings.
         *
         * Read once per visit to Home and not kept, so the number is a promise that it ends rather than a
         * budget. What falls off it was seen long enough ago that the scorer gives it nothing anyway, and what
         * was finished is in the Watched list, which has no end.
         */
        const val PLAYED_SCAN_LIMIT = 5_000

        /**
         * How many keys one query names.
         *
         * SQLite takes 999 variables in a statement up to Android 11, which is the oldest this app
         * runs on, and throws on the thousandth. The profile and the source are two of them.
         */
        const val KEYS_PER_QUERY = 900
    }
}
