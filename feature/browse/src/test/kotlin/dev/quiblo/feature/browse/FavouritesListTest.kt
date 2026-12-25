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

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric ships an image for. See `ProfileChooserTest` in `:app`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The phone's Favourites, drawn from the real view model.
 *
 * What is being held is the seam between the two (`BUG-110`): the list and the state of its loading come
 * from one side and are read on the other, and each was right by itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
class FavouritesListTest {

    @get:Rule
    val compose = createComposeRule()

    private val favourites = MutableStateFlow<List<Channel>>(emptyList())

    @Test
    fun `with nothing kept yet it says how to keep something`() {
        show()

        compose.onNodeWithText(HOW_TO).assertIsDisplayed()
    }

    @Test
    fun `with something kept it shows that instead`() {
        favourites.value = listOf(FILM)
        show()

        compose.onNodeWithText(FILM.name).assertIsDisplayed()
        compose.onNodeWithText(HOW_TO).assertDoesNotExist()
    }

    private fun show() {
        val sources: SourceRepository = mockk { every { observeSources() } returns flowOf(listOf(SOURCE)) }
        val channels: ChannelRepository = mockk(relaxed = true) {
            every { observeFavorites(any(), any()) } returns favourites
        }
        val settings: PlayerSettingsRepository = mockk(relaxed = true) {
            every { mergeCategories } returns flowOf(false)
        }
        val profiles: ProfileRepository = mockk {
            every { activeProfile } returns MutableStateFlow(Profile(id = 1L, name = "Alex"))
            every { activeProfileId } returns 1L
        }
        val viewModel = BrowseViewModel(
            feed = BrowseFeed(MediaKind.VOD, BrowseScope.FAVOURITES),
            sourceRepository = sources,
            channelRepository = channels,
            categoryRepository = mockk(relaxed = true),
            guideRepository = mockk(relaxed = true) { every { observeNowPlaying(any()) } returns flowOf(emptyMap()) },
            metadataRepository = mockk(relaxed = true),
            historyRepository = mockk(relaxed = true),
            channelLogoRepository = mockk(relaxed = true),
            popularTitles = mockk(relaxed = true),
            recommendations = mockk(relaxed = true),
            feedRowCache = mockk(relaxed = true),
            playerSettings = settings,
            profileRepository = profiles,
        )
        compose.setContent { BrowseScreen(viewModel = viewModel, onItemClick = {}, emptyMessage = HOW_TO) }
        compose.waitForIdle()
    }

    private companion object {
        const val HOW_TO = "Tap the heart on anything to keep it here."
        val SOURCE = Source(
            id = 3L,
            name = "Test",
            kind = SourceKind.M3U,
            url = "http://host.invalid/p.m3u",
            createdAtEpochMillis = 0L,
        )
        val FILM = Channel(
            id = 91L,
            sourceId = SOURCE.id,
            name = "A Kept Film",
            streamUrl = "http://host.invalid/91",
            kind = MediaKind.VOD,
        )
    }
}
