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

import dev.quiblo.core.database.dao.CategoryOverrideDao
import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.model.MediaKind
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/**
 * *Merge duplicate titles* is about films and series, and channels are neither (`BUG-081`).
 *
 * A film's other copies are offered on its own screen. A channel has no such screen, so with its
 * SD listing standing for the rest, its HD one could not be watched.
 */
class MergeLeavesChannelsAloneTest {

    private val channelDao: ChannelDao = mockk(relaxed = true) {
        every { observeBrowse(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            flowOf(emptyList())
        every { observeCategoryRows(any(), any(), any(), any(), any(), any(), any(), any()) } returns
            flowOf(emptyList())
        every { observeCategoriesByKind(any(), any(), any(), any(), any(), any()) } returns flowOf(emptyList())
    }
    private val overrides: CategoryOverrideDao = mockk {
        every { observeForKind(any(), any()) } returns flowOf(emptyList())
    }

    @Test
    fun `the lists and the category counts merge films and leave channels`() = runTest {
        val channels = ChannelRepository(
            channelDao = channelDao,
            favoriteDao = mockk(relaxed = true),
            profiles = fakeProfiles(),
            mergeDuplicates = flowOf(true),
        )
        val categories = CategoryRepository(channelDao, overrides, fakeProfiles(), mergeDuplicates = flowOf(true))

        listOf(MediaKind.LIVE to 0, MediaKind.VOD to 1, MediaKind.SERIES to 1).forEach { (kind, merged) ->
            channels.observeBrowse(SOURCE_ID, kind).first()
            channels.observeCategoryRows(SOURCE_ID, kind).first()
            categories.observeCategories(SOURCE_ID, kind).first()

            verify(exactly = 1) {
                channelDao.observeBrowse(any(), any(), kind.name, any(), any(), any(), any(), merged, any(), any())
                channelDao.observeCategoryRows(any(), any(), kind.name, any(), any(), merged, any(), any())
                channelDao.observeCategoriesByKind(any(), any(), kind.name, merged, any(), any())
            }
        }
    }

    @Test
    fun `a search finds every listing of a channel`() = runTest {
        val search = SearchRepository(
            channelDao = channelDao,
            profiles = fakeProfiles(),
            titleMetadataDao = mockk(relaxed = true),
            metadataRepository = mockk(relaxed = true),
            mergeDuplicates = flowOf(true),
        )

        search.search(sourceId = SOURCE_ID, query = "news")

        coVerify {
            channelDao.search(any(), any(), MediaKind.LIVE.name, any(), any(), any(), 0, any(), any())
            channelDao.search(any(), any(), MediaKind.VOD.name, any(), any(), any(), 1, any(), any())
        }
    }

    private companion object {
        const val SOURCE_ID = 7L
    }
}
