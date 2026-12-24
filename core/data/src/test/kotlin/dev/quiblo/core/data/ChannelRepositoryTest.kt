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

import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.dao.FavoriteDao
import dev.quiblo.core.database.dao.SourceDao
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.SourceEntity
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.SeriesDetails
import dev.quiblo.core.model.SourceKind
import dev.quiblo.source.api.MediaSource
import dev.quiblo.source.api.SeriesDetailsResult
import dev.quiblo.source.api.SeriesSource
import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executors

/**
 * The guard on the ANR reported as #010.
 *
 * A Flow operator runs in its *collector's* context, so `observeBrowse`'s mapping used to
 * happen wherever it was collected — and every collector in the app is a
 * `stateIn(viewModelScope, …)`, which is the main thread. At 67,000 channels, allocating a
 * domain object per row there froze the app.
 *
 * These tests pin the *thread* rather than measuring elapsed time. A timing assertion would
 * pass on a fast machine with the bug fully reintroduced; the thread assertion fails the
 * moment the `flowOn` is removed, which is the only regression worth catching here.
 */
class ChannelRepositoryTest {

    private val channelDao: ChannelDao = mockk(relaxed = true)
    private val favoriteDao: FavoriteDao = mockk(relaxed = true)

    /** One thread with a name of its own, so work can be caught happening on it. */
    private val mappingExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, MAPPING_THREAD_NAME)
    }
    private val mappingDispatcher = mappingExecutor.asCoroutineDispatcher()

    private val repository = ChannelRepository(
        channelDao = channelDao,
        favoriteDao = favoriteDao,
        profiles = fakeProfiles(),
        browseDispatcher = mappingDispatcher,
    )

    @AfterEach
    fun tearDown() {
        mappingExecutor.shutdownNow()
    }

    @Test
    fun `maps browse rows away from the collecting thread`() = runTest {
        // `flowOn` moves everything upstream of it, so the thread the DAO's flow is
        // collected on is the thread the mapping runs on. Recording it here is what makes
        // the claim testable at all — the mapped value itself carries no evidence of where
        // it was made.
        var upstreamThread = ""
        every {
            channelDao.observeBrowse(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns flow {
            upstreamThread = Thread.currentThread().name
            emit(listOf(row(id = 1L, name = "BBC One")))
        }

        val items = withContext(COLLECTOR) {
            repository.observeBrowse(SOURCE_ID, MediaKind.LIVE).first()
        }

        assertRanOnMappingThread(upstreamThread)
        assertEquals("BBC One", items.single().name)
    }

    @Test
    fun `maps favourites away from the collecting thread too`() = runTest {
        // Favourites is the other list that can hold every row a source has, and it was
        // missing the same guard. Asserted separately so one cannot be fixed and the other
        // quietly left behind.
        var upstreamThread = ""
        every { channelDao.observeFavorites(any(), any(), any()) } returns flow {
            upstreamThread = Thread.currentThread().name
            emit(listOf(row(id = 2L, name = "ITV")))
        }

        val items = withContext(COLLECTOR) {
            repository.observeFavorites(SOURCE_ID).first()
        }

        assertRanOnMappingThread(upstreamThread)
        assertEquals("ITV", items.single().name)
        assertEquals(true, items.single().isFavorite)
    }

    /**
     * Asserts the work happened on the mapping thread, tolerating the coroutine suffix.
     *
     * Coroutine debug mode renames the running thread to `<name> @coroutine#N`, so an exact
     * comparison passes or fails depending on whether debug mode is on rather than on
     * whether the code is correct.
     */
    private fun assertRanOnMappingThread(threadName: String) {
        assertTrue(
            threadName.startsWith(MAPPING_THREAD_NAME),
            "expected work on $MAPPING_THREAD_NAME but it ran on $threadName",
        )
    }

    @Test
    fun `carries the favourite flag through the mapping`() = runTest {
        every {
            channelDao.observeBrowse(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns flow {
            emit(
                listOf(
                    row(id = 1L, name = "BBC One", isFavorite = true),
                    row(id = 2L, name = "BBC Two", isFavorite = false),
                ),
            )
        }

        val items = repository.observeBrowse(SOURCE_ID, MediaKind.LIVE).first()

        // Moving the mapping to another thread must not change what it produces. The join
        // is done in SQL and read out here, and this is the assertion that the `flowOn`
        // did not disturb it.
        assertEquals(listOf(true, false), items.map { it.isFavorite })
    }

    @Test
    fun `a dated source is asked for its dates, and nothing else`() = runTest {
        every { channelDao.observeHasAddedDates(SOURCE_ID) } returns flowOf(true)
        every { channelDao.observeRecentlyAdded(any(), any(), any(), any(), any(), any(), any()) } returns
            flowOf(listOf(row(id = 1L, name = "New film")))

        val feed = repository.observeRecentlyAdded(SOURCE_ID, limit = 40, sinceEpochMillis = 100L).first()

        assertEquals(listOf("New film"), feed.items.map { it.name })
        assertTrue(feed.orderedByDate, "a dated source produced a row that does not claim its dates")
        verify(exactly = 0) { channelDao.observeLastInListOrder(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `an undated source falls back to the end of its own list, both kinds interleaved`() = runTest {
        every { channelDao.observeHasAddedDates(SOURCE_ID) } returns flowOf(false)
        every {
            channelDao.observeLastInListOrder(any(), any(), MediaKind.VOD.name, any(), any(), any(), any())
        } returns flowOf(listOf(row(id = 1L, name = "Film A"), row(id = 2L, name = "Film B")))
        every {
            channelDao.observeLastInListOrder(any(), any(), MediaKind.SERIES.name, any(), any(), any(), any())
        } returns flowOf(listOf(row(id = 3L, name = "Series A")))

        val feed = repository.observeRecentlyAdded(SOURCE_ID, limit = 40, sinceEpochMillis = 100L).first()

        // Interleaved, so a playlist listing every film before every series does not fill the
        // whole cap with films. And `orderedByDate` is false, which is what stops the screen
        // above from calling list order a date.
        assertEquals(listOf("Film A", "Series A", "Film B"), feed.items.map { it.name })
        assertFalse(feed.orderedByDate, "list order was presented as a date order")
    }

    /**
     * BUG-073: every panel numbers its series from one.
     *
     * The details held for the session were filed under that number alone, so a household that
     * replaced one account with another opened a series and read the episodes of a different one.
     */
    @Test
    fun `series 12 of one account is not series 12 of the next`() = runTest {
        val repository = repositoryDescribingSeries()

        repository.getSeriesDetails(series(sourceId = 1L))
        val second = repository.getSeriesDetails(series(sourceId = 2L))

        assertEquals("from panel-2.example.invalid", (second as SeriesDetailsResult.Success).details.title)
    }

    /** BUG-074: on a television the app is not restarted for days, and that was the only way to see it. */
    @Test
    fun `an episode that aired since the series was last opened is there when it is opened again`() = runTest {
        var time = 1_000_000L
        val repository = repositoryDescribingSeries(now = { time })

        repository.getSeriesDetails(series(sourceId = 1L))
        time += 5 * 60_000L
        repository.getSeriesDetails(series(sourceId = 1L))
        assertEquals(1, seriesRequests, "going back and forth asked the provider twice")

        time += 24 * 60 * 60_000L
        repository.getSeriesDetails(series(sourceId = 1L))
        assertEquals(2, seriesRequests, "yesterday's episode list was shown as today's")
    }

    private var seriesRequests = 0

    /** A repository over an Xtream source that names, in the title, the panel it was asked of. */
    private fun repositoryDescribingSeries(now: () -> Long = { 0L }): ChannelRepository {
        val panel = object : MediaSource, SeriesSource {
            override val kind = SourceKind.XTREAM

            override suspend fun load(request: SourceRequest) = SourceResult.Failure(SourceError.NotFound)

            override suspend fun seriesDetails(request: SourceRequest, seriesId: String): SeriesDetailsResult {
                seriesRequests++
                return SeriesDetailsResult.Success(
                    SeriesDetails(seriesId = seriesId, title = "from ${request.location}", seasons = emptyList()),
                )
            }
        }
        val sourceDao: SourceDao = mockk {
            coEvery { findById(any()) } answers {
                val id = firstArg<Long>()
                SourceEntity(
                    id = id,
                    name = "Panel $id",
                    kind = SourceKind.XTREAM.name,
                    url = "panel-$id.example.invalid",
                    createdAtEpochMillis = 0L,
                )
            }
        }
        return ChannelRepository(
            channelDao = channelDao,
            favoriteDao = favoriteDao,
            profiles = fakeProfiles(),
            sourceDao = sourceDao,
            mediaSources = mapOf(SourceKind.XTREAM to panel),
            now = now,
        )
    }

    private fun series(sourceId: Long) = Channel(
        id = sourceId,
        sourceId = sourceId,
        name = "A Series",
        streamUrl = "",
        kind = MediaKind.SERIES,
        tvgId = "xtream-series-12",
        providerStreamId = "12",
    )

    /**
     * BUG-031: the two rows on For You ignored the hidden-script setting entirely.
     *
     * Every other catalogue feed hands the mask to its query. This one has no query to hand it
     * to — the popular row and the suggestions row choose their ids elsewhere and come here only
     * to be turned into playable rows — so the filter was simply absent, and a viewer who had
     * hidden Arabic was still offered Arabic titles by the two rows that propose things
     * unprompted.
     */
    @Test
    fun `rows fetched by id drop the writing systems this viewer hid`() = runTest {
        val filtered = ChannelRepository(
            channelDao = channelDao,
            favoriteDao = favoriteDao,
            profiles = fakeProfiles(),
            browseDispatcher = mappingDispatcher,
            hiddenScripts = flowOf(setOf(TitleScript.Arabic)),
        )
        coEvery { channelDao.findAllByIds(any(), any()) } returns listOf(
            row(id = 1L, name = "Dune", scriptMask = TitleScript.Latin.bit),
            row(id = 2L, name = "عيلة 8 نجوم", scriptMask = TitleScript.Arabic.bit),
        )

        val items = filtered.channelsByIds(listOf(1L, 2L))

        assertEquals(listOf("Dune"), items.map { it.name })
    }

    /**
     * The same list, for a catalogue written before schema 19.
     *
     * Those rows carry `SCRIPT_MASK_UNKNOWN`, which has every bit set — deciding them by the mask
     * would hide the whole catalogue. They are decided by their name instead, exactly as every
     * row was before the column existed, and a backfill mid-flight must not change the answer.
     */
    @Test
    fun `rows with no computed mask are still decided by their name`() = runTest {
        val filtered = ChannelRepository(
            channelDao = channelDao,
            favoriteDao = favoriteDao,
            profiles = fakeProfiles(),
            browseDispatcher = mappingDispatcher,
            hiddenScripts = flowOf(setOf(TitleScript.Arabic)),
        )
        coEvery { channelDao.findAllByIds(any(), any()) } returns listOf(
            row(id = 1L, name = "Dune"),
            row(id = 2L, name = "عيلة 8 نجوم"),
        )

        val items = filtered.channelsByIds(listOf(1L, 2L))

        assertEquals(listOf("Dune"), items.map { it.name })
    }

    @Test
    fun `hiding nothing leaves the list untouched`() = runTest {
        coEvery { channelDao.findAllByIds(any(), any()) } returns listOf(
            row(id = 1L, name = "Dune", scriptMask = TitleScript.Latin.bit),
            row(id = 2L, name = "عيلة 8 نجوم", scriptMask = TitleScript.Arabic.bit),
        )

        val items = repository.channelsByIds(listOf(1L, 2L))

        assertEquals(2, items.size)
    }

    private fun row(
        id: Long,
        name: String,
        isFavorite: Boolean = true,
        scriptMask: Int = SCRIPT_MASK_UNKNOWN,
    ) = ChannelWithFavorite(
        channel = ChannelEntity(
            id = id,
            sourceId = SOURCE_ID,
            name = name,
            streamUrl = "http://host.invalid/$id",
            kind = MediaKind.LIVE.name,
            groupTitle = "News",
            stableKey = "key-$id",
            sortIndex = id.toInt(),
            scriptMask = scriptMask,
        ),
        isFavorite = isFavorite,
    )

    private companion object {
        const val SOURCE_ID = 7L
        const val MAPPING_THREAD_NAME = "channel-mapping"

        /** Stands in for the main thread: anything that is not the mapping dispatcher. */
        val COLLECTOR = Dispatchers.IO
    }
}
