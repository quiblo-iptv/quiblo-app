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

package dev.quiblo.feature.favorites

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.quiblo.core.data.ChannelRepository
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
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import dev.quiblo.feature.browse.MyListSection
import dev.quiblo.feature.browse.MyListViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric ships an image for. See `ProfileChooserTest` in `:app`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The phone's My List, drawn from the real view model.
 *
 * What is being held is the seam between the two (`BUG-110`): the list and the state of its loading come from
 * one side and are read on the other, and each was right by itself when an empty Favourites was a blank screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
class MyListScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val favourites = MutableStateFlow<List<Channel>>(emptyList())
    private val seen = MutableStateFlow<List<WatchedChannel>>(emptyList())
    private val opened = mutableListOf<Pair<Long, MyListSection>>()

    @Test
    fun `each empty list says how something gets onto it`() {
        show()
        compose.onNodeWithText("Tap the heart on anything to keep it here.").assertIsDisplayed()

        compose.onNodeWithText("Live").performClick()
        compose.onNodeWithText("Tap the heart on any channel to keep it here.").assertIsDisplayed()

        compose.onNodeWithText("Watched").performClick()
        compose.onNodeWithText("Finish something, or mark it as watched, and it lands here.").assertIsDisplayed()
    }

    @Test
    fun `a favourite that was seen has the eye on it, with its year under it`() {
        favourites.value = listOf(FILM)
        seen.value = listOf(WatchedChannel(FILM, 0L))
        show()

        compose.onNodeWithContentDescription("Watched").assertIsDisplayed()
        compose.onNodeWithText("2021").assertIsDisplayed()
    }

    /** The eye would be on every one of them, and the word above them has said it. */
    @Test
    fun `in Watched there is the day instead`() {
        seen.value = listOf(WatchedChannel(FILM, System.currentTimeMillis()))
        show()
        compose.onNodeWithText("Watched").performClick()

        compose.onNodeWithText("Watched").assertIsSelected()
        compose.onNodeWithText("Today").assertIsDisplayed()
        compose.onNodeWithContentDescription("Watched").assertDoesNotExist()

        compose.onNodeWithText("A Kept Film", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a tile says which list it was opened from`() {
        favourites.value = listOf(FILM)
        seen.value = listOf(WatchedChannel(FILM, 0L))
        show()
        openTheFilm()
        compose.onNodeWithText("Watched").performClick()
        openTheFilm()

        assertEquals(listOf(FILM.id to MyListSection.FAVOURITES, FILM.id to MyListSection.WATCHED), opened)
    }

    @Test
    fun `a search that finds nothing says that, and not how to keep something`() {
        favourites.value = listOf(FILM)
        show()

        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasText("Search")).performTextInput("zzz")
        compose.onNodeWithText("Nothing matches that search.").assertIsDisplayed()

        compose.onNodeWithContentDescription("Close search").performClick()
        compose.onNodeWithText("2021").assertIsDisplayed()
    }

    /** The poster is what opens a title, and the one thing here that answers a long press. */
    private fun openTheFilm() {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performClick()
        compose.waitForIdle()
    }

    private fun show() {
        val sources: SourceRepository = mockk { every { observeSources() } returns flowOf(listOf(SOURCE)) }
        val channels: ChannelRepository = mockk(relaxed = true) {
            every { observeFavorites(any(), any()) } answers {
                favourites.map { all -> all.filter { secondArg<String>() in it.name } }
            }
        }
        val watched: WatchedRepository = mockk {
            every { observeList(any()) } returns seen
            every { observeAll() } returns seen.map { titles -> WatchedTitles(titles.map { it.asRecord() }) }
        }
        val guide: GuideRepository = mockk(relaxed = true) {
            every { observeNowPlaying(any()) } returns flowOf(emptyMap())
        }
        val profiles: ProfileRepository = mockk {
            every { activeProfile } returns MutableStateFlow(Profile(id = 1L, name = "Alex"))
            every { activeProfileId } returns 1L
        }
        val viewModel = MyListViewModel(
            sourceRepository = sources,
            channelRepository = channels,
            watched = watched,
            guideRepository = guide,
            metadataRepository = mockk(relaxed = true),
            channelLogoRepository = mockk(relaxed = true),
            profileRepository = profiles,
        )
        compose.setContent {
            MyListScreen(onOpen = { channel, section -> opened += channel.id to section }, viewModel = viewModel)
        }
        compose.waitForIdle()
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
            name = "A Kept Film (2021)",
            streamUrl = "http://host.invalid/91",
            kind = MediaKind.VOD,
        )
    }
}
