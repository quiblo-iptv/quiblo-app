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

import dev.quiblo.core.data.CachedPickDeck
import dev.quiblo.core.data.PickAnswer
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickReason
import dev.quiblo.core.data.PickRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.RecommendationRepository
import dev.quiblo.core.data.SettledTitles
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.TitleKey
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Pick for me: what is on the table after each thing a viewer can do to it (`FEAT-055`). */
@OptIn(ExperimentalCoroutinesApi::class)
class PickViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val sources = MutableStateFlow(listOf(SOURCE))
    private val settled = MutableStateFlow(SettledTitles(emptyList()))
    private val answers = MutableStateFlow<List<PickAnswer>>(emptyList())
    private val cachedDecks = mutableMapOf<Pair<MediaKind, PickFrom>, CachedPickDeck>()

    /** Everything there is to deal, for each way of asking. */
    private val decks = mutableMapOf<Pair<MediaKind, PickFrom>, List<PickCard>>(
        (MediaKind.VOD to PickFrom.Quiblo) to (1L..12L).map { card(it) },
        (MediaKind.VOD to PickFrom.OneGenre("Comedy")) to (20L..22L).map { card(it) },
        (MediaKind.SERIES to PickFrom.Quiblo) to (40L..44L).map { card(it, MediaKind.SERIES) },
    )

    /** What the repository does, less where its cards come from: that is `PickRepositoryTest`'s. */
    private val picks: PickRepository = mockk {
        coEvery { availableGenres(any(), any()) } returns listOf("Action", "Comedy", "Drama", "Horror")
        every { cachedDeck(any(), any(), any()) } answers {
            cachedDecks[secondArg<MediaKind>() to thirdArg<PickFrom>()]
        }
        every { rememberDeck(any(), any(), any(), any(), any()) } answers {
            cachedDecks[secondArg<MediaKind>() to thirdArg<PickFrom>()] =
                CachedPickDeck(arg(3), arg(4))
        }
        coEvery { deal(any(), any(), any(), any()) } answers {
            val except = arg<List<TitleKey>>(3)
            decks[secondArg<MediaKind>() to thirdArg<PickFrom>()].orEmpty()
                .filterNot { it.key in except }
                .take(HAND)
        }
        every { observeAnswers(any(), any()) } returns answers
        every { answer(any(), any()) } answers {
            answers.update { it + PickAnswer(firstArg(), secondArg(), atEpochMillis = 0L) }
        }
        every { takeBack(any(), any()) } answers {
            answers.value.lastOrNull()?.card.also { answers.update { it.dropLast(1) } }
        }
        every { forgetRefusals(any(), any()) } answers {
            cachedDecks.keys.removeIf { it.first == secondArg<MediaKind>() }
            answers.update { said -> said.filter { it.isWanted } }
        }
        every { startOver(any(), any()) } answers {
            cachedDecks.keys.removeIf { it.first == secondArg<MediaKind>() }
            answers.value = emptyList()
        }
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing is dealt until a kind has been asked for, and then only that kind`() = onTheTable(opens = null) {
        coVerify(exactly = 0) { picks.deal(any(), any(), any(), any()) }

        viewModel.open(MediaKind.SERIES)
        settle()

        assertEquals(listOf(40L, 41L, 42L, 43L, 44L), ids)
        coVerify(exactly = 0) { picks.deal(any(), MediaKind.VOD, any(), any()) }
    }

    @Test
    fun `an answer brings the next card up, and a yes takes a place`() = onTheTable {
        say(yes = false)
        say(yes = true)

        assertEquals(3L, ids.first())
        assertEquals(listOf(2L), state.picks.map { it.channel.id })
        assertTrue(state.hasRefusals)
        assertEquals(PickStage.DECK, state.stage)
    }

    /** A hand is dealt while there are still cards to look at, and it is not the same hand. */
    @Test
    fun `the deck never stops for the next hand, and deals no card twice`() = onTheTable {
        val seen = buildList {
            repeat(DECK) {
                add(ids.first())
                say(yes = false)
            }
        }

        assertEquals((1L..12L).toList(), seen)
        assertTrue(state.cards.isEmpty())
        assertFalse(state.isLoading)
    }

    @Test
    fun `three yeses are a choice, and undo is the way back from it`() = onTheTable {
        repeat(PICKS_WANTED) { say(yes = true) }
        assertEquals(PickStage.THREE, state.stage)

        viewModel.undo()
        settle()

        assertEquals(PickStage.DECK, state.stage)
        assertEquals(3L, ids.first())
        assertEquals(listOf(1L, 2L), state.picks.map { it.channel.id })
    }

    /** The second press of a double press lands on a card that has gone. */
    @Test
    fun `a card that is not on top cannot be answered`() = onTheTable {
        val first = state.cards.first()
        viewModel.answer(first, isWanted = true)
        settle()
        viewModel.answer(first, isWanted = true)
        settle()

        assertEquals(1, answers.value.size)
    }

    @Test
    fun `a card taken back is on top, whatever the deck is now drawn from`() = onTheTable {
        say(yes = false)
        viewModel.drawFrom(PickFrom.OneGenre("Comedy"))
        settle()
        assertEquals(20L, ids.first())

        viewModel.undo()
        settle()

        assertEquals(listOf(1L, 20L, 21L, 22L), ids)
    }

    @Test
    fun `changing what it is drawn from keeps the yeses, and the other tile starts a new deck`() = onTheTable {
        say(yes = true)
        viewModel.drawFrom(PickFrom.OneGenre("Comedy"))
        settle()
        assertEquals(listOf(1L), state.picks.map { it.channel.id })
        assertEquals(PickFrom.OneGenre("Comedy"), state.from)

        viewModel.open(MediaKind.SERIES, visit = 2L)
        settle()
        assertEquals(PickFrom.Quiblo, state.from)
        assertEquals(40L, ids.first())
    }

    @Test
    fun `tonight is one title until the viewer goes on looking`() = onTheTable {
        viewModel.choose(state.cards[0])
        settle()
        assertEquals(PickStage.TONIGHT, state.stage)
        assertEquals(1L, state.tonight?.channel?.id)

        viewModel.keepLooking()
        settle()
        assertEquals(PickStage.DECK, state.stage)
        assertEquals(1L, ids.first())
    }

    /** Coming back from the player composes the screen again, and that is not somebody asking for a new deck. */
    @Test
    fun `the same visit is left as it was, and a new one restores cached deck without re-dealing`() = onTheTable {
        viewModel.choose(state.cards[0])
        settle()

        viewModel.open(MediaKind.VOD, visit = 1L)
        settle()
        assertEquals(PickStage.TONIGHT, state.stage)

        viewModel.open(MediaKind.VOD, visit = 2L)
        settle()
        assertEquals(PickStage.DECK, state.stage)
        assertEquals(1L, ids.first())
    }

    @Test
    fun `an empty deck can show what was turned down again, and keeps what was wanted`() = onTheTable {
        viewModel.drawFrom(PickFrom.OneGenre("Comedy"))
        settle()
        say(yes = true)
        say(yes = false)
        say(yes = false)
        assertTrue(state.cards.isEmpty() && state.hasRefusals)

        viewModel.showAgain()
        settle()

        assertEquals(listOf(21L, 22L), ids)
        assertEquals(listOf(20L), state.picks.map { it.channel.id })
        assertFalse(state.hasRefusals)
    }

    @Test
    fun `starting over forgets all of it`() = onTheTable {
        repeat(PICKS_WANTED) { say(yes = true) }

        viewModel.startOver()
        settle()

        assertEquals(PickStage.DECK, state.stage)
        assertEquals(1L, ids.first())
        assertFalse(state.canUndo)
    }

    /** Marked as seen on its own page, while the deck it came from waited behind. */
    @Test
    fun `what is settled elsewhere leaves the deck and the three`() = onTheTable {
        say(yes = true)
        settled.value = SettledTitles(listOf(card(1L).key, card(2L).key))
        settle()

        assertEquals(3L, ids.first())
        assertTrue(state.picks.isEmpty())
    }

    @Test
    fun `with no playlist there is nothing to wait for`() = onTheTable(opens = null) {
        sources.value = emptyList()
        viewModel.open(MediaKind.VOD)
        settle()

        assertFalse(state.hasSource)
        assertFalse(state.isLoading)
    }

    @Test
    fun `the genre in use joins the top three in the row`() {
        val state = PickUiState(genres = listOf("Drama", "Crime", "Comedy", "Horror"))

        assertEquals(
            listOf(
                PickFrom.Quiblo,
                PickFrom.Anything,
                PickFrom.OneGenre("Drama"),
                PickFrom.OneGenre("Crime"),
                PickFrom.OneGenre("Comedy"),
            ),
            state.shortcuts,
        )
        assertEquals(
            PickFrom.OneGenre("Horror"),
            state.copy(from = PickFrom.OneGenre("Horror")).shortcuts.last(),
        )
        assertEquals(5, state.copy(from = PickFrom.OneGenre("Crime")).shortcuts.size)
    }

    private class Table(val viewModel: PickViewModel, private val scope: TestScope) {
        val state: PickUiState get() = viewModel.uiState.value
        val ids: List<Long> get() = state.cards.map { it.channel.id }

        fun settle() = scope.advanceUntilIdle()

        fun say(yes: Boolean) {
            viewModel.answer(state.cards.first(), yes)
            settle()
        }
    }

    private fun onTheTable(opens: MediaKind? = MediaKind.VOD, test: Table.() -> Unit) = runTest(dispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        opens?.let { viewModel.open(it, visit = 1L) }
        advanceUntilIdle()
        Table(viewModel, this).test()
    }

    private fun viewModel(): PickViewModel {
        val sourceRepository: SourceRepository = mockk { every { observeSources() } returns sources }
        val recommendations: RecommendationRepository = mockk {
            every { observeDismissed() } returns settled
        }
        val profiles: ProfileRepository = mockk {
            every { activeProfile } returns MutableStateFlow(Profile(id = 1L, name = "Alex"))
        }
        val metadata: TitleMetadataRepository = mockk(relaxed = true)
        return PickViewModel(
            sourceRepository = sourceRepository,
            picks = picks,
            recommendations = recommendations,
            metadataRepository = metadata,
            channelLogoRepository = mockk(relaxed = true),
            profileRepository = profiles,
        )
    }

    private fun card(id: Long, kind: MediaKind = MediaKind.VOD) = PickCard(
        channel = Channel(
            id = id,
            sourceId = SOURCE.id,
            name = "Title $id",
            streamUrl = "https://example.invalid/$id",
            kind = kind,
        ),
        reason = PickReason.AtRandom,
    )

    private companion object {
        /** Smaller than the real one, so that a deck takes several. */
        const val HAND = 5
        const val DECK = 12

        val SOURCE = Source(
            id = 3L,
            name = "Test",
            kind = SourceKind.M3U,
            url = "http://host.invalid/p.m3u",
            createdAtEpochMillis = 0L,
        )
    }
}
