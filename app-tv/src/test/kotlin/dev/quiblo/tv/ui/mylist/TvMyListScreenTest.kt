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

package dev.quiblo.tv.ui.mylist

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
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
import dev.quiblo.tv.ui.common.LocalTvReturn
import dev.quiblo.tv.ui.common.TvReturnSignal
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

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** My List with a remote: where it lands, what each tile says, and what opening one reports (`FEAT-054`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvMyListScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val films = (1L..3L).map { channel(it, "Film $it (201$it)", MediaKind.VOD) }
    private val show = channel(4L, "Show 4", MediaKind.SERIES)
    private val favourites = MutableStateFlow(films + show)
    private val seen = MutableStateFlow(listOf(WatchedChannel(films[1].copy(isFavorite = true), 0L)))

    private val returning = TvReturnSignal()
    private val opened = mutableListOf<Triple<List<Long>, Int, MyListSection>>()
    private var isOpen by mutableStateOf(false)

    @Test
    fun `coming down from the bar lands on the list that is on screen`() {
        show()
        press(Key.DirectionDown)
        compose.onNodeWithText("Favourites").assertIsFocused()

        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        compose.onNodeWithText(BAR).assertIsFocused()

        press(Key.DirectionDown)
        compose.onNodeWithText("Watched").assertIsFocused()
    }

    @Test
    fun `each list wears the other's mark, and says what it is about`() {
        show()
        compose.onNodeWithContentDescription("Watched").assertIsDisplayed()
        compose.onNodeWithText("2012").assertIsDisplayed()

        chooseWatched()
        compose.onNodeWithContentDescription("Favourite").assertIsDisplayed()
        compose.onNodeWithContentDescription("Watched").assertDoesNotExist()
        compose.onNodeWithText("2012").assertDoesNotExist()
        compose.onNode(hasText("January 1970") and isFocused().not()).assertIsDisplayed()
    }

    /** The place is among everything on the screen, and not among its own row. */
    @Test
    fun `opening a tile says where it is and which list it came from`() {
        show()
        compose.onNodeWithText("Show 4").requestFocus()
        press(Key.DirectionCenter)

        assertEquals(listOf(Triple(listOf(1L, 2L, 3L, 4L), 3, MyListSection.FAVOURITES)), opened)
    }

    @Test
    fun `backing out of a title comes back to it`() {
        show()
        compose.onNodeWithText("Film 1").requestFocus()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithText(OPENED).assertExists()

        returning.arm()
        isOpen = false
        compose.waitForIdle()

        compose.onNodeWithText("Film 2").assertIsFocused()
    }

    @Test
    fun `an empty list says how something gets onto it, and the chips keep the remote`() {
        favourites.value = emptyList()
        seen.value = emptyList()
        show()
        compose.onNodeWithText("Tap the heart on anything to keep it here.").assertIsDisplayed()

        chooseWatched()
        compose.onNodeWithText("Finish something, or mark it as watched, and it lands here.").assertIsDisplayed()
        compose.onNodeWithText("Watched").assertIsFocused()
    }

    /** Walked to: asking a chip for the remote is entering the row, and the row has its own answer to that. */
    private fun chooseWatched() {
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun show() {
        val viewModel = viewModel()
        compose.setContent {
            val shell = rememberSaveableStateHolder()
            CompositionLocalProvider(LocalTvReturn provides returning) {
                if (isOpen) {
                    Text(OPENED)
                } else {
                    shell.SaveableStateProvider("shell") {
                        Column(modifier = Modifier.size(width = 864.dp, height = 444.dp)) {
                            Text(text = BAR, modifier = Modifier.fillMaxWidth().clickable {})
                            TvMyListScreen(
                                onOpen = { items, index, section ->
                                    opened += Triple(items.map { it.id }, index, section)
                                    isOpen = true
                                },
                                viewModel = viewModel,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(BAR).requestFocus()
        compose.waitForIdle()
    }

    private fun viewModel(): MyListViewModel {
        val sources: SourceRepository = mockk { every { observeSources() } returns flowOf(listOf(SOURCE)) }
        val channels: ChannelRepository = mockk(relaxed = true) {
            every { observeFavorites(any(), any()) } returns favourites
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
        return MyListViewModel(
            sourceRepository = sources,
            channelRepository = channels,
            watched = watched,
            guideRepository = guide,
            metadataRepository = mockk(relaxed = true),
            channelLogoRepository = mockk(relaxed = true),
            profileRepository = profiles,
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

    private fun channel(id: Long, name: String, kind: MediaKind) = Channel(
        id = id,
        sourceId = SOURCE.id,
        name = name,
        streamUrl = "http://host.invalid/$id",
        kind = kind,
    )

    private companion object {
        const val BAR = "the bar"
        const val OPENED = "a title's page"
        val SOURCE = Source(
            id = 3L,
            name = "Test",
            kind = SourceKind.M3U,
            url = "http://host.invalid/p.m3u",
            createdAtEpochMillis = 0L,
        )
    }
}
