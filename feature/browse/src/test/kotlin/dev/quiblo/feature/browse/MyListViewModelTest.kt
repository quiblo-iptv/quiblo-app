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

import app.cash.turbine.test
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.WatchedChannel
import dev.quiblo.core.data.WatchedRepository
import dev.quiblo.core.data.WatchedTitleRecord
import dev.quiblo.core.data.WatchedTitles
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Programme
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

/** What is on each of the two lists, in what order, and what each tile says (`FEAT-054`). */
@OptIn(ExperimentalCoroutinesApi::class)
class MyListViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private val favourites = MutableStateFlow<List<Channel>>(emptyList())
    private val seen = MutableStateFlow<List<WatchedChannel>>(emptyList())
    private val onNow = MutableStateFlow<Map<String, Programme>>(emptyMap())
    private val profile = MutableStateFlow<Profile?>(Profile(id = 1L, name = "Alex"))

    private val sources = MutableStateFlow(listOf(SOURCE))
    private val channelRepository: ChannelRepository = mockk(relaxed = true) {
        every { observeFavorites(SOURCE.id, any()) } answers {
            favourites.map { all -> all.filter { secondArg<String>() in it.name } }
        }
    }
    private val watched: WatchedRepository = mockk {
        every { observeList(SOURCE.id) } returns seen
        every { observeAll() } returns seen.map { titles -> WatchedTitles(titles.map { it.asRecord() }) }
    }
    private val guide: GuideRepository = mockk(relaxed = true) { every { observeNowPlaying(any()) } returns onNow }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `favourites are under what they are, films first and channels last`() = runTest {
        favourites.value = listOf(CHANNEL, SERIES, FILM)

        assertEquals(
            listOf(
                MyListHeading.OfKind(MediaKind.VOD) to listOf(FILM.id),
                MyListHeading.OfKind(MediaKind.SERIES) to listOf(SERIES.id),
                MyListHeading.OfKind(MediaKind.LIVE) to listOf(CHANNEL.id),
            ),
            viewModel().settled().groups.map { group -> group.heading to group.tiles.map { it.channel.id } },
        )
    }

    @Test
    fun `a favourite says its year, whether it was seen, and what a channel has on`() = runTest {
        favourites.value = listOf(CHANNEL, SERIES, FILM)
        seen.value = listOf(WatchedChannel(FILM, DECEMBER_28))
        onNow.value = mapOf(CHANNEL.stableKey to PROGRAMME)

        val tiles = viewModel().settled().groups.flatMap { it.tiles }.associateBy { it.channel.id }

        assertEquals(MyListNote.Year(2021), tiles.getValue(FILM.id).note)
        assertEquals(DECEMBER_28, tiles.getValue(FILM.id).watchedAtEpochMillis)
        assertEquals(null, tiles.getValue(SERIES.id).note)
        assertEquals(null, tiles.getValue(SERIES.id).watchedAtEpochMillis)
        assertEquals(MyListNote.OnNow(PROGRAMME), tiles.getValue(CHANNEL.id).note)
    }

    @Test
    fun `what was seen is under the month it was seen in`() = runTest {
        seen.value = listOf(WatchedChannel(FILM, DECEMBER_28), WatchedChannel(SERIES, NOVEMBER_30))
        val viewModel = viewModel()
        viewModel.show(MyListSection.WATCHED)

        val groups = viewModel.settled().groups

        assertEquals(
            listOf(YearMonth.of(2026, 12), YearMonth.of(2026, 11)).map(MyListHeading::InMonth),
            groups.map { it.heading },
        )
        assertEquals(MyListNote.Seen(DECEMBER_28), groups.first().tiles.single().note)
    }

    @Test
    fun `a chip narrows the list, and the other list opens as if nobody had pressed one`() = runTest {
        favourites.value = listOf(SERIES, FILM)
        seen.value = listOf(WatchedChannel(FILM, DECEMBER_28), WatchedChannel(SERIES, NOVEMBER_30))
        val viewModel = viewModel()

        viewModel.narrowTo(MediaKind.SERIES)
        assertEquals(listOf(SERIES.id), viewModel.settled().channels.map { it.id })

        viewModel.show(MyListSection.WATCHED)
        assertEquals(MyListFilter(section = MyListSection.WATCHED), viewModel.filter.value)
        assertEquals(listOf(FILM.id, SERIES.id), viewModel.settled().channels.map { it.id })
    }

    /** Nobody has watched a channel to its end, so the chip for it would be a list that cannot be filled. */
    @Test
    fun `channels are one of the favourites and not one of what was seen`() {
        assertTrue(MediaKind.LIVE in MyListFilter(MyListSection.FAVOURITES).kinds)
        assertTrue(MediaKind.LIVE !in MyListFilter(MyListSection.WATCHED).kinds)
    }

    @Test
    fun `both lists can be searched`() = runTest {
        favourites.value = listOf(SERIES, FILM)
        seen.value = listOf(WatchedChannel(FILM, DECEMBER_28), WatchedChannel(SERIES, NOVEMBER_30))
        val viewModel = viewModel()

        viewModel.search("Film")
        assertEquals(listOf(FILM.id), viewModel.settled().channels.map { it.id })

        viewModel.show(MyListSection.WATCHED)
        viewModel.search(" film ")
        assertEquals(listOf(FILM.id), viewModel.settled().channels.map { it.id })
    }

    /** One view model serves everybody who uses the television until it is switched off (`BUG-107`). */
    @Test
    fun `the next profile opens on its own favourites`() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            viewModel.show(MyListSection.WATCHED)
            viewModel.search("film")
            dispatcher.scheduler.advanceUntilIdle()

            profile.value = Profile(id = 2L, name = "Sam")
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(MyListFilter(), viewModel.filter.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with no playlist it says so, and does not wait for one`() = runTest {
        sources.value = emptyList()

        val state = viewModel().settled()

        assertEquals(false, state.isLoading)
        assertEquals(false, state.hasSource)
    }

    @Test
    fun `a channel in view is asked about once, and a film never`() = runTest {
        coEvery { guide.hasGuideFor(any(), any()) } returns false
        coEvery { guide.refreshGuideFor(any()) } returns GuideOutcome.STORED
        val viewModel = viewModel()

        repeat(2) { listOf(CHANNEL, FILM).forEach(viewModel::onTileVisible) }
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { guide.refreshGuideFor(CHANNEL) }
        coVerify(exactly = 0) { guide.refreshGuideFor(FILM) }
    }

    private suspend fun MyListViewModel.settled(): MyListUiState {
        uiState.test {
            dispatcher.scheduler.advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        return uiState.value
    }

    private fun viewModel(): MyListViewModel {
        val sourceRepository: SourceRepository = mockk { every { observeSources() } returns sources }
        val profileRepository: ProfileRepository = mockk {
            every { activeProfile } returns profile
            every { activeProfileId } answers { profile.value?.id ?: Profile.NONE_ID }
        }
        return MyListViewModel(
            sourceRepository = sourceRepository,
            channelRepository = channelRepository,
            watched = watched,
            guideRepository = guide,
            metadataRepository = mockk(relaxed = true),
            channelLogoRepository = mockk(relaxed = true),
            profileRepository = profileRepository,
            now = { DECEMBER_28 },
            zone = { ZoneOffset.UTC },
        )
    }

    private fun WatchedChannel.asRecord() = WatchedTitleRecord(
        sourceId = channel.sourceId,
        stableKey = channel.stableKey,
        kind = channel.kind,
        title = channel.name,
        artworkUrl = null,
        watchedAtEpochMillis = watchedAtEpochMillis,
    )

    private companion object {
        val DECEMBER_28 = Instant.parse("2026-12-28T21:00:00Z").toEpochMilli()
        val NOVEMBER_30 = Instant.parse("2026-11-30T21:00:00Z").toEpochMilli()

        val SOURCE = Source(
            id = 3L,
            name = "Test",
            kind = SourceKind.M3U,
            url = "http://host.invalid/p.m3u",
            createdAtEpochMillis = 0L,
        )

        fun kept(id: Long, name: String, kind: MediaKind) = Channel(
            id = id,
            sourceId = SOURCE.id,
            name = name,
            streamUrl = "http://host.invalid/$id",
            kind = kind,
            providerStreamId = "$id",
            isFavorite = true,
        )

        val FILM = kept(1L, "A Kept Film (2021)", MediaKind.VOD)
        val SERIES = kept(2L, "A Kept Series", MediaKind.SERIES)
        val CHANNEL = kept(3L, "A Kept Channel", MediaKind.LIVE)

        val PROGRAMME = Programme(
            id = 1L,
            sourceId = SOURCE.id,
            channelKey = "http://host.invalid/3",
            title = "The News",
            startEpochMillis = 0L,
            endEpochMillis = 1L,
        )
    }
}
