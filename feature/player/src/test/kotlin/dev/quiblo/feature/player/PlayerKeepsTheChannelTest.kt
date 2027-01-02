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

import app.cash.turbine.test
import dev.quiblo.core.data.ApplicationScope
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.media.PlaybackState
import dev.quiblo.core.media.PlayerController
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.PlayerSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The heart in the player is about the channel on the screen, and no other (`BUG-147`). */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerKeepsTheChannelTest {

    private val channelRepository: ChannelRepository = mockk(relaxed = true)
    private val controller: PlayerController = mockk(relaxed = true)
    private val settingsRepository: PlayerSettingsRepository = mockk(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { controller.state } returns MutableStateFlow(PlaybackState())
        every { settingsRepository.settings } returns flowOf(PlayerSettings())
        listOf(NEWS, SPORT, FILM).forEach { channel ->
            coEvery { channelRepository.findById(channel.id) } returns channel
            every { channelRepository.observeIsFavorite(channel) } returns flowOf(channel == NEWS)
        }
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `it follows the channel that is changed to`() = runTest {
        val viewModel = viewModel()

        viewModel.isFavoriteChannel.test {
            assertFalse(awaitItem())
            viewModel.load(channelId = NEWS.id)
            assertTrue(awaitItem())
            viewModel.load(channelId = SPORT.id)
            assertFalse(awaitItem())
        }
        viewModel.toggleFavoriteChannel()
        advanceUntilIdle()

        coVerify(exactly = 1) { channelRepository.toggleFavorite(SPORT) }
        coVerify(exactly = 0) { channelRepository.toggleFavorite(NEWS) }
    }

    /** Pressed between two channels, it must not answer for the one that was just left. */
    @Test
    fun `while a channel is being looked up there is nothing to keep`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = NEWS.id)
        advanceUntilIdle()

        viewModel.load(channelId = SPORT.id)
        viewModel.toggleFavoriteChannel()
        advanceUntilIdle()

        coVerify(exactly = 0) { channelRepository.toggleFavorite(any()) }
    }

    @Test
    fun `a film is not kept from here`() = runTest {
        val viewModel = viewModel()
        viewModel.load(channelId = FILM.id)
        advanceUntilIdle()

        viewModel.toggleFavoriteChannel()
        advanceUntilIdle()

        coVerify(exactly = 0) { channelRepository.toggleFavorite(any()) }
    }

    private fun viewModel() = PlayerViewModel(
        controller = controller,
        channelRepository = channelRepository,
        historyRepository = mockk(relaxed = true),
        subtitleRepository = mockk(relaxed = true),
        settingsRepository = settingsRepository,
        applicationScope = ApplicationScope(CoroutineScope(UnconfinedTestDispatcher())),
        watchEvents = mockk(relaxed = true),
        watched = mockk(relaxed = true),
        diagnoser = mockk(relaxed = true),
    )

    private companion object {
        val NEWS = channel(id = 1L, name = "News", kind = MediaKind.LIVE)
        val SPORT = channel(id = 2L, name = "Sport", kind = MediaKind.LIVE)
        val FILM = channel(id = 3L, name = "A Film", kind = MediaKind.VOD)

        fun channel(id: Long, name: String, kind: MediaKind) = Channel(
            id = id,
            sourceId = 1L,
            name = name,
            streamUrl = "http://panel.example.invalid/$id",
            kind = kind,
            tvgId = "epg-$id",
        )
    }
}
