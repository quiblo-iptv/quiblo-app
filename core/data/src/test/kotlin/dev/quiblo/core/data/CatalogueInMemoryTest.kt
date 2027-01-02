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
import dev.quiblo.core.database.dao.ChannelTitle
import dev.quiblo.core.database.dao.TitleFactRow
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.model.MediaKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * That sixty thousand titles are read once, and again only for a reason.
 *
 * They used to be read for every hand of Pick for me and every time Home was opened, which on a television was
 * longer than anybody waited.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CatalogueInMemoryTest {

    private var newest = 2L
    private var described = 1_000
    private var hidden = emptyList<String>()
    private var facts = listOf(fact("alpha"), fact("bravo"))

    private val channelDao: ChannelDao = mockk {
        coEvery { newestId(SOURCE_ID) } answers { newest }
        coEvery { hiddenCategories(any()) } answers { hidden }
        coEvery { titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } coAnswers {
            delay(READING)
            (1L..newest).map { ChannelTitle(id = it, name = NAMES[it.toInt() - 1], kind = MediaKind.VOD.name) }
        }
    }
    private val metadataDao: TitleMetadataDao = mockk {
        coEvery { count() } answers { described }
        coEvery { allFactRows() } answers { facts }
    }

    private fun TestScope.catalogue() = CatalogueInMemory(
        channelDao = channelDao,
        titleMetadataDao = metadataDao,
        profiles = fakeProfiles(),
        scope = CoroutineScope(backgroundScope.coroutineContext),
    )

    private fun TestScope.letItBeRead() = advanceTimeBy(READING * 2)

    private fun read(times: Int) = coVerify(exactly = times) {
        channelDao.titlesForMetadata(any(), any(), any())
    }

    @Test
    fun `however many ask at once, it is read once, and not again after that`() = runTest {
        val catalogue = catalogue()

        val pools = List(3) { async { catalogue.pool(SOURCE_ID) } }.awaitAll()
        catalogue.pool(SOURCE_ID)

        assertEquals(listOf(2, 2, 2), pools.map { it?.size })
        read(times = 1)
    }

    @Test
    fun `whoever cannot wait is told there is nothing yet, and it is there the next time`() = runTest {
        val catalogue = catalogue()

        assertNull(catalogue.poolIfHeld(SOURCE_ID))
        letItBeRead()

        assertEquals(2, catalogue.poolIfHeld(SOURCE_ID)?.size)
        read(times = 1)
    }

    /** Waited for by whoever is working something out, and not by whoever is in front of a screen. */
    @Test
    fun `a playlist with something new in it is read again`() = runTest {
        val catalogue = catalogue()
        catalogue.pool(SOURCE_ID)
        newest = 3L

        assertEquals(2, catalogue.poolIfHeld(SOURCE_ID)?.size)
        assertEquals(3, catalogue.pool(SOURCE_ID)?.size)
        read(times = 2)
    }

    /** They arrive one at a time for as long as the catalogue is being looked up. */
    @Test
    fun `a few more descriptions are not worth reading it again for, and many are`() = runTest {
        val catalogue = catalogue()
        catalogue.pool(SOURCE_ID)

        described += 50
        catalogue.pool(SOURCE_ID)
        letItBeRead()
        read(times = 1)

        described += 500
        catalogue.pool(SOURCE_ID)
        letItBeRead()
        read(times = 2)
    }

    @Test
    fun `another viewer's hidden categories make it another catalogue`() = runTest {
        val catalogue = catalogue()
        catalogue.pool(SOURCE_ID)
        hidden = listOf("Kids")

        assertNull(catalogue.poolIfHeld(SOURCE_ID))
    }

    @Test
    fun `a catalogue nobody has described is not read to find that out`() = runTest {
        facts = emptyList()

        assertNull(catalogue().pool(SOURCE_ID))
        read(times = 0)
    }

    private companion object {
        const val SOURCE_ID = 4L
        const val READING = 900L
        val NAMES = listOf("Alpha", "Bravo", "Charlie")

        fun fact(name: String) = TitleFactRow(
            searchTitle = name,
            kind = MediaKind.VOD.name,
            year = 0,
            genres = "Drama",
            overview = null,
            originalLanguage = "en",
            popularity = null,
            rating = null,
            releaseYear = null,
            runtimeMinutes = null,
        )
    }
}
