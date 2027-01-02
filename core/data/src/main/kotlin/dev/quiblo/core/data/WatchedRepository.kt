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

import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.FavoriteDao
import dev.quiblo.core.database.dao.WatchedTitleDao
import dev.quiblo.core.database.dao.WatchedTitleRow
import dev.quiblo.core.database.entity.WatchedTitleEntity
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** One title somebody has seen. */
data class WatchedTitleRecord(
    val sourceId: Long,
    val stableKey: String,
    val kind: MediaKind,
    /** As the provider wrote it. */
    val title: String,
    val artworkUrl: String?,
    val watchedAtEpochMillis: Long,
    /** When the provider last changed it, which for a series is when an episode was added. */
    val changedAtEpochMillis: Long? = null,
    val key: TitleKey = titleKeyOf(kind, title),
) {

    /**
     * Whether there is nothing left to carry on with in something last played at [playedAt].
     *
     * Played again since is carried on with again, and so is a series that has an episode it did not have. A
     * film that the provider touched is the same film.
     */
    fun settles(playedAt: Long): Boolean {
        val hasMoreNow = kind == MediaKind.SERIES && (changedAtEpochMillis ?: 0L) > watchedAtEpochMillis
        return watchedAtEpochMillis >= playedAt && !hasMoreNow
    }
}

/** What the last press of the eye did, for a page to say so and to offer to take it back. */
data class WatchedChange(val channel: Channel, val removed: List<WatchedTitleRecord>) {
    val isSeenNow: Boolean get() = removed.isEmpty()
}

/** One tile of the Watched list: a title of the playlist on screen, and when it was seen. */
data class WatchedChannel(val channel: Channel, val watchedAtEpochMillis: Long)

/**
 * Everything one viewer has seen, ready to be asked about one title at a time.
 *
 * Asked by the listing first and by the name after it. A film marked on its 4K listing has been seen on the
 * plain one too, and on the next provider, where the keys are somebody else's numbers.
 */
class WatchedTitles(val records: List<WatchedTitleRecord>) {

    private val byListing = records.associateBy { it.sourceId to it.stableKey }
    private val byKey = records.asReversed().associateBy { it.key }

    fun find(sourceId: Long, stableKey: String, kind: MediaKind, title: String): WatchedTitleRecord? =
        byListing[sourceId to stableKey]?.takeIf { it.kind == kind } ?: byKey[titleKeyOf(kind, title)]

    fun find(channel: Channel): WatchedTitleRecord? =
        find(channel.sourceId, channel.stableKey, channel.kind, channel.name)

    override fun equals(other: Any?): Boolean = other is WatchedTitles && other.records == records

    override fun hashCode(): Int = records.hashCode()
}

