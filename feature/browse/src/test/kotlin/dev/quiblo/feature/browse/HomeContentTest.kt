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
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.TitleMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric ships an image for. See `ProfileChooserTest` in `:app`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The phone's Home, drawn at the width of a narrow phone without a ViewModel.
 *
 * What is checked is what a viewer would notice: the shelves the television has, in its order;
 * a tap opening the title it landed on; an unavailable title answering instead of opening; and
 * the screen saying why when it has nothing to show.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
// Native graphics: real fonts measure real text, so positions on screen are positions a phone has.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeContentTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<Channel>()
    private val favourited = mutableListOf<Channel>()
    private val picked = mutableListOf<MediaKind>()
    private var shuffles = 0

    private fun show(state: BrowseUiState) = compose.setContent {
        MaterialTheme {
            HomeContent(
                state = state,
                onOpen = { opened += it },
                onOpenHistory = {},
                onRemoveHistory = {},
                onToggleFavorite = { favourited += it },
                onShuffle = { shuffles++ },
                onVisible = {},
                onPick = { picked += it },
            )
        }
    }

    /** Tall enough that every shelf is composed at once, so their order can be read off the screen. */
    @Test
    @Config(qualifiers = "w360dp-h2000dp")
    fun `the shelves are the television's, in its order`() {
        show(everyShelf())

        val headings = listOf("Popular Movies", "Popular Series", "Recently Added", "You May Like")
        val tops = headings.map { heading ->
            compose.onNodeWithText(heading).assertIsDisplayed().getUnclippedBoundsInRoot().top
        }
        assertEquals(tops.sorted(), tops)
    }

    /** Above the shelves: see `PickTiles`. A kind this playlist has none of has no tile. */
    @Test
    @Config(qualifiers = "w360dp-h2000dp")
    fun `the way into Pick for me is above the shelves, for the kinds there are`() {
        show(everyShelf().copy(pickKinds = listOf(MediaKind.VOD)))

        val tile = compose.onNodeWithText("Random movie").assertIsDisplayed()
        val shelf = compose.onNodeWithText("Popular Movies").getUnclippedBoundsInRoot()
        assertTrue(tile.getUnclippedBoundsInRoot().bottom <= shelf.top)
        compose.onNodeWithText("Random series").assertDoesNotExist()

        tile.performClick()
        assertEquals(listOf(MediaKind.VOD), picked)
    }

    /** Nothing new this month, on a provider with ten thousand films. */
    @Test
    fun `a catalogue with no shelf to show still has something to pick from`() {
        show(BrowseUiState(isLoading = false, hasSource = true, pickKinds = listOf(MediaKind.VOD, MediaKind.SERIES)))

        compose.onNodeWithText("Random series").assertIsDisplayed().performClick()
        assertEquals(listOf(MediaKind.SERIES), picked)
    }

    @Test
    fun `tapping a title opens it`() {
        show(BrowseUiState(isLoading = false, hasSource = true, items = listOf(film(1), series(2))))

        compose.onNodeWithText("Series 2").performClick()

        assertEquals(listOf(series(2)), opened)
    }

    @Test
    fun `a film and a series on the same shelf each say which they are`() {
        show(BrowseUiState(isLoading = false, hasSource = true, items = listOf(film(1), series(2))))

        compose.onNodeWithText("Movie").assertIsDisplayed()
        compose.onNodeWithText("Series").assertIsDisplayed()
    }

    @Test
    fun `a ranked title the provider does not carry says so when tapped, and opens nothing`() {
        show(
            BrowseUiState(
                isLoading = false,
                hasSource = true,
                extraRows = listOf(
                    FeedRow(
                        FeedRowId.POPULAR_MOVIES,
                        listOf(
                            FeedRowItem.Playable(film(1), rank = 1),
                            FeedRowItem.Unavailable(
                                key = "missing",
                                title = "Not Here",
                                kind = MediaKind.VOD,
                                posterUrl = null,
                                rank = 2,
                            ),
                        ),
                    ),
                ),
            ),
        )

        compose.onNodeWithText("Unavailable").assertIsDisplayed()
        compose.onNodeWithText("Not Here").performClick()

        compose.onNodeWithText("Not available yet").assertIsDisplayed()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `a suggestion says what it is there because of`() {
        show(
            BrowseUiState(
                isLoading = false,
                hasSource = true,
                extraRows = listOf(
                    FeedRow(FeedRowId.YOU_MAY_LIKE, listOf(FeedRowItem.Playable(film(1), caption = "Heat"))),
                ),
            ),
        )

        compose.onNodeWithText("You May Like").assertIsDisplayed()
        compose.onNodeWithText("Because you watched Heat").assertIsDisplayed()
    }

    @Test
    fun `a playlist that dates nothing calls its newest entries what they are`() {
        show(BrowseUiState(isLoading = false, hasSource = true, items = listOf(film(1)), orderedByDate = false))

        compose.onNodeWithText("Latest in your playlist").assertIsDisplayed()
    }

    @Test
    fun `the featured title opens from Play, and its heart favourites it`() {
        val featured = film(1)
        show(
            BrowseUiState(
                isLoading = false,
                hasSource = true,
                items = listOf(featured),
                heroItems = listOf(
                    HeroItem(featured, TitleMetadata(overview = "A heist goes wrong.", genres = listOf("Crime"))),
                ),
            ),
        )

        compose.onNodeWithText("A heist goes wrong.").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()
        compose.onNodeWithContentDescription("Add to favourites").performClick()
        compose.onNodeWithContentDescription("Show different featured titles").performClick()

        assertEquals(listOf(featured), opened)
        assertEquals(listOf(featured), favourited)
        assertEquals(1, shuffles)
    }

    @Test
    fun `with no playlist it says where to add one`() {
        show(BrowseUiState(isLoading = false, hasSource = false))

        compose.onNodeWithText("Add a playlist in Sources to see content here.").assertIsDisplayed()
    }

    @Test
    fun `with nothing new this month it says so`() {
        show(BrowseUiState(isLoading = false, hasSource = true))

        compose.onNodeWithText("Nothing has been added to this service in the last thirty days.").assertIsDisplayed()
    }

    @Test
    fun `with no films or series at all it does not blame the month`() {
        show(BrowseUiState(isLoading = false, hasSource = true, orderedByDate = false))

        compose.onNodeWithText("This playlist has no films or series in it.").assertIsDisplayed()
    }

    private fun everyShelf() = BrowseUiState(
        isLoading = false,
        hasSource = true,
        items = listOf(film(1)),
        // Out of order on purpose: the screen's order is its own.
        extraRows = listOf(
            FeedRow(FeedRowId.YOU_MAY_LIKE, listOf(FeedRowItem.Playable(film(2), caption = "Heat"))),
            FeedRow(FeedRowId.POPULAR_SERIES, listOf(FeedRowItem.Playable(series(3), rank = 1))),
            FeedRow(FeedRowId.POPULAR_MOVIES, listOf(FeedRowItem.Playable(film(4), rank = 1))),
        ),
    )

    private fun film(id: Long) = Channel(
        id = id,
        sourceId = SOURCE_ID,
        name = "Film $id",
        streamUrl = "http://host.invalid/movie/$id",
        kind = MediaKind.VOD,
    )

    private fun series(id: Long) = Channel(
        id = id,
        sourceId = SOURCE_ID,
        name = "Series $id",
        streamUrl = "http://host.invalid/series/$id",
        kind = MediaKind.SERIES,
    )

    private companion object {
        const val SOURCE_ID = 1L
    }
}
