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

package dev.quiblo.feature.vod

import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.data.TitleOpinionRepository
import dev.quiblo.core.data.TitleVersionsRepository
import dev.quiblo.core.data.WatchHistoryRepository
import dev.quiblo.core.data.WatchedChange
import dev.quiblo.core.data.WatchedRepository
import dev.quiblo.core.data.WatchedTitleRecord
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.TitleMetadata
import dev.quiblo.core.model.VodDetails
import dev.quiblo.source.api.VodDetailsResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Play or Resume, and the race that used to decide it.
 *
 * A viewer watches four minutes of a film and presses back. The detail screen returns to the
 * foreground at the same moment the player above it is being disposed and is writing the position
 * it finished with — and the screen used to answer the question by reading once, from a lifecycle
 * effect, with nothing ordering the read against the write. When the read won, the screen offered
 * **Play**. Having read once, it never asked again, so the only fix available to the viewer was to
 * leave the screen and come back.
 *
 * The fix is not a better ordering. It is not needing one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MovieDetailResumeTest {

    private val testDispatcher = StandardTestDispatcher()

    private val channelRepository: ChannelRepository = mockk(relaxed = true)
    private val metadataRepository: TitleMetadataRepository = mockk(relaxed = true)
    private val historyRepository: WatchHistoryRepository = mockk(relaxed = true)
    private val opinions: TitleOpinionRepository = mockk(relaxed = true)

    /** The database, as the screen sees it: a value that can change after the screen has read it. */
    private val resumePosition = MutableStateFlow(0L)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { channelRepository.findById(CHANNEL.id) } returns CHANNEL
        every { channelRepository.observeIsFavorite(any()) } returns flowOf(false)
        every { historyRepository.observeResumePosition(CHANNEL.sourceId, CHANNEL.stableKey) } returns resumePosition
        coEvery { historyRepository.resumePosition(CHANNEL.sourceId, CHANNEL.stableKey) } returns resumePosition.value
        every { metadataRepository.apiKey } returns MutableStateFlow(null)
    }

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    /**
     * The regression test for the whole defect, and the shape of it is the point.
     *
     * The screen is opened and settled *before* the position arrives — which is exactly the order
     * that used to produce "Play" for a film four minutes in. Nothing re-enters the screen and
     * nothing asks again; the write simply lands, and the button follows it.
     */
    @Test
    fun `a position written after the screen has settled still turns Play into Resume`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        assertFalse(viewModel.ready().canResume, "there was nothing watched yet")

        resumePosition.value = FOUR_MINUTES
        advanceUntilIdle()

        assertTrue(viewModel.ready().canResume, "the position arrived and the screen did not notice")
        assertEquals(FOUR_MINUTES, viewModel.ready().resumePositionMillis)
    }

    /**
     * And the other direction, which is the same mechanism read backwards.
     *
     * Forgetting a film from the history has to take the Resume button away, and it did — through
     * a hand-written state update beside the delete. Watching the row instead means the button
     * follows the database whatever changed it.
     */
    @Test
    fun `a position removed while the screen is open takes Resume away`() = runTest {
        resumePosition.value = FOUR_MINUTES
        val viewModel = viewModel()
        advanceUntilIdle()
        assertTrue(viewModel.ready().canResume)

        resumePosition.value = 0L
        advanceUntilIdle()

        assertFalse(viewModel.ready().canResume)
    }

    /** Under ten seconds is not a resume point: it would drop the viewer back at the start. */
    @Test
    fun `a few seconds in is still Play`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        resumePosition.value = 4_000L
        advanceUntilIdle()

        assertFalse(viewModel.ready().canResume)
    }

    /** Neither service waits for the other, so a slow panel does not blank what is already known (`BUG-072`). */
    @Test
    fun `the film database answers while the panel is still thinking`() = runTest {
        val panel = CompletableDeferred<VodDetailsResult>()
        val metadata: TitleMetadata = mockk()
        coEvery { channelRepository.getVodDetails(CHANNEL.id) } coAnswers { panel.await() }
        coEvery { metadataRepository.forTitle(CHANNEL.name, MediaKind.VOD) } returns metadata
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals(metadata, viewModel.ready().metadata)
        assertTrue(viewModel.ready().isEnriching, "the panel has not answered yet")

        val details = VodDetails(vodId = "12", title = CHANNEL.name, overview = "A plot.")
        panel.complete(VodDetailsResult.Success(details))
        advanceUntilIdle()

        assertEquals(details, viewModel.ready().details)
        assertEquals(metadata, viewModel.ready().metadata)
        assertFalse(viewModel.ready().isEnriching)
    }

    // Nothing to choose between: the merge setting is off by default and this test is about the
    // resume point. `TitleVersionLabelTest` and `MergedTitlesQueryTest` cover the other half.
    private val versions: TitleVersionsRepository = mockk {
        every { observeVersions(any()) } returns flowOf(emptyList())
    }

    /** When the film was seen, as the screen sees it. */
    private val seen = MutableStateFlow<WatchedTitleRecord?>(null)
    private val watched: WatchedRepository = mockk(relaxed = true) {
        every { observe(any()) } returns seen
    }

    /** `FEAT-054`: the mark is the database's to report, and the page says what the press did until it is told. */
    @Test
    fun `the eye marks the film, and undo takes it back`() = runTest {
        val change = WatchedChange(CHANNEL, removed = emptyList())
        coEvery { watched.toggle(CHANNEL) } returns change
        val viewModel = viewModel()
        advanceUntilIdle()
        assertNull(viewModel.ready().watchedAtEpochMillis)

        viewModel.toggleWatched()
        seen.value = WatchedTitleRecord(1L, CHANNEL.stableKey, MediaKind.VOD, CHANNEL.name, null, 5L)
        advanceUntilIdle()

        assertEquals(5L, viewModel.ready().watchedAtEpochMillis)
        assertEquals(change, viewModel.ready().watchedChange)

        viewModel.undoWatched()
        advanceUntilIdle()

        coVerify(exactly = 1) { watched.undo(change) }
        assertNull(viewModel.ready().watchedChange, "an undo that is still on offer can be pressed twice")
    }

    private fun viewModel() = MovieDetailViewModel(
        channelId = CHANNEL.id,
        channelRepository = channelRepository,
        metadataRepository = metadataRepository,
        historyRepository = historyRepository,
        opinions = opinions,
        versions = versions,
        watched = watched,
    )

    private fun MovieDetailViewModel.ready() = uiState.value as MovieDetailUiState.Ready

    private companion object {
        val CHANNEL = Channel(
            id = 12L,
            sourceId = 1L,
            name = "Dune",
            streamUrl = "https://example.invalid/dune",
            kind = MediaKind.VOD,
        )

        const val FOUR_MINUTES = 240_000L
    }
}