/**
 * What each viewer has seen — `FEAT-054`.
 *
 * **Seen is not the same as favourite, and not the same as history.** A film can be all three, any two or none:
 * the heart says "I want this near", the history says "I was in the middle of this", and this says "I know how
 * it ends". So nothing here touches the other two. What it changes is what is offered: a seen title leaves
 * *Continue watching*, and is never suggested.
 *
 * **Two ways in, one fact.** A film reaches its credits, or a series its last episode, and it is written down;
 * or somebody presses the eye on its page because they saw it somewhere else. Nothing remembers which, because
 * nothing would do anything different with the answer.
 *
 * Per viewer, like everything about viewing (`AC-PROF-02`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchedRepository(
    private val dao: WatchedTitleDao,
    private val channelDao: ChannelDao,
    private val favoriteDao: FavoriteDao,
    private val profiles: ProfileRepository,
    /** Names are cleaned on the way out of the database, and that is not the caller's thread's work. */
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** Everything this viewer has seen, last seen first. */
    fun observeAll(): Flow<WatchedTitles> =
        profiles.activeProfile.flatMapLatest { profile -> dao.observeAll(profile?.id ?: Profile.NONE_ID) }
            .distinctUntilChanged()
            .map { rows -> WatchedTitles(rows.mapNotNull { it.toRecordOrNull() }) }
            .flowOn(dispatcher)

    suspend fun all(): WatchedTitles = observeAll().first()

    /** When [channel] was seen, or null, for a page that both shows it and changes it. */
    fun observe(channel: Channel): Flow<WatchedTitleRecord?> =
        observeAll().map { it.find(channel) }.distinctUntilChanged()

    /**
     * What this viewer has seen of one playlist, last seen first, one tile a title.
     *
     * A title seen on another account is here too when this one carries it under the same name and year, and is
     * left out when it does not: a tile that cannot be opened is not a list of anything.
     */
    fun observeList(sourceId: Long): Flow<List<WatchedChannel>> =
        profiles.activeProfile.flatMapLatest { profile ->
            val profileId = profile?.id ?: Profile.NONE_ID
            // The hearts are part of the tile, and nothing else here would notice one being pressed.
            combine(observeAll(), favoriteDao.observeKeysFor(profileId, sourceId)) { seen, _ ->
                listedOn(profileId, sourceId, seen.records)
            }
        }.distinctUntilChanged().flowOn(dispatcher)

    private suspend fun listedOn(
        profileId: Long,
        sourceId: Long,
        records: List<WatchedTitleRecord>,
    ): List<WatchedChannel> {
        val vodRecords = records.filter { it.kind != MediaKind.LIVE }
        val ownKeys = vodRecords.filter { it.sourceId == sourceId }.map { it.stableKey }.distinct()
        val byKey = ownKeys.chunked(KEYS_PER_QUERY)
            .flatMap { channelDao.findAllByStableKeys(profileId, sourceId, it) }
            .associate { it.channel.stableKey to it.channel.toDomain(isFavorite = it.isFavorite) }

        // Resolve both cross-source records AND any same-source record whose provider key changed
        // on refresh, matching by cleaned name and year-tolerant mayBe().
        val unresolved = vodRecords.filter { it.sourceId != sourceId || it.stableKey !in byKey }
        val byName = unresolved.groupBy { it.kind }.flatMap { (kind, titles) ->
            titles.map { it.key.name }.filter { it.isNotBlank() }.distinct().chunked(KEYS_PER_QUERY)
                .flatMap { channelDao.findAllBySearchTitles(profileId, sourceId, kind.name, it) }
        }.map { row ->
            val domain = row.channel.toDomain(isFavorite = row.isFavorite)
            domain to titleKeyOf(domain.kind, domain.name)
        }.groupBy { (_, key) -> key.kind to key.name }

        return vodRecords.mapNotNull { record ->
            val channel = (if (record.sourceId == sourceId) byKey[record.stableKey] else null)
                ?: byName[record.key.kind to record.key.name]
                    ?.firstOrNull { (_, candidateKey) -> candidateKey.mayBe(record.key) }
                    ?.first
            channel?.let { WatchedChannel(it, record.watchedAtEpochMillis) }
        }.distinctBy { titleKeyOf(it.channel.kind, it.channel.name) }
    }

    /** Somebody has seen [channel], now. */
    suspend fun add(channel: Channel) =
        write(channel.sourceId, channel.stableKey, channel.kind, channel.name, channel.logoUrl, now())

    /** The same, from the player, which holds what was watched as a history entry. */
    suspend fun add(entry: HistoryEntry) =
        write(entry.sourceId, entry.titleKey, entry.kind, entry.title, entry.artworkUrl, now())

    /** What pressing the eye does: marks [channel], or takes the mark back. */
    suspend fun toggle(channel: Channel): WatchedChange {
        val removed = remove(channel)
        if (removed.isEmpty()) add(channel)
        return WatchedChange(channel, removed)
    }

    /** Puts back what [toggle] changed, with the day it had. */
    suspend fun undo(change: WatchedChange) {
        if (change.isSeenNow) remove(change.channel)
        change.removed.forEach {
            write(it.sourceId, it.stableKey, it.kind, it.title, it.artworkUrl, it.watchedAtEpochMillis)
        }
    }

    /**
     * They have not, after all.
     *
     * Every listing of the title and not only this one: the eye was lit because one of them was marked, and
     * putting it out has to put it out.
     *
     * Reads directly from `watched_titles` without joining `channels` or spinning up a Room Flow,
     * so toggling watched responds immediately even on large catalogues.
     *
     * @return what was taken, which is nothing when it was not marked.
     */
    suspend fun remove(channel: Channel): List<WatchedTitleRecord> {
        val profileId = profiles.activeProfileId
        val key = titleKeyOf(channel.kind, channel.name)
        return dao.allForProfile(profileId)
            .mapNotNull { it.toRecordOrNull() }
            .filter {
                (it.sourceId == channel.sourceId && it.stableKey == channel.stableKey) ||
                    it.key.mayBe(key)
            }
            .onEach { dao.delete(profileId, it.sourceId, it.stableKey) }
    }

    @Suppress("LongParameterList")
    private suspend fun write(
        sourceId: Long,
        stableKey: String,
        kind: MediaKind,
        title: String,
        artworkUrl: String?,
        at: Long,
    ) {
        // A channel is not something anybody finishes, and a title with no name cannot be listed.
        if (kind == MediaKind.LIVE || title.isBlank()) return
        dao.upsert(
            WatchedTitleEntity(
                profileId = profiles.activeProfileId,
                sourceId = sourceId,
                stableKey = stableKey,
                kind = kind.name,
                title = title,
                artworkUrl = artworkUrl,
                watchedAtEpochMillis = at,
            ),
        )
    }

    private fun WatchedTitleRow.toRecordOrNull(): WatchedTitleRecord? =
        title.toRecordOrNull(changedAtEpochMillis)

    private fun WatchedTitleEntity.toRecordOrNull(changedAt: Long? = null): WatchedTitleRecord? {
        val kind = runCatching { MediaKind.valueOf(kind) }.getOrNull() ?: return null
        return WatchedTitleRecord(
            sourceId = sourceId,
            stableKey = stableKey,
            kind = kind,
            title = title,
            artworkUrl = artworkUrl,
            watchedAtEpochMillis = watchedAtEpochMillis,
            changedAtEpochMillis = changedAt,
        )
    }

    private companion object {
        /** SQLite's 999 variables on Android 11, less the others in the query. See `WatchHistoryRepository`. */
        const val KEYS_PER_QUERY = 900
    }
}
