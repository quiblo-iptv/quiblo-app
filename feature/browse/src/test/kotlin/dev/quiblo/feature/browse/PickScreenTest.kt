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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickReason
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.Channel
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

/** Pick for me under a thumb: what a swipe says, and what each of its pages offers (`FEAT-055`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w390dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PickScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val said = mutableListOf<Pair<Long, Boolean>>()
    private val done = mutableListOf<String>()
    private var state by mutableStateOf(
        PickUiState(
            isLoading = false,
            hasSource = true,
            cards = (1L..5L).map { card(it) },
            categories = listOf("Drama", "Crime", "Comedy").map { Category(0L, 1L, it, itemCount = 5) },
        ),
    )

    @Test
    fun `swiping the card right is yes, and left is not now`() {
        show()
        swipeCard(by = 220f)
        swipeCard(by = -220f)

        assertEquals(listOf(1L to true, 2L to false), said)
    }

    /** A thumb that rests on a card and moves off it again has not answered anything. */
    @Test
    fun `a short drag puts the card back`() {
        show()
        swipeCard(by = 60f, millis = 1_000L)

        assertTrue(said.isEmpty())
        cardNode().assertIsDisplayed()
    }

    @Test
    fun `the buttons are the same two answers, and the middle one is this title`() {
        show()
        compose.onNodeWithText("I’d watch it").performClick()
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        assertEquals(listOf(1L to true, 2L to false), said)

        compose.onNodeWithText("Watch now").performClick()
        cardNode().performClick()
        assertEquals(listOf("choose 3", "choose 3"), done)
    }

    @Test
    fun `undo is there from the first answer`() {
        show()
        compose.onNodeWithContentDescription("Undo the last answer").assertIsNotEnabled()

        state = state.copy(hasRefusals = true)
        compose.onNodeWithContentDescription("Undo the last answer").assertIsEnabled().performClick()
        assertEquals(listOf("undo"), done)
    }

    @Test
    fun `a card says why it was dealt and what is known of it`() {
        val top = PickCard(channel(1L, "The Lantern Keeper of Osk (2021)"), PickReason.BecauseOf("Low Tide Lullaby"))
        val known = TitleMetadata(rating = 8.1, genres = listOf("Drama", "Mystery", "Crime"), runtimeMinutes = 112)
        state = state.copy(cards = listOf(top), facts = mapOf(top.channel.stableKey to known))
        show()

        compose.onNodeWithText("The Lantern Keeper of Osk").assertIsDisplayed()
        compose.onNodeWithText("2021 • Drama, Mystery • 1h 52m").assertIsDisplayed()
        compose.onNodeWithText("Because you watched Low Tide Lullaby").assertIsDisplayed()
    }

    @Test
    fun `any category can be drawn from, and the one in use is on the row`() {
        show()
        compose.onNodeWithText("Quiblo suggests").assertIsSelected()
        compose.onNodeWithText("All categories…").performScrollTo().performClick()
        compose.onNodeWithText("Comedy").performClick()
        assertEquals(listOf("from ${PickFrom.OneCategory("Comedy")}"), done)

        state = state.copy(from = PickFrom.OneCategory("Comedy"))
        compose.waitForIdle()
        compose.onNode(hasText("Comedy") and isATab()).assertIsSelected()
    }

    @Test
    fun `three yeses offer the three, and start over`() {
        state = state.copy(picks = state.cards.take(3), cards = state.cards.drop(3))
        show()

        compose.onNodeWithText("Three you’d watch").assertIsDisplayed()
        compose.onNodeWithContentDescription("Title 2").performClick()
        compose.onNodeWithText("Start over").performClick()
        assertEquals(listOf("choose 2", "start over"), done)
    }

    /** The deck is still drawn behind the three, and a thumb that misses them is not an answer to its card. */
    @Test
    fun `the card behind the three cannot be answered`() {
        state = state.copy(picks = state.cards.take(3), cards = state.cards.drop(3))
        show()
        compose.onNode(hasContentDescription("Title 4. Watch now")).performTouchInput {
            swipe(start = topCenter, end = topCenter.copy(x = right + 200f), durationMillis = 200L)
        }
        compose.waitForIdle()

        assertTrue(said.isEmpty() && done.isEmpty())
    }

    @Test
    fun `leaving it to Quiblo ends on one of the three`() {
        state = state.copy(picks = state.cards.take(3), cards = state.cards.drop(3))
        show()
        compose.onNodeWithText("Let Quiblo choose").performClick()
        compose.mainClock.advanceTimeBy(LAST_WORD_MILLIS)

        assertEquals(1, done.size)
        assertTrue(done.single() in listOf("choose 1", "choose 2", "choose 3"))
    }

    @Test
    fun `a film plays and a series shows its episodes`() {
        state = state.copy(tonight = card(1L))
        show()
        compose.onNodeWithText("Tonight").assertIsDisplayed()
        compose.onNodeWithText("Play").performClick()

        state = state.copy(tonight = card(2L, MediaKind.SERIES))
        compose.onNodeWithText("See episodes").performClick()
        compose.onNodeWithText("Keep looking").performClick()

        assertEquals(listOf("play 1", "play 2", "keep looking"), done)
    }

    @Test
    fun `an empty deck says whether anything was turned down`() {
        state = state.copy(cards = emptyList(), from = PickFrom.OneCategory("Drama"))
        show()
        compose.onNodeWithText("Nothing new here").assertIsDisplayed()
        compose.onNodeWithText("Show them again").assertDoesNotExist()
        compose.onNodeWithText("Let Quiblo suggest").performClick()

        state = state.copy(hasRefusals = true, from = PickFrom.Quiblo)
        compose.onNodeWithText("That’s all of them").assertIsDisplayed()
        compose.onNodeWithText("Let Quiblo suggest").assertDoesNotExist()
        compose.onNodeWithText("Show them again").performClick()

        assertEquals(listOf("from ${PickFrom.Quiblo}", "show again"), done)
    }

    /** The smallest phone this app is measured on, less the bars of its own. */
    @Test
    @Config(qualifiers = "w360dp-h592dp")
    fun `a short phone still has a card worth looking at, and every answer on the screen`() {
        show()
        val card = cardNode().getUnclippedBoundsInRoot()
        assertTrue("the card is ${card.bottom - card.top} tall", card.bottom - card.top >= MIN_CARD_HEIGHT)
        listOf("Not now", "Watch now", "I’d watch it").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `a phone on its side has the card beside its words`() {
        show()
        val card = cardNode().getUnclippedBoundsInRoot()
        val answer = compose.onNodeWithText("Not now").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the card is ${card.bottom - card.top} tall", card.bottom - card.top >= MIN_CARD_HEIGHT)
        assertTrue(answer.left >= card.right)
    }

    private fun isATab() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun cardNode() = compose.onNode(hasContentDescription(". Watch now", substring = true))

    private fun swipeCard(by: Float, millis: Long = 200L) {
        cardNode().performTouchInput {
            val reach = by.dp.toPx()
            swipe(start = center, end = center.copy(x = center.x + reach), durationMillis = millis)
        }
        compose.waitForIdle()
    }

    private fun show() {
        compose.setContent {
            MaterialTheme {
                PickContent(
                    state = state,
                    actions = PickActions(
                        onBack = { done += "back" },
                        onPlay = { done += "play ${it.id}" },
                        onDrawFrom = { done += "from $it" },
                        onAnswer = { card, isWanted ->
                            said += card.channel.id to isWanted
                            state = state.copy(cards = state.cards.drop(1))
                        },
                        onUndo = { done += "undo" },
                        onChoose = { done += "choose ${it.channel.id}" },
                        onKeepLooking = { done += "keep looking" },
                        onShowAgain = { done += "show again" },
                        onStartOver = { done += "start over" },
                    ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun card(id: Long, kind: MediaKind = MediaKind.VOD) =
        PickCard(channel(id, "Title $id", kind), PickReason.AtRandom)

    private fun channel(id: Long, name: String, kind: MediaKind = MediaKind.VOD) = Channel(
        id = id,
        sourceId = 1L,
        name = name,
        streamUrl = "https://example.invalid/$id",
        kind = kind,
    )

    private companion object {
        val MIN_CARD_HEIGHT = 200.dp

        /** Longer than the light takes to go round, wherever it stops. */
        const val LAST_WORD_MILLIS = 5_000L
    }
}
