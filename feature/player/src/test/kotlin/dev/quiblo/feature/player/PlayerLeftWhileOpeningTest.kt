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

package dev.quiblo.feature.player

import dev.quiblo.core.data.ApplicationScope
import dev.quiblo.core.data.AttachResult
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.SubtitleRepository
import dev.quiblo.core.data.WatchEventRepository
import dev.quiblo.core.media.PlaybackState
import dev.quiblo.core.media.PlayerController
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.PlayerSettings
import dev.quiblo.core.model.SubtitleFile
import dev.quiblo.core.model.SubtitleOrigin
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Nothing plays that nobody is in front of (`BUG-070`).
 *
 * A viewer backed out of a film and went looking for another, and the first one's sound came on
 * behind the search. Once; they could not make it happen again, which is what a race looks like
 * from the sofa. Opening a title is a coroutine that waits on a database, a keystore and — for a
 * film — a request to the panel, and on the television the ViewModel outlives the screen. Back
 * pressed inside that wait emptied an engine the wait then filled.
 *
 * Every test here holds the wait open, does the thing a viewer did, and only then lets it finish.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerLeftWhileOpeningTest {

    private val controller: PlayerController = mockk(relaxed = true)
    private val channelRepository: ChannelRepository = mockk(relaxed = true)
    private val settingsRepository: PlayerSettingsRepository = mockk(relaxed = true)
    private val subtitleRepository: SubtitleRepository = mockk(relaxed = true)

    /** The account's URL for the film, which is what the opening is made to wait on. */
    private val filmUrl = CompletableDeferred<String>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { controller.state } returns MutableStateFlow(PlaybackState())
        every { settingsRepository.settings } returns flowOf(PlayerSettings())
        coEvery { subtitleRepository.forTitle(any(), any()) } returns emptyList()
        coEvery { channelRepository.findById(FILM.id) } returns FILM
        coEvery { channelRepository.findById(OTHER.id) } returns OTHER
        coEvery { channelRepository.playbackUrl(any(), FILM.streamUrl) } coAnswers { filmUrl.await() }
        coEvery { channelRepository.playbackUrl(any(), OTHER.streamUrl) } returns OTHER.streamUrl
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = PlayerViewModel(
        controller = controller,
        channelRepository = channelRepository,
        historyRepository = mockk(relaxed = true),
        subtitleRepository = subtitleRepository,
        settingsRepository = settingsRepository,
        applicationScope = ApplicationScope(CoroutineScope(UnconfinedTestDispatcher())),
        watchEvents = mockk<WatchEventRepository>(relaxed = true),
        watched = mockk(relaxed = true),
        diagnoser = mockk(relaxed = true),
    )

    /** The report itself: back, before the film had started. */
    @Test
    fun `a film left while it was still opening never starts`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()

        viewModel.onLeft()
        filmUrl.complete(FILM.streamUrl)
        advanceUntilIdle()

        verify(exactly = 0) { controller.prepare(any()) }
    }

    /** And having left it is not having broken it: the same film opens when it is chosen again. */
    @Test
    fun `and opens normally the next time it is chosen`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()
        viewModel.onLeft()
        filmUrl.complete(FILM.streamUrl)
        advanceUntilIdle()

        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()

        verify(exactly = 1) { controller.prepare(match { it.id == FILM.stableKey }) }
    }

    /**
     * Home, rather than back.
     *
     * The screen pauses the engine when it leaves the foreground, and an engine with nothing in it
     * yet has nothing to pause — so the film used to start a moment later, in the background. It
     * waits for the viewer instead, because they are coming back to it.
     */
    @Test
    fun `a film sent to the background while opening starts when the viewer is back`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()

        viewModel.onStopped()
        filmUrl.complete(FILM.streamUrl)
        advanceUntilIdle()
        verify(exactly = 0) { controller.prepare(any()) }

        viewModel.onStarted()
        advanceUntilIdle()
        verify(exactly = 1) { controller.prepare(match { it.id == FILM.stableKey }) }
    }

    /** Back pressed in the background is still back: there is nobody to start it for. */
    @Test
    fun `left from the background, it does not start at all`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()
        viewModel.onStopped()
        filmUrl.complete(FILM.streamUrl)
        advanceUntilIdle()

        viewModel.onLeft()
        advanceUntilIdle()

        verify(exactly = 0) { controller.prepare(any()) }
    }

    /**
     * Two presses, the second before the first had opened.
     *
     * Each opening used to run to the end regardless, so the one that played was whichever answer
     * arrived last — the first title, under a screen showing the second.
     */
    @Test
    fun `the title chosen last is the one that plays, however late the first answers`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()

        viewModel.load(channelId = OTHER.id)
        advanceUntilIdle()
        filmUrl.complete(FILM.streamUrl)
        advanceUntilIdle()

        verify(exactly = 1) { controller.prepare(any()) }
        verify(exactly = 1) { controller.prepare(match { it.id == OTHER.stableKey }) }
    }

    /**
     * The same door, from the subtitle menu.
     *
     * Adding a subtitle restarts the film with it loaded, after copying the file in. A viewer who
     * picked a file and then left would have had the film restart behind the catalogue.
     */
    @Test
    fun `a subtitle that finishes loading after the film was left does not restart it`() = runTest {
        val copied = CompletableDeferred<AttachResult>()
        coEvery { subtitleRepository.attach(any(), any(), any()) } coAnswers { copied.await() }
        val viewModel = viewModel()
        viewModel.load(channelId = OTHER.id)
        advanceUntilIdle()
        verify(exactly = 1) { controller.prepare(any()) }

        viewModel.attachSubtitleFile("content://picked.example.invalid/1")
        advanceUntilIdle()
        viewModel.onLeft()
        copied.complete(AttachResult.Attached(PICKED))
        advanceUntilIdle()

        verify(exactly = 1) { controller.prepare(any()) }
    }

    private companion object {
        val FILM = Channel(
            id = 2L,
            sourceId = 1L,
            name = "A Film",
            streamUrl = "http://panel.example.invalid/movie/u/p/2.mp4",
            kind = MediaKind.VOD,
            tvgId = "xtream-vod-2",
        )
        val OTHER = Channel(
            id = 3L,
            sourceId = 1L,
            name = "Another Film",
            streamUrl = "http://panel.example.invalid/movie/u/p/3.mp4",
            kind = MediaKind.VOD,
            tvgId = "xtream-vod-3",
        )
        val PICKED = SubtitleFile(
            uri = "file:///subtitles.example.invalid/a.srt",
            label = "a.srt",
            mimeType = "application/x-subrip",
            origin = SubtitleOrigin.PICKED,
        )
    }
}
