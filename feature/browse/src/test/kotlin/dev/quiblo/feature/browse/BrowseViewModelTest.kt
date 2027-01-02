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
import dev.quiblo.core.data.CategoryRepository
import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.FeedRowCacheRepository
import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.PopularEntry
import dev.quiblo.core.data.PopularTitlesRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.RecentlyAddedFeed
import dev.quiblo.core.data.RecommendationRepository
import dev.quiblo.core.data.SettledTitles
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.Suggestion
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.data.WatchHistoryRepository
import dev.quiblo.core.data.titleKeyOf
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowEntry
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import dev.quiblo.core.model.TitleMetadata
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * That a browse feed subscribes only to what it can display.
 *
 * `observeNowPlaying` asks for every programme airing now across a whole source. Movies and
 * Series render no programme anywhere, so combining it into those feeds bought nothing and
 * cost a query per emission on a screen already slow to appear (#001).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val sourceRepository: SourceRepository = mockk()
    private val channelRepository: ChannelRepository = mockk(relaxed = true)
    private val categoryRepository: CategoryRepository = mockk(relaxed = true)
    private val guideRepository: GuideRepository = mockk(relaxed = true)

    // Relaxed and unstubbed: every feed but For You must never touch them, which is what the
    // "subscribes to nothing it cannot draw" assertions below are about.
    private val popularTitles: PopularTitlesRepository = mockk(relaxed = true)
    private val recommendations: RecommendationRepository = mockk(relaxed = true)
    private val metadataRepository: TitleMetadataRepository = mockk(relaxed = true)
    private val historyRepository: WatchHistoryRepository = mockk(relaxed = true)
    private val channelLogoRepository: ChannelLogoRepository = mockk(relaxed = true)
    private val feedRowCache: FeedRowCacheRepository = mockk(relaxed = true)

    /** What the viewer has answered for while the rows are on screen. */
    private val dismissed = MutableStateFlow(SettledTitles(emptyList()))

    private val isMerged = MutableStateFlow(false)

    /**
     * Merging shelves is off, which is every test in this file's assumption.
     *
     * Relaxed would answer `mergeCategories` with an empty flow, and an empty flow inside the
     * `combine` that builds the feed means the feed never emits at all — so every assertion here
     * would time out rather than fail, which is the worst way for a mock to be wrong.
     */
    private val playerSettings: PlayerSettingsRepository = mockk(relaxed = true) {
        every { mergeCategories } returns isMerged
    }

    private val profile = MutableStateFlow<Profile?>(Profile(id = 1L, name = "Alex"))
    private val profileRepository: ProfileRepository = mockk {
        every { activeProfile } returns profile
        every { activeProfileId } answers { profile.value?.id ?: Profile.NONE_ID }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        // Every flow the feed combines is stubbed, not relaxed. A relaxed mock returns a
        // Flow that never emits, which stalls the `combine` — and a stalled combine makes
        // the "does not ask" assertions pass for the wrong reason, by never running at all.
        every { sourceRepository.observeSources() } returns flowOf(listOf(SOURCE))
        every { guideRepository.observeNowPlaying(any()) } returns flowOf(emptyMap())
        every { categoryRepository.observeCategories(any(), any()) } returns flowOf(emptyList())
        every { channelRepository.observeBrowse(any(), any(), any(), any(), any()) } returns
            flowOf(emptyList())
        every { channelRepository.observeFavorites(any(), any()) } returns flowOf(emptyList())
        // The slider's hearts are read from here rather than from the copies it holds, so the
        // Home feed's combine waits on it like any other source.
        every { channelRepository.observeFavoriteKeys(any()) } returns flowOf(emptySet())
        every { channelRepository.observeFavoriteCount(any(), any()) } returns flowOf(0)
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } returns
            flowOf(RecentlyAddedFeed())
        every { channelRepository.observeTitleKinds(any()) } returns flowOf(listOf(MediaKind.VOD, MediaKind.SERIES))
        every { historyRepository.observeContinueWatching(any(), any()) } returns flowOf(emptyList())
        every { recommendations.observeDismissed() } returns dismissed
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `does not ask for the guide on the films feed`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD))

        viewModel.uiState.drain()

        verify(exactly = 0) { guideRepository.observeNowPlaying(any()) }
    }

    @Test
    fun `does not ask for the guide on the series feed`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.SERIES))

        viewModel.uiState.drain()

        verify(exactly = 0) { guideRepository.observeNowPlaying(any()) }
    }

    @Test
    fun `still asks for the guide on the live feed`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))

        viewModel.uiState.drain()

        verify { guideRepository.observeNowPlaying(SOURCE.id) }
    }

    /**
     * The guard around guide requests, exercised through the one door there is.
     *
     * **The top-of-list prefetch has moved to `TvLiveScreen` and these have moved with it.** It
     * used to live in this class because this class could see the whole list; the list is paged
     * now, so the screen is what knows which rows exist. What did *not* move is the guard, and
     * that is what these assert — a screen calling this ten times must cost ten requests and
     * never eleven, however many times the same rows are handed back.
     *
     * The bound is why any of this is safe: "per visible row" against a 20,000-channel account
     * is how this project's provider blocked it, twice.
     */
    @Test
    fun `a list handed to the guide twice costs one request per channel`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))
        val channels = liveChannels(count = 10)

        channels.forEach(viewModel::onRowVisible)
        // The same rows again — a page re-emitted, a category changed back, a keystroke.
        channels.forEach(viewModel::onRowVisible)
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 10) { guideRepository.refreshGuideFor(any()) }
    }

    @Test
    fun `a film is never asked about, because a poster has nowhere to put a programme`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD))

        liveChannels(count = 30).map { it.copy(kind = MediaKind.VOD) }.forEach(viewModel::onRowVisible)
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 0) { guideRepository.refreshGuideFor(any()) }
    }

    @Test
    fun `a refusing panel reaches the screen instead of looking like an empty guide`() = runTest {
        coEvery { guideRepository.refreshGuideFor(any()) } returns GuideOutcome.BLOCKED

        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))
        viewModel.uiState.test {
            awaitItem()
            liveChannels(count = 3).forEach(viewModel::onRowVisible)
            testDispatcher.scheduler.advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(GuideOutcome.BLOCKED, viewModel.uiState.value.guideOutcome)
    }

    @Test
    fun `one channel with listings is enough to stop reporting trouble`() = runTest {
        // Most channels on a large account have no listing, and a guide that reported itself
        // broken on meeting the first of them would be wrong about every working account.
        coEvery { guideRepository.refreshGuideFor(any()) } returnsMany listOf(
            GuideOutcome.EMPTY,
            GuideOutcome.STORED,
            GuideOutcome.EMPTY,
        )

        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))
        viewModel.uiState.test {
            awaitItem()
            liveChannels(count = 3).forEach(viewModel::onRowVisible)
            testDispatcher.scheduler.advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(GuideOutcome.STORED, viewModel.uiState.value.guideOutcome)
    }

    private fun liveChannels(count: Int) = (1..count).map { index ->
        Channel(
            id = index.toLong(),
            sourceId = SOURCE.id,
            name = "Channel $index",
            streamUrl = "http://host.invalid/$index",
            kind = MediaKind.LIVE,
            tvgId = "key-$index",
            providerStreamId = index.toString(),
        )
    }

    /**
     * The catalogue feed carries no list of its own, because the paged one is the list.
     *
     * Two copies of the same query — one paged for the grid, one whole for the state — would be
     * the entire cost paging exists to have removed, hidden behind a field nothing reads.
     */
    @Test
    fun `the catalogue scope does not also read the whole kind`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD))

        viewModel.uiState.drain()

        assertEquals(emptyList<Channel>(), viewModel.uiState.value.items)
        verify(exactly = 0) { channelRepository.observeBrowse(any(), any(), any(), any(), any()) }
    }

    /**
     * A row saved and never shown (#91).
     *
     * The phone's browse screen draws the paged stream and nothing else, and every scope but
     * the catalogue handed it an empty one. The rows were in [BrowseUiState.items] all along.
     */
    @Test
    fun `a list handed over whole reaches the stream the screen draws`() = runTest {
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } returns
            flowOf(RecentlyAddedFeed(items = listOf(POPULAR_CHANNEL)))
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.RECENTLY_ADDED))

        viewModel.listedItems.test {
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(POPULAR_CHANNEL), expectMostRecentItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the newest-first feed reads the newest-first query and nothing else`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.RECENTLY_ADDED))

        viewModel.uiState.drain()

        // Thirty days back, and the window is asserted rather than assumed: a tab answering
        // "what is new" with a film added last March is answering something else.
        verify {
            channelRepository.observeRecentlyAdded(SOURCE.id, RECENT_LIMIT, FIXED_NOW - THIRTY_DAYS_MILLIS)
        }
        // And the cap itself, spelled out rather than read from the code under test. `023`
        // shortened it from forty, and a constant compared against itself would not have noticed.
        assertEquals(15, RECENT_LIMIT)
        // The catalogue query is the one whose absence matters: it returns tens of thousands
        // of rows for a kind this feed does not restrict itself to, and running both would
        // mean the screen paid for a list it never draws.
        verify(exactly = 0) { channelRepository.observeBrowse(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { channelRepository.observeFavorites(any(), any()) }
    }

    @Test
    fun `the newest-first feed subscribes to no guide, no history and no categories`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.RECENTLY_ADDED))

        viewModel.uiState.drain()

        // Three queries a single merged row has nowhere to put an answer from. Categories is
        // the one that was already being asked for and discarded on Favourites before this
        // feed existed; asserting it here is what stops it coming back.
        verify(exactly = 0) { guideRepository.observeNowPlaying(any()) }
        verify(exactly = 0) { historyRepository.observeContinueWatching(any(), any()) }
        verify(exactly = 0) { categoryRepository.observeCategories(any(), any()) }
    }

    /**
     * The For You defect: the popular row was built from a key that had not been read yet.
     *
     * The metadata key lives in an encrypted store, so reading it is a `MasterKey` build and a
     * keystore round trip rather than a field access — and the row was built by a flow that ran
     * exactly once, sampled `apiKey.value`, found null, skipped the fetch and had nothing that
     * would ever ask again. The fake below is that timing and nothing else: the key is null
     * until `load()` is awaited, and the popular list is empty for as long as it is null.
     *
     * **The `delay` is load-bearing and not a sleep.** Without it the test scheduler runs the
     * fire-and-forget `load()` in `init` to completion before the feed's first build, and the
     * race the device loses is one this test would win every time. A store that takes any time
     * at all to answer is the whole of the defect.
     *
     * Red before the fix, and for the reported reason: the row is absent.
     */
    @Test
    fun `the popular row is built after the metadata key has been read, not before`() = runTest {
        val key = MutableStateFlow<String?>(null)
        every { metadataRepository.apiKey } returns key
        coEvery { metadataRepository.load() } coAnswers {
            delay(KEYSTORE_READ_MILLIS)
            key.value = "a-key"
        }
        coEvery { popularTitles.popular(any(), any()) } answers {
            if (key.value == null) emptyList() else listOf(POPULAR_ENTRY)
        }
        coEvery { channelRepository.channelsByIds(any()) } returns listOf(POPULAR_CHANNEL)

        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.drain()

        assertEquals(
            listOf(FeedRowId.POPULAR_MOVIES),
            viewModel.uiState.value.extraRows.map { it.id },
        )
    }

    /**
     * The other half: a key pasted into Settings while the tab is open fills the row.
     *
     * The same mechanism, and it only works because the row is keyed on the value rather than
     * built once from it. Without this the fix would be a one-shot with a longer wait.
     */
    @Test
    fun `a key configured while the tab is open fills the popular row`() = runTest {
        val key = MutableStateFlow<String?>(null)
        every { metadataRepository.apiKey } returns key
        coEvery { metadataRepository.load() } returns Unit
        coEvery { popularTitles.popular(any(), any()) } answers {
            if (key.value == null) emptyList() else listOf(POPULAR_ENTRY)
        }
        coEvery { channelRepository.channelsByIds(any()) } returns listOf(POPULAR_CHANNEL)

        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))
        viewModel.uiState.drain()
        assertEquals(emptyList<FeedRowId>(), viewModel.uiState.value.extraRows.map { it.id })

        key.value = "pasted-in-settings"
        viewModel.uiState.drain()

        assertEquals(
            listOf(FeedRowId.POPULAR_MOVIES),
            viewModel.uiState.value.extraRows.map { it.id },
        )
    }

    @Test
    fun `the catalogue feed still asks for its categories`() = runTest {
        // The other half of the assertion above: skipping the query for the feeds that cannot
        // draw a rail must not skip it for the one that can.
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD))

        viewModel.uiState.drain()

        verify { categoryRepository.observeCategories(SOURCE.id, MediaKind.VOD) }
    }

    /**
     * The slider's heart, pressed (`030` #4).
     *
     * The five titles are chosen once and held by value, so `isFavorite` on those copies was the
     * state from whenever the slider was built: the tap wrote a row and the picture did not move.
     * Here the favourited keys change under a slider that is already built, which is the shape of
     * the report — the heart is pressed on a slider nobody has rebuilt since.
     */
    @Test
    @DisplayName("favouriting a title on the hero slider fills its heart")
    fun `the hero slider follows the favourites it is drawn from`() = runTest {
        val favourites = MutableStateFlow<Set<String>>(emptySet())
        every { channelRepository.observeFavoriteKeys(SOURCE.id) } returns favourites
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } returns
            flowOf(RecentlyAddedFeed(items = listOf(POPULAR_CHANNEL)))
        coEvery { metadataRepository.cachedPreviewFor(any(), any()) } returns TitleMetadata(rating = 7.0)

        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.test {
            awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(false), viewModel.uiState.value.heroItems.map { it.channel.isFavorite })

            favourites.value = setOf(POPULAR_CHANNEL.stableKey)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(true), viewModel.uiState.value.heroItems.map { it.channel.isFavorite })

            cancelAndIgnoreRemainingEvents()
        }
    }

    /**
     * The choice is held by value and outlives the playlist it was made from (`BUG-103`). The heart on
     * a film of a removed playlist wrote a row for a parent that was gone, which ends the app.
     */
    @Test
    @DisplayName("removing a playlist takes its titles off the hero slider")
    fun `the hero slider is chosen again when the playlist changes`() = runTest {
        val sources = MutableStateFlow(listOf(SOURCE))
        val other = SOURCE.copy(id = SOURCE.id + 1)
        val otherFilm = POPULAR_CHANNEL.copy(id = 92L, sourceId = other.id, name = "Another Film")
        every { sourceRepository.observeSources() } returns sources
        every { channelRepository.observeFavoriteKeys(any()) } returns flowOf(emptySet())
        every { channelRepository.observeRecentlyAdded(SOURCE.id, any(), any()) } returns
            flowOf(RecentlyAddedFeed(items = listOf(POPULAR_CHANNEL)))
        every { channelRepository.observeRecentlyAdded(other.id, any(), any()) } returns
            flowOf(RecentlyAddedFeed(items = listOf(otherFilm)))
        coEvery { metadataRepository.cachedPreviewFor(any(), any()) } returns TitleMetadata(rating = 7.0)

        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.test {
            awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(POPULAR_CHANNEL.id), viewModel.uiState.value.heroItems.map { it.channel.id })

            sources.value = listOf(other)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(otherFilm.id), viewModel.uiState.value.heroItems.map { it.channel.id })

            cancelAndIgnoreRemainingEvents()
        }
    }

    /** A category taken away in Settings went on filtering a list with no control left to clear it (`BUG-107`). */
    @Test
    fun `a chosen category that goes away stops filtering`() = runTest {
        val categories = MutableStateFlow(listOf(DRAMA, COMEDY))
        every { categoryRepository.observeCategories(any(), any()) } returns categories
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.CATALOGUE))

        viewModel.uiState.test {
            awaitItem()
            viewModel.selectCategory(DRAMA.title)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(DRAMA.title, viewModel.uiState.value.selectedCategory)

            categories.value = listOf(COMEDY)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.selectedCategory)

            viewModel.selectCategory(COMEDY.title)
            isMerged.value = true
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.selectedCategory)

            cancelAndIgnoreRemainingEvents()
        }
    }

    /** A channel could be made a favourite and was then listed nowhere (`BUG-147`). */
    @Test
    fun `Live has a list of its favourites beside its categories`() = runTest {
        every { categoryRepository.observeCategories(any(), any()) } returns flowOf(listOf(DRAMA, COMEDY))
        every { channelRepository.observeFavoriteCount(SOURCE.id, MediaKind.LIVE) } returns flowOf(3)
        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))

        viewModel.uiState.test {
            awaitItem()
            viewModel.selectCategory(DRAMA.title)
            viewModel.selectFavourites()
            testDispatcher.scheduler.advanceUntilIdle()
            val onFavourites = viewModel.uiState.value
            assertEquals(3, onFavourites.favouriteCount)
            assertTrue(onFavourites.showsFavourites)
            assertEquals(null, onFavourites.selectedCategory)

            viewModel.selectCategory(COMEDY.title)
            testDispatcher.scheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showsFavourites)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the favourites are what is asked for once they are chosen`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.LIVE))
        val reading = backgroundScope.launch(testDispatcher) { viewModel.pagedItems.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectFavourites()
        testDispatcher.scheduler.advanceUntilIdle()

        verify { channelRepository.pagedBrowse(SOURCE.id, MediaKind.LIVE, null, "", favoritesOnly = false) }
        verify { channelRepository.pagedBrowse(SOURCE.id, MediaKind.LIVE, null, "", favoritesOnly = true) }
        reading.cancel()
    }

    @Test
    fun `films have no such list, because theirs is My List`() = runTest {
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD))

        viewModel.uiState.drain()

        assertEquals(null, viewModel.uiState.value.favouriteCount)
        verify(exactly = 0) { channelRepository.observeFavoriteCount(any(), any()) }
    }

    /** One view model serves everybody who uses the television until it is switched off (`BUG-107`). */
    @Test
    fun `the next profile does not open on the last one's choices`() = runTest {
        every { categoryRepository.observeCategories(any(), any()) } returns flowOf(listOf(DRAMA, COMEDY))
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.CATALOGUE))

        viewModel.uiState.test {
            awaitItem()
            viewModel.selectCategory(DRAMA.title)
            viewModel.search("heat")
            testDispatcher.scheduler.advanceUntilIdle()

            profile.value = Profile(id = 2L, name = "Sam")
            testDispatcher.scheduler.advanceUntilIdle()

            assertEquals(null, viewModel.uiState.value.selectedCategory)
            assertEquals("", viewModel.currentQuery.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the next profile's Home is worked out for them`() = runTest {
        val samsFilm = POPULAR_CHANNEL.copy(id = 92L, name = "Sam's Film")
        every { channelRepository.observeFavoriteKeys(any()) } returns flowOf(emptySet())
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } answers {
            flowOf(RecentlyAddedFeed(items = listOf(if (profile.value?.id == 2L) samsFilm else POPULAR_CHANNEL)))
        }
        coEvery { metadataRepository.cachedPreviewFor(any(), any()) } returns TitleMetadata(rating = 7.0)
        every { metadataRepository.apiKey } returns MutableStateFlow(null)
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.test {
            awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(POPULAR_CHANNEL.id), viewModel.uiState.value.heroItems.map { it.channel.id })
            coVerify(exactly = 1) { recommendations.suggestions(any(), any(), any(), any()) }

            profile.value = Profile(id = 2L, name = "Sam")
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(samsFilm.id), viewModel.uiState.value.heroItems.map { it.channel.id })
            coVerify(exactly = 2) { recommendations.suggestions(any(), any(), any(), any()) }

            cancelAndIgnoreRemainingEvents()
        }
    }

    /**
     * Somebody opens a suggestion, presses the eye, and comes back (`FEAT-054`).
     *
     * The row is worked out once a visit. What people are watching is a different claim, and one that having
     * seen the film does not change.
     */
    @Test
    fun `a suggestion goes the moment it is answered for, and a popular title stays`() = runTest {
        every { metadataRepository.apiKey } returns MutableStateFlow("a-key")
        coEvery { popularTitles.popular(any(), any()) } returns listOf(POPULAR_ENTRY)
        coEvery { recommendations.suggestions(any(), any(), any(), any()) } returns
            listOf(Suggestion(POPULAR_CHANNEL.id, MediaKind.VOD, becauseOf = "Another Film"))
        coEvery { channelRepository.channelsByIds(any()) } returns listOf(POPULAR_CHANNEL)
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.drain()
        assertEquals(
            listOf(FeedRowId.POPULAR_MOVIES, FeedRowId.YOU_MAY_LIKE),
            viewModel.uiState.value.extraRows.map { it.id },
        )

        dismissed.value = SettledTitles(listOf(titleKeyOf(MediaKind.VOD, POPULAR_CHANNEL.name)))
        viewModel.uiState.drain()
        assertEquals(listOf(FeedRowId.POPULAR_MOVIES), viewModel.uiState.value.extraRows.map { it.id })
    }

    /**
     * What is remembered is asked about by itself (`BUG-145`).
     *
     * The cache used to be told that only this pass' answer was still wanted, so a row of twenty was thrown
     * away every time the scorer came back with one.
     */
    @Test
    fun `a remembered suggestion is kept while the catalogue has it and nobody has seen it`() = runTest {
        val kept = POPULAR_CHANNEL.copy(id = 93L, name = "A Remembered Film", streamUrl = "http://host.invalid/93")
        val seen = POPULAR_CHANNEL.copy(id = 94L, name = "A Seen Film", streamUrl = "http://host.invalid/94")
        every { metadataRepository.apiKey } returns MutableStateFlow(null)
        coEvery { recommendations.suggestions(any(), any(), any(), any()) } returns
            listOf(Suggestion(POPULAR_CHANNEL.id, MediaKind.VOD, becauseOf = "Another Film"))
        coEvery { recommendations.settled(SOURCE.id) } returns
            SettledTitles(listOf(titleKeyOf(MediaKind.VOD, seen.name)))
        coEvery { channelRepository.channelsByIds(any()) } returns listOf(POPULAR_CHANNEL)
        coEvery { channelRepository.channelsByStableKeys(any(), any()) } returns listOf(kept, seen)

        viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU)).uiState.drain()

        coVerify {
            feedRowCache.append(
                sourceId = SOURCE.id,
                rowId = FeedRowId.YOU_MAY_LIKE,
                fresh = any(),
                watchedSince = any(),
                stillWanted = setOf(kept.stableKey),
                limit = any(),
            )
        }
    }

    /**
     * The parts of Home have nothing to do with one another.
     *
     * The page waited for the slowest of them, which is somebody else's server and then arithmetic over a whole
     * catalogue. What it showed yesterday is drawn meanwhile, and each part takes its own place when it is ready.
     */
    @Test
    fun `Home shows what it has while the rest is worked out, and each part replaces only itself`() = runTest {
        val fetched = CompletableDeferred<List<PopularEntry>>()
        val worked = CompletableDeferred<List<Suggestion>>()
        val yesterday = POPULAR_CHANNEL.copy(id = 95L, name = "Yesterday", streamUrl = "http://host.invalid/95")
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } returns flow { awaitCancellation() }
        every { metadataRepository.apiKey } returns MutableStateFlow("a-key")
        coEvery { popularTitles.popular(any(), any()) } coAnswers { fetched.await() }
        coEvery { recommendations.suggestions(any(), any(), any(), any()) } coAnswers { worked.await() }
        coEvery { channelRepository.channelsByIds(any()) } returns listOf(POPULAR_CHANNEL)
        coEvery { channelRepository.channelsByStableKeys(any(), any()) } returns listOf(yesterday)
        coEvery { feedRowCache.cached(SOURCE.id) } returns
            listOf(FeedRowId.POPULAR_MOVIES, FeedRowId.YOU_MAY_LIKE).associateWith { listOf(yesterday.remembered(it)) }
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))
        fun shown() = viewModel.uiState.value.extraRows.associate { row ->
            row.id to row.items.filterIsInstance<FeedRowItem.Playable>().map { it.channel.id }
        }

        viewModel.uiState.test {
            awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(
                mapOf(FeedRowId.POPULAR_MOVIES to listOf(95L), FeedRowId.YOU_MAY_LIKE to listOf(95L)),
                shown(),
            )

            worked.complete(listOf(Suggestion(POPULAR_CHANNEL.id, MediaKind.VOD, becauseOf = "Another Film")))
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                mapOf(FeedRowId.POPULAR_MOVIES to listOf(95L), FeedRowId.YOU_MAY_LIKE to listOf(POPULAR_CHANNEL.id)),
                shown(),
            )

            fetched.complete(listOf(POPULAR_ENTRY))
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(POPULAR_CHANNEL.id), shown()[FeedRowId.POPULAR_MOVIES])
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** "There is nothing here" is a thing to say when it is known, and not while the newest are being looked for. */
    @Test
    fun `Home with nothing to show yet is still loading`() = runTest {
        val newest = MutableSharedFlow<RecentlyAddedFeed>()
        every { channelRepository.observeRecentlyAdded(any(), any(), any()) } returns newest
        every { channelRepository.observeTitleKinds(any()) } returns flowOf(emptyList())
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.FOR_YOU))

        viewModel.uiState.test {
            awaitItem()
            testDispatcher.scheduler.advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)

            newest.emit(RecentlyAddedFeed(items = emptyList()))
            testDispatcher.scheduler.advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
            cancelAndIgnoreRemainingEvents()
        }
    }

    /**
     * A tab left for longer than its feed goes on reading, and come back to.
     *
     * It was wiped first and then asked for again, so a television showed a spinner over rows it had had a moment
     * before.
     */
    @Test
    fun `a tab come back to shows what it showed until there is something newer`() = runTest {
        val film = POPULAR_CHANNEL
        val again = CompletableDeferred<Unit>()
        var asked = 0
        every { channelRepository.observeCategoryRows(any(), any(), any(), any()) } answers {
            val isFirst = asked++ == 0
            flow {
                if (!isFirst) again.await()
                emit(if (isFirst) listOf(film) else listOf(film, film.copy(id = 96L)))
            }
        }
        every { historyRepository.observeContinueWatching(any(), any()) } returns flowOf(emptyList())
        val viewModel = viewModelFor(BrowseFeed(MediaKind.VOD, BrowseScope.CATEGORY_ROWS))
        viewModel.uiState.drain()
        testDispatcher.scheduler.advanceTimeBy(LEFT_FOR_LONG_MILLIS)

        viewModel.uiState.test {
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(2, asked, "the feed was not read again, so this says nothing")
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(listOf(film.id), viewModel.uiState.value.items.map { it.id })

            again.complete(Unit)
            testDispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(film.id, 96L), viewModel.uiState.value.items.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun Channel.remembered(row: FeedRowId) = FeedRowEntry(
        rowId = row,
        position = 0,
        stableKey = stableKey,
        title = name,
        kind = kind,
        rank = 1.takeIf { row.isRanked },
        becauseOf = "Another Film".takeIf { !row.isRanked },
    )

    /**
     * Subscribes and lets the feed actually resolve.
     *
     * `stateIn(… WhileSubscribed)` emits its initial value the instant it is collected, so
     * awaiting one item proves nothing: the upstream has not run yet. Draining to the first
     * non-loading state is what makes these assertions mean something.
     */
    private suspend fun StateFlow<BrowseUiState>.drain() = test {
        awaitItem()
        testDispatcher.scheduler.advanceUntilIdle()
        cancelAndIgnoreRemainingEvents()
    }

    private fun viewModelFor(feed: BrowseFeed) = BrowseViewModel(
        feed = feed,
        now = { FIXED_NOW },
        sourceRepository = sourceRepository,
        channelRepository = channelRepository,
        categoryRepository = categoryRepository,
        guideRepository = guideRepository,
        metadataRepository = metadataRepository,
        historyRepository = historyRepository,
        channelLogoRepository = channelLogoRepository,
        popularTitles = popularTitles,
        recommendations = recommendations,
        feedRowCache = feedRowCache,
        playerSettings = playerSettings,
        profileRepository = profileRepository,
    )

    private companion object {
        const val FIXED_NOW = 1_700_000_000_000L
        const val THIRTY_DAYS_MILLIS = 30L * 24 * 60 * 60 * 1000

        /** What [BrowseFeed.recentLimit] is, asserted rather than assumed. */
        val RECENT_LIMIT = BrowseFeed(MediaKind.VOD, BrowseScope.RECENTLY_ADDED).recentLimit

        val SOURCE = Source(
            id = 3L,
            name = "Test",
            kind = SourceKind.M3U,
            url = "http://host.invalid/p.m3u",
            createdAtEpochMillis = 0L,
        )

        val DRAMA = Category(id = 1L, sourceId = SOURCE.id, title = "Drama")
        val COMEDY = Category(id = 2L, sourceId = SOURCE.id, title = "Comedy")

        /** One catalogue row for the popular list to resolve to, and one entry pointing at it. */
        val POPULAR_CHANNEL = Channel(
            id = 91L,
            sourceId = SOURCE.id,
            name = "A Popular Film",
            streamUrl = "http://host.invalid/91",
            kind = MediaKind.VOD,
        )

        val POPULAR_ENTRY = PopularEntry(
            rank = 1,
            kind = MediaKind.VOD,
            channelId = POPULAR_CHANNEL.id,
            title = POPULAR_CHANNEL.name,
            posterUrl = null,
        )

        /**
         * How long the encrypted store is made to take.
         *
         * Virtual time, so it costs nothing to run. Any non-zero value reproduces the defect —
         * the number stands for "not instant", which is what a `MasterKey` build is.
         */
        const val KEYSTORE_READ_MILLIS = 50L

        /** Longer than a feed goes on reading once its screen stops looking. */
        const val LEFT_FOR_LONG_MILLIS = 6L * 60 * 1000
    }
}
