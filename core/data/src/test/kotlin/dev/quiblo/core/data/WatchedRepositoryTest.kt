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
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.dao.FavoriteDao
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** `FEAT-054`: what a viewer has seen, and which listings that is true of. */
class WatchedRepositoryTest {

    private val dao = FakeWatchedTitleDao()
    private val channelDao: ChannelDao = mockk()
    private val favoriteDao: FavoriteDao = mockk {
        every { observeKeysFor(any(), any()) } returns flowOf(emptyList())
    }
    private var clock = NOW

    private fun repositoryFor(profileId: Long) = WatchedRepository(
        dao = dao,
        channelDao = channelDao,
        favoriteDao = favoriteDao,
        profiles = fakeProfiles(profileId),
        dispatcher = Dispatchers.Unconfined,
        now = { clock },
    )

    private val repository = repositoryFor(1L)

    @Test
    fun `marking a title is seen on its page, with the day`() = runTest {
        val film = film("Harbour Lights (2019)")
        assertNull(repository.observe(film).first())

        repository.add(film)

        assertEquals(NOW, repository.observe(film).first()?.watchedAtEpochMillis)
    }

    /** The 4K listing and the plain one are one film, and somebody who has seen it has seen it. */
    @Test
    fun `seen on one listing is seen on every listing of the same title`() = runTest {
        repository.add(film("EN | Harbour Lights (2019) 4K", key = "a"))

        assertNotNull(repository.observe(film("Harbour Lights (2019)", key = "b")).first())
        assertNotNull(repository.observe(film("Harbour Lights (2019)", key = "c", sourceId = 2L)).first())
    }

    @Test
    fun `a remake, and a series of the same name, are other titles`() = runTest {
        repository.add(film("Harbour Lights (1984)", key = "a"))

        assertNull(repository.observe(film("Harbour Lights (2021)", key = "b")).first())
        assertNull(repository.observe(film("Harbour Lights (1984)", key = "c").copy(kind = MediaKind.SERIES)).first())
    }

    /** `BUG-081` again: a name outside Latin cleans away to nothing, and nothing is not a shared name. */
    @Test
    fun `seeing one Arabic film is not seeing all of them`() = runTest {
        repository.add(film("أضواء الميناء", key = "a"))

        assertNotNull(repository.observe(film("أضواء الميناء", key = "b")).first())
        assertNull(repository.observe(film("ليالي الصيف", key = "c")).first())
    }

    @Test
    fun `taking the mark back takes it back from every listing`() = runTest {
        repository.add(film("Harbour Lights (2019)", key = "a"))
        repository.add(film("Harbour Lights (2019) 4K", key = "b"))

        repository.remove(film("Harbour Lights (2019)", key = "c"))

        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun `undo puts back the day it had`() = runTest {
        val film = film("Harbour Lights (2019)")
        assertTrue(repository.toggle(film).isSeenNow)
        clock = NOW + 1_000

        val change = repository.toggle(film)
        assertFalse(change.isSeenNow)
        assertNull(repository.observe(film).first())
        repository.undo(change)

        assertEquals(NOW, repository.observe(film).first()?.watchedAtEpochMillis)
    }

    @Test
    fun `undoing a mark leaves nothing behind`() = runTest {
        repository.undo(repository.toggle(film("Harbour Lights (2019)")))

        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun `what one viewer has seen is not what another has`() = runTest {
        repository.add(film("Harbour Lights (2019)"))

        assertTrue(repositoryFor(2L).all().records.isEmpty())
    }

    @Test
    fun `a live channel is not something anybody has seen`() = runTest {
        repository.add(film("News One").copy(kind = MediaKind.LIVE))

        assertTrue(dao.rows.value.isEmpty())
    }

    /** What the list on screen is: this playlist's titles, last seen first, one tile each. */
    @Test
    fun `the list holds this playlist's titles, and those seen elsewhere that it also carries`() = runTest {
        repository.add(film("Gone From Here", key = "gone"))
        clock++
        repository.add(film("Harbour Lights (2019)", key = "other-1", sourceId = 2L))
        clock++
        repository.add(film("Only Over There", key = "other-2", sourceId = 2L))
        clock++
        repository.add(film("Night Ferry", key = "own"))
        coEvery { channelDao.findAllByStableKeys(1L, 1L, any()) } returns listOf(row("Night Ferry", "own"))
        coEvery { channelDao.findAllBySearchTitles(1L, 1L, "VOD", any()) } returns
            listOf(row("Harbour Lights (2019)", "here"), row("Harbour Lights (2019) 4K", "here-4k"))

        val list = repository.observeList(1L).first()

        assertEquals(listOf("own", "here"), list.map { it.channel.stableKey })
        assertEquals(listOf(NOW + 3, NOW + 1), list.map { it.watchedAtEpochMillis })
    }

    @Test
    fun `played again since is something to carry on with again`() {
        val record = WatchedTitleRecord(1L, "a", MediaKind.VOD, "Harbour Lights", null, watchedAtEpochMillis = 100L)

        assertTrue(record.settles(playedAt = 100L))
        assertFalse(record.settles(playedAt = 101L))
    }

    /** A weekly programme is finished every week, and the next episode has to bring it back. */
    @Test
    fun `a series the provider has added to since is not behind anybody`() {
        val series = WatchedTitleRecord(1L, "a", MediaKind.SERIES, "Night Ferry", null, watchedAtEpochMillis = 100L)

        assertTrue(series.copy(changedAtEpochMillis = 90L).settles(playedAt = 100L))
        assertFalse(series.copy(changedAtEpochMillis = 110L).settles(playedAt = 100L))
        // A film that was touched is the same film.
        assertTrue(series.copy(kind = MediaKind.VOD, changedAtEpochMillis = 110L).settles(playedAt = 100L))
    }

    private fun film(name: String, key: String = "film", sourceId: Long = 1L) = Channel(
        id = 0L,
        sourceId = sourceId,
        name = name,
        streamUrl = "https://example.invalid/$key",
        kind = MediaKind.VOD,
        tvgId = key,
    )

    private fun row(name: String, key: String) = ChannelWithFavorite(
        channel = ChannelEntity(
            id = 1L,
            sourceId = 1L,
            name = name,
            streamUrl = "https://example.invalid/$key",
            kind = MediaKind.VOD.name,
            groupTitle = "Films",
            tvgId = key,
            stableKey = key,
            sortIndex = 0,
        ),
        isFavorite = false,
    )

    private companion object {
        const val NOW = 1_780_000_000_000L
    }
}
