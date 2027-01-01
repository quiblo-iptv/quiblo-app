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
import dev.quiblo.core.database.dao.FeedRowDao
import dev.quiblo.core.database.dao.SourceDao
import dev.quiblo.core.model.LiveFormat
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import dev.quiblo.source.api.CredentialStore
import dev.quiblo.source.api.Credentials
import dev.quiblo.source.api.MediaSource
import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceReport
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What a source refresh is currently doing, for the splash screen to describe. */
sealed interface SourceSyncPhase {
    data class Fetching(val sourceName: String) : SourceSyncPhase
    data class Merging(val sourceName: String, val itemCount: Int) : SourceSyncPhase
}

/** The outcome of adding or refreshing a source. */
sealed interface RefreshOutcome {

    /** Content was stored. [report] may still describe skipped entries (AC-PL-04). */
    data class Success(val sourceId: Long, val report: SourceReport) : RefreshOutcome

    data class Failure(val error: SourceError) : RefreshOutcome
}

/**
 * The only layer `:feature:*` talks to for source and channel data (docs/PLAN.md §2).
 *
 * Features never see Room entities, Ktor responses, or `MediaSource` implementations.
 * That containment is what makes swapping or adding a protocol a one-module change.
 */
class SourceRepository(
    private val sourceDao: SourceDao,
    private val channelDao: ChannelDao,
    private val feedRowDao: FeedRowDao,
    private val mediaSources: Map<SourceKind, MediaSource>,
    private val credentialStore: CredentialStore,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val _syncPhase = MutableStateFlow<SourceSyncPhase?>(null)

    /** Live status of the source currently refreshing, or null when idle. */
    val syncPhase: StateFlow<SourceSyncPhase?> = _syncPhase.asStateFlow()

    fun observeSources(): Flow<List<Source>> =
        sourceDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    /**
     * Adds a source and immediately loads it.
     *
     * The row is inserted first so that a failed load leaves the user with a source they
     * can retry, rather than silently discarding what they typed. A source that has never
     * loaded is distinguishable by its null `lastRefreshedEpochMillis`.
     */
    suspend fun addSource(
        name: String,
        url: String,
        kind: SourceKind,
        credentials: Credentials? = null,
    ): RefreshOutcome {
        val entity = Source(
            id = Source.UNSAVED_ID,
            name = name.trim(),
            kind = kind,
            url = url.trim(),
            createdAtEpochMillis = now(),
        ).toEntity().copy(id = 0L)

        val sourceId = sourceDao.insert(entity)

        // Stored before the first load, because the load needs them, and stored encrypted
        // rather than on the source row so a database dump cannot leak them (AC-XT-04).
        if (credentials != null) {
            credentialStore.put(sourceId, credentials)
        }

        return refresh(sourceId)
    }

    /**
     * Reloads a source, replacing its stored content only if the load succeeds.
     *
     * @param merge fold the answer into what is stored rather than swapping it. See
     *   [ChannelDao.mergeForSource]. Off for a refresh somebody asked for and is watching happen;
     *   on for the scheduled one and the one every launch makes ([LaunchSync]), which must not
     *   renumber a catalogue nobody asked to have rebuilt or declare a whole M3U playlist to be
     *   new each time they run.
     */
    suspend fun refresh(sourceId: Long, merge: Boolean = false): RefreshOutcome {
        val source = sourceDao.findById(sourceId)?.toDomain()
        val mediaSource = source?.let { mediaSources[it.kind] }

        return when {
            source == null -> RefreshOutcome.Failure(SourceError.Unknown("Source not found"))

            mediaSource == null ->
                RefreshOutcome.Failure(SourceError.Unknown("No handler for ${source.kind}"))

            else -> try {
                _syncPhase.value = SourceSyncPhase.Fetching(source.name)
                val loaded = mediaSource.load(SourceRequest(sourceId, source.url))
                store(sourceId, source.name, loaded, merge)
            } finally {
                _syncPhase.value = null
            }
        }
    }

    /**
     * Changes a source's name, address or account, keeping it the same source (`BUG-042`).
     *
     * **The only way to apply a new password or a new server address used to be deleting the
     * source and adding it again**, and deleting it cascades away every favourite and resume point
     * it had. IPTV providers change both routinely, so a household paid for every provider-side
     * change with its history. The id is kept, so everything keyed to it stays.
     *
     * Validated the way a new source is: the change is written, the source is refreshed against
     * the panel, and if that fails the previous name, address and credentials are put back — a typo
     * typed on a remote must not break a source that was working. That holds for a viewer who leaves
     * before the panel has answered, too (`BUG-089`): a change nobody saw accepted is not kept. With
     * `BUG-041` no stored row holds the old host or password, so nothing else needs rewriting.
     *
     * @param username for an Xtream source; blank keeps the stored one.
     * @param password for an Xtream source; empty keeps the stored one, so the form never has to
     *   show or hold the current password.
     */
    // One parameter per field of the edit form, and that is the whole of the count.
    @Suppress("LongParameterList")
    suspend fun editSource(
        sourceId: Long,
        name: String,
        url: String,
        username: String? = null,
        password: String? = null,
        /** Which container live channels are asked for (`BUG-043`); null keeps the current choice. */
        liveFormat: LiveFormat? = null,
    ): RefreshOutcome {
        val before = sourceDao.findById(sourceId)
            ?: return RefreshOutcome.Failure(SourceError.Unknown("Source not found"))
        val credentialsBefore = credentialStore.credentials(sourceId)
        val credentialsAfter = if (before.kind == SourceKind.XTREAM.name) {
            val user = username?.trim()?.takeIf { it.isNotEmpty() } ?: credentialsBefore?.username
            val pass = password?.takeIf { it.isNotEmpty() } ?: credentialsBefore?.password
            if (user == null || pass == null) return RefreshOutcome.Failure(SourceError.Unauthorized)
            Credentials(user, pass)
        } else {
            null
        }

        var accepted = false
        return try {
            sourceDao.update(
                before.copy(
                    name = name.trim().ifEmpty { before.name },
                    url = url.trim(),
                    liveFormat = liveFormat?.name ?: before.liveFormat,
                ),
            )
            credentialsAfter?.let { credentialStore.put(sourceId, it) }

            refresh(sourceId).also { outcome -> accepted = outcome is RefreshOutcome.Success }
        } finally {
            if (!accepted) {
                // A cancelled coroutine gets no further than its next suspension, and both of these are.
                withContext(NonCancellable) {
                    sourceDao.update(before)
                    credentialsBefore?.let { credentialStore.put(sourceId, it) }
                }
            }
        }
    }

    /**
     * The account name stored for a source, to fill an edit form with. Never the password: a form
     * that showed it would put it on a screen in front of whoever is in the room.
     */
    suspend fun username(sourceId: Long): String? = credentialStore.credentials(sourceId)?.username

    /** Every source there is, for the scheduled sync, which is not driven by a screen. */
    suspend fun allSourceIds(): List<Long> = sourceDao.allOnce().map { it.id }

    /**
     * Commits a successful load.
     *
     * A failed load leaves the previously stored channels untouched, so losing the
     * network does not empty a list the user was already looking at (AC-DATA-05). A load that
     * succeeded without its films leaves the stored films for the same reason (`BUG-071`).
     */
    private suspend fun store(
        sourceId: Long,
        sourceName: String,
        result: SourceResult,
        merge: Boolean,
    ): RefreshOutcome =
        when (result) {
            is SourceResult.Failure -> RefreshOutcome.Failure(result.error)

            is SourceResult.Success -> {
                _syncPhase.value = SourceSyncPhase.Merging(sourceName, result.channels.size)
                val entities = withContext(Dispatchers.Default) {
                    result.channels.mapIndexed { index, channel ->
                        channel.toEntity(sortIndex = index)
                    }
                }
                val unreadKinds = result.unread.mapTo(mutableSetOf()) { it.name }
                if (merge) {
                    channelDao.mergeForSource(sourceId, entities, now(), unreadKinds)
                } else {
                    channelDao.replaceForSource(sourceId, entities, unreadKinds)
                }
                sourceDao.markRefreshed(sourceId, now())
                // Kept from the last refresh that said, rather than cleared by one that did not (`BUG-043`).
                result.allowedLiveFormats?.let { sourceDao.setAllowedLiveFormats(sourceId, it.joinToString(",")) }
                RefreshOutcome.Success(sourceId, result.report)
            }
        }

    suspend fun deleteSource(sourceId: Long) {
        // Credentials are not in the database, so the cascade cannot reach them. Clearing
        // them explicitly is what stops a removed account leaving material behind.
        credentialStore.clear(sourceId)
        // Nor can it reach the remembered For You rows: that table has no foreign key, because a
        // cache of arithmetic is not owned by the thing it was computed from and a cascade would
        // have been the third reason it could disappear. Cleared here, explicitly, for the same
        // reason the credentials are.
        feedRowDao.clearForSource(sourceId)
        // Channels and favourites cascade via the foreign key.
        sourceDao.deleteById(sourceId)
    }
}
