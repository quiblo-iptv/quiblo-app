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

package dev.quiblo.tv.ui.pick

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickReason
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.PickActions
import dev.quiblo.feature.browse.PickUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** Pick for me with a remote: what each key says, and where the remote is after it (`FEAT-055`). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvPickScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val said = mutableListOf<Pair<Long, Boolean>>()
    private val done = mutableListOf<String>()
    private lateinit var back: OnBackPressedDispatcher
    private var state by mutableStateOf(
        PickUiState(
            isLoading = false,
            hasSource = true,
            cards = (1L..6L).map { card(it) },
            genres = listOf("Drama", "Crime", "Comedy", "Horror", "Kids"),
        ),
    )

    /** The card keeps the remote from the first press to the last, which is what makes it a game. */
    @Test
    fun `right is yes and left is not now, and the next card has the remote`() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        press(Key.DirectionRight)

        assertEquals(listOf(1L to true, 2L to false, 3L to true), said)
        cardNode(4L).assertIsFocused()
    }

    /** A remote repeats a held key for as long as it is held. */
    @Test
    fun `a key held down is one answer`() {
        show()
        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(HELD_MILLIS)
            keyUp(Key.DirectionRight)
        }
        compose.waitForIdle()

        assertEquals(listOf(1L to true), said)
    }

    @Test
    fun `the middle key is this title, and down takes back the last answer`() {
        show()
        press(Key.DirectionDown)
        assertTrue("there was nothing to take back", done.isEmpty())

        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("undo", "choose 2"), done)
    }

    @Test
    fun `up is what it is drawn from, and down from any of it is the card`() {
        show()
        press(Key.DirectionUp)
        compose.onNodeWithText("Quiblo suggests").assertIsFocused()

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("from ${PickFrom.OneGenre("Drama")}"), done)

        press(Key.DirectionDown)
        cardNode(1L).assertIsFocused()
        assertTrue(said.isEmpty())
    }

    /** It was opened by a tile that says which, and it is that one's page from then on. */
    @Test
    fun `the page is about films or about series, and there is nothing on it to change that`() {
        show()
        compose.onNodeWithText("Random movie").assertExists()
        compose.onNodeWithText("Movies").assertDoesNotExist()
        compose.onNodeWithText("Series").assertDoesNotExist()

        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithText("Quiblo suggests").assertIsFocused()
    }

    /** The new deck arrives while the viewer is still on the row they chose it from. */
    @Test
    fun `a deck being dealt does not take the remote off the chips`() {
        show()
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        state = state.copy(from = PickFrom.Anything, cards = emptyList(), isLoading = true)
        compose.waitForIdle()
        state = state.copy(cards = listOf(card(9L)), isLoading = false)
        compose.waitForIdle()

        compose.onNodeWithText("Anything").assertIsFocused()
    }

    @Test
    fun `the list of genres opens on the one in use, and back closes only the list`() {
        state = state.copy(from = PickFrom.OneGenre("Horror"))
        show()
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        compose.onNodeWithText("All genres…").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Draw from a genre").assertIsDisplayed()
        compose.onNode(isFocused()).assertExists()

        // The remote stays in the list whichever way it is pushed.
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        compose.onNodeWithText("Kids").assertIsFocused()

        goBack()
        compose.onNodeWithText("Draw from a genre").assertDoesNotExist()
        compose.onNodeWithText("All genres…").assertIsFocused()
        assertTrue(done.isEmpty())
    }

    @Test
    fun `choosing from the list lands on what was chosen`() {
        show()
        press(Key.DirectionUp)
        repeat(5) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)

        assertEquals(listOf("from ${PickFrom.OneGenre("Horror")}"), done)
        compose.onNodeWithText("Draw from a genre").assertDoesNotExist()
        compose.onNodeWithText("Horror").assertIsFocused()
    }

    @Test
    fun `three yeses wait on Quiblo, and back is one answer back`() {
        state = state.copy(picks = state.cards.take(3), cards = state.cards.drop(3))
        show()
        compose.onNodeWithText("Let Quiblo choose").assertIsFocused()

        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(1, done.size)
        assertTrue(done.single().startsWith("choose "))

        goBack()
        assertEquals("undo", done.last())
    }

    @Test
    fun `leaving it to Quiblo ends on one of the three`() {
        state = state.copy(picks = state.cards.take(3), cards = state.cards.drop(3))
        show()
        press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(LAST_WORD_MILLIS)

        assertTrue(done.single() in listOf("choose 1", "choose 2", "choose 3"))
    }

    @Test
    fun `tonight is a press away from playing, and back goes on looking`() {
        state = state.copy(tonight = card(1L))
        show()
        compose.onNodeWithText("Play").assertIsFocused()
        press(Key.DirectionCenter)
        goBack()

        assertEquals(listOf("play 1", "keep looking"), done)
    }

    @Test
    fun `back from the deck leaves`() {
        show()
        goBack()
        assertEquals(listOf("back"), done)
    }

    /** The card that had the remote is gone, and something has to have it. */
    @Test
    fun `the last card hands the remote to what there is to press`() {
        state = state.copy(cards = listOf(card(1L)))
        show()
        press(Key.DirectionLeft)
        compose.onNodeWithText("That’s all of them").assertIsDisplayed()
        compose.onNodeWithText("Show them again").assertIsFocused()

        press(Key.DirectionCenter)
        assertEquals(listOf("show again"), done)
    }

    private fun cardNode(id: Long) = compose.onNodeWithContentDescription("Title $id")

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun goBack() {
        compose.runOnUiThread { back.onBackPressed() }
        compose.waitForIdle()
    }

    private fun show() {
        compose.setContent {
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            // A test starts as if it had been touched, and in that mode nothing that is pressed takes focus.
            val inputMode = LocalInputModeManager.current
            SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
            TvPickContent(
                state = state,
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 27.dp),
                actions = PickActions(
                    onBack = { done += "back" },
                    onPlay = { done += "play ${it.id}" },
                    onDrawFrom = {
                        done += "from $it"
                        state = state.copy(from = it)
                    },
                    onAnswer = { card, isWanted ->
                        said += card.channel.id to isWanted
                        state = state.copy(cards = state.cards.drop(1), hasRefusals = state.hasRefusals || !isWanted)
                        if (isWanted) state = state.copy(picks = (state.picks + card).takeLast(2))
                    },
                    onUndo = { done += "undo" },
                    onChoose = { done += "choose ${it.channel.id}" },
                    onKeepLooking = { done += "keep looking" },
                    onShowAgain = { done += "show again" },
                    onStartOver = { done += "start over" },
                ),
            )
        }
        compose.waitForIdle()
    }

    private fun card(id: Long) = PickCard(
        channel = Channel(
            id = id,
            sourceId = 1L,
            name = "Title $id",
            streamUrl = "https://example.invalid/$id",
            kind = MediaKind.VOD,
        ),
        reason = PickReason.AtRandom,
    )

    private companion object {
        /** Long enough for a held key to have repeated a good few times. */
        const val HELD_MILLIS = 2_000L

        /** Longer than the light takes to go round, wherever it stops. */
        const val LAST_WORD_MILLIS = 5_000L
    }
}
