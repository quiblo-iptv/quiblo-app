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

import dev.quiblo.core.database.dao.ChannelLogoDao
import dev.quiblo.core.datastore.ChannelLogoStore
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.source.iptvorg.ChannelLogo
import dev.quiblo.source.iptvorg.IptvOrgClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The one download behind every missing logo, and what happens when it fails (`BUG-088`). */
class ChannelLogoRepositoryTest {

    private var now = 1_000_000L
    private var stored = 0

    private val client: IptvOrgClient = mockk()
    private val dao: ChannelLogoDao = mockk(relaxed = true) {
        coEvery { count() } answers { stored }
        coEvery { replaceAll(any()) } answers { stored = firstArg<List<*>>().size }
        coEvery { logoFor(any()) } returns null
        coEvery { logoFor("channel1") } returns LOGO
    }
    private val store: ChannelLogoStore = mockk(relaxed = true) {
        coEvery { isEnabledNow(any()) } returns true
        coEvery { lastRefreshedAt() } answers { if (stored > 0) now else 0L }
    }
    private val repository = ChannelLogoRepository(client, store, dao, fakeProfiles()) { now }

    @Test
    fun `a screen of channels asks for a list that fails once`() = runTest {
        coEvery { client.fetchLogoIndex() } returns null

        repeat(ROWS) { row -> launch { assertNull(repository.logoFor(channel(row))) } }
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { client.fetchLogoIndex() }
    }

    @Test
    fun `it is asked for again after a while, and then used`() = runTest {
        coEvery { client.fetchLogoIndex() } returns null
        repository.logoFor(channel(1))

        now += 14 * MINUTE
        repository.logoFor(channel(1))
        coVerify(exactly = 1) { client.fetchLogoIndex() }

        coEvery { client.fetchLogoIndex() } returns listOf(ChannelLogo("channel1", LOGO))
        now += MINUTE
        assertEquals(LOGO, repository.logoFor(channel(1)))
    }

    @Test
    fun `turning it on asks at once`() = runTest {
        coEvery { client.fetchLogoIndex() } returns null
        repository.logoFor(channel(1))

        repository.setEnabled(true)
        repository.logoFor(channel(1))

        coVerify(exactly = 2) { client.fetchLogoIndex() }
    }

    private fun channel(number: Int) = Channel(
        id = number.toLong(),
        sourceId = 1L,
        name = "Channel $number",
        streamUrl = "xtream:live/$number",
        logoUrl = null,
        groupTitle = "News",
        kind = MediaKind.LIVE,
    )

    private companion object {
        const val ROWS = 12
        const val MINUTE = 60_000L
        const val LOGO = "http://logos.example.invalid/1.png"
    }
}
