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

import dev.quiblo.core.database.dao.WatchedTitleDao
import dev.quiblo.core.database.dao.WatchedTitleRow
import dev.quiblo.core.database.entity.WatchedTitleEntity
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** The watched table, in memory: what these tests ask about is what a sequence of writes leaves behind. */
internal class FakeWatchedTitleDao : WatchedTitleDao {

    val rows = MutableStateFlow<List<WatchedTitleEntity>>(emptyList())

    /** What the catalogue says about when each listing last changed, by stable key. */
    val changedAt = mutableMapOf<String, Long>()

    override fun observeAll(profileId: Long): Flow<List<WatchedTitleRow>> = rows.map { all ->
        all.filter { it.profileId == profileId }
            .sortedByDescending { it.watchedAtEpochMillis }
            .map { WatchedTitleRow(it, changedAt[it.stableKey]) }
    }

    override suspend fun allForProfile(profileId: Long): List<WatchedTitleEntity> =
        rows.value.filter { it.profileId == profileId }.sortedByDescending { it.watchedAtEpochMillis }

    override suspend fun upsert(title: WatchedTitleEntity) {
        delete(title.profileId, title.sourceId, title.stableKey)
        rows.value += title
    }

    override suspend fun delete(profileId: Long, sourceId: Long, stableKey: String) {
        rows.value = rows.value.filterNot {
            it.profileId == profileId && it.sourceId == sourceId && it.stableKey == stableKey
        }
    }
}

/** The real repository over [dao], for the classes that ask it things. */
internal fun watchedRepository(
    dao: FakeWatchedTitleDao = FakeWatchedTitleDao(),
    profileId: Long = 1L,
    now: () -> Long = { 0L },
) = WatchedRepository(
    dao = dao,
    channelDao = mockk(relaxed = true),
    favoriteDao = mockk { every { observeKeysFor(any(), any()) } returns flowOf(emptyList()) },
    profiles = fakeProfiles(profileId),
    dispatcher = Dispatchers.Unconfined,
    now = now,
)
