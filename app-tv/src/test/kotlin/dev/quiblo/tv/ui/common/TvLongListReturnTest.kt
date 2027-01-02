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

package dev.quiblo.tv.ui.common

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.BrowseUiState
import dev.quiblo.feature.browse.BrowseViewModel
import dev.quiblo.tv.ui.browse.TvMergedGrid
import dev.quiblo.tv.ui.live.TvLiveScreen
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * Coming back to a list of thousands lands on the row it was left from (`BUG-097`).
 *
 * The journey is `TvReturnsToTheSameTileTest`'s, on the two screens that one does not cover: the real
 * screens, with a page of rows handed to them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvLongListReturnTest {

    @get:Rule
    val compose = createComposeRule()

    /** Not `Main`: that is bound to the first test's looper, and the rows then never arrive in a later one. */
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val returning = TvReturnSignal()
    private var isPlaying by mutableStateOf(false)
    private var back: OnBackPressedDispatcher? = null

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `Live comes back to the channel that was opened`() {
        val viewModel = viewModel(MediaKind.LIVE)
        show { TvLiveScreen(onPlay = ::play, viewModel = viewModel) }

        watchAndComeBack(presses = 30)

        compose.onNodeWithText(title(30)).assertIsFocused()
        assertFalse("The signal was left for the next tab to find.", returning.consume())
    }

    /** It went to whatever was first on the screen, and the channel had to be found again (`BUG-124`). */
    @Test
    fun `closing a channel's listing comes back to that channel`() {
        val viewModel = viewModel(MediaKind.LIVE)
        show {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TvLiveScreen(onPlay = ::play, viewModel = viewModel)
        }
        compose.onNodeWithText(title(0)).requestFocus()
        repeat(3) { press(Key.DirectionDown) }

        compose.onNode(isFocused()).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        compose.onNodeWithText(NO_LISTING).assertExists()
        compose.onNodeWithText(ADD).assertIsFocused()
        compose.runOnUiThread { back?.onBackPressed() }
        compose.waitForIdle()

        compose.onNodeWithText(NO_LISTING).assertDoesNotExist()
        compose.onNodeWithText(title(3)).assertIsFocused()
    }

    /** Its row goes with it, and the remote had nowhere to come back to (`BUG-147`). */
    @Test
    fun `a channel taken out of the favourites leaves the remote on the one after it`() {
        val viewModel = viewModel(MediaKind.LIVE, favourites = true)
        show {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TvLiveScreen(onPlay = ::play, viewModel = viewModel)
        }

        takeOut(row = 1)
        compose.onNodeWithText(title(2)).assertIsFocused()

        // And on the one before it at the end of the list, and on the shelf itself when there is nothing else.
        takeOut(row = 2)
        compose.onNodeWithText(title(0)).assertIsFocused()
        takeOut(row = 0)
        compose.onNodeWithText(NO_FAVOURITES).assertExists()
        compose.onNodeWithText("Favourites", substring = true).assertIsFocused()
    }

    private fun takeOut(row: Int) {
        compose.onNodeWithText(title(row)).requestFocus()
        compose.onNode(isFocused()).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        press(Key.DirectionCenter)
        compose.runOnUiThread { back?.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(title(row)).assertDoesNotExist()
    }

    @Test
    fun `a merged catalogue comes back to the poster that was opened`() {
        val viewModel = viewModel(MediaKind.VOD)
        show { TvMergedGrid(kind = MediaKind.VOD, onPlay = ::play, viewModel = viewModel) }

        compose.onNodeWithText(title(0)).requestFocus()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        comeBack()

        compose.onNodeWithText(title(2)).assertIsFocused()
        assertFalse("The signal was left for the next tab to find.", returning.consume())
    }

    /** Walking along the bar builds the same list, and it must not take the remote. */
    @Test
    fun `arriving at Live leaves the remote alone`() {
        val viewModel = viewModel(MediaKind.LIVE)
        show { TvLiveScreen(onPlay = ::play, viewModel = viewModel) }
        compose.onNodeWithText(title(0)).requestFocus()
        press(Key.DirectionCenter)

        returning.arm()
        returning.disarm()
        isPlaying = false
        compose.waitForIdle()

        compose.onNode(isFocused()).assertDoesNotExist()
    }

    private fun watchAndComeBack(presses: Int) {
        compose.onNodeWithText(title(0)).requestFocus()
        repeat(presses) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        comeBack()
    }

    private fun comeBack() {
        compose.onNodeWithText(PLAYING).assertExists()
        returning.arm()
        isPlaying = false
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Suppress("UNUSED_PARAMETER")
    private fun play(items: List<Channel>, index: Int) {
        isPlaying = true
    }

    /** The shell as `TvApp` keeps it: taken away while something plays, its saved state held. */
    private fun show(screen: @Composable () -> Unit) {
        compose.setContent {
            val shellState = rememberSaveableStateHolder()
            CompositionLocalProvider(LocalTvReturn provides returning) {
                Box(modifier = Modifier.size(width = 864.dp, height = 444.dp)) {
                    if (isPlaying) {
                        Text(text = PLAYING)
                    } else {
                        shellState.SaveableStateProvider("shell", screen)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun viewModel(kind: MediaKind, favourites: Boolean = false): BrowseViewModel = mockk(relaxed = true) {
        val rows = List(if (favourites) 3 else ROWS) { index ->
            Channel(
                id = index + 1L,
                sourceId = 1L,
                name = title(index),
                streamUrl = "https://example.invalid/$index",
                kind = kind,
                isFavorite = favourites,
            )
        }
        val listed = MutableStateFlow(rows)
        val state = BrowseUiState(isLoading = false, hasSource = true, showsFavourites = favourites)
        every { uiState } returns MutableStateFlow(state)
        every { favouriteKeys } returns listed.map { left -> left.filter { favourites }.map { it.stableKey }.toSet() }
        every { toggleFavorite(any()) } answers { listed.value -= firstArg<Channel>() }
        every { scheduleFor(any()) } returns flowOf(emptyList())
        every { pagedItems } returns listed.map { PagingData.from(it, LOADED) }.cachedIn(scope)
    }

    private fun title(index: Int) = "Title number $index"

    private companion object {
        const val ROWS = 60
        const val PLAYING = "Something is playing"
        const val NO_LISTING = "No listings for this channel."
        const val ADD = "Add to favourites"
        const val NO_FAVOURITES = "No favourite channels yet. Hold OK on a channel to add it."

        /** Said outright, as the database's own pages say it. A list built by hand says it is loading. */
        val LOADED = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = true),
            prepend = LoadState.NotLoading(endOfPaginationReached = true),
            append = LoadState.NotLoading(endOfPaginationReached = true),
        )
    }
}
