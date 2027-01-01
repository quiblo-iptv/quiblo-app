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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.PickAnswer
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.RecommendationRepository
import dev.quiblo.core.data.SettledTitles
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.TitleMetadata
import dev.quiblo.core.model.active
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How many yeses make a choice. */
const val PICKS_WANTED = 3

/** What Pick for me is showing. */
enum class PickStage {
    /** Cards, one at a time. */
    DECK,

    /** Three yeses, and one of them to choose. */
    THREE,

    /** One title, chosen. */
    TONIGHT,
}

/** What Pick for me draws (`FEAT-055`). */
data class PickUiState(
    val kind: MediaKind = MediaKind.VOD,
    val from: PickFrom = PickFrom.Quiblo,
    /** True while there is nothing on the table because the cards are still being dealt. */
    val isLoading: Boolean = true,
    val hasSource: Boolean = false,
    /** Available movie or series genres for [kind], ordered by frequency. */
    val genres: List<String> = emptyList(),
    /** What is still to be answered, top card first. */
    val cards: List<PickCard> = emptyList(),
    /** What was said yes to, in the order it was said. Never more than [PICKS_WANTED]. */
    val picks: List<PickCard> = emptyList(),
    /** Whether anything was turned down tonight, which is what "show them again" would show. */
    val hasRefusals: Boolean = false,
    /** The one chosen, once one is. */
    val tonight: PickCard? = null,
    /** What is known of the cards looked at so far, by channel identity. */
    val facts: Map<String, TitleMetadata> = emptyMap(),
    /** See [BrowseUiState.posters]. */
    val posters: Map<String, String> = emptyMap(),
) {
    val stage: PickStage
        get() = when {
            tonight != null -> PickStage.TONIGHT
            picks.size >= PICKS_WANTED -> PickStage.THREE
            else -> PickStage.DECK
        }

    val canUndo: Boolean get() = picks.isNotEmpty() || hasRefusals

    /**
     * What the deck can be drawn from without opening the full genre list: Quiblo, chance, and the top
     * genres available for this kind.
     *
     * The chosen genre joins them when selected from the full list so the active deck is always shown.
     */
    val shortcuts: List<PickFrom>
        get() = (
            listOf(PickFrom.Quiblo, PickFrom.Anything) +
                genres.take(GENRE_SHORTCUTS).map(PickFrom::OneGenre) + from
            ).distinct()

    /** The cover of a card: the provider's own first, as everywhere. */
    fun posterOf(card: PickCard): String? =
        card.channel.logoUrl?.takeIf { it.isNotBlank() } ?: posters[card.channel.stableKey]

    fun factsOf(card: PickCard): TitleMetadata? = facts[card.channel.stableKey]

    private companion object {
        const val GENRE_SHORTCUTS = 3
    }
}

/**
 * One title at a time, yes or not now, until there are three to choose between (`FEAT-055`).
 *
 * Shared by the phone, which swipes, and the television, which presses left and right. What is said and what has
 * been dealt are kept by [PickRepository] and not here, so leaving and coming back restores the deck instantly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList") // What a card says, and a collaborator for each part of it.
class PickViewModel(
    sourceRepository: SourceRepository,
    private val picks: PickRepository,
    private val recommendations: RecommendationRepository,
    private val metadataRepository: TitleMetadataRepository,
    channelLogoRepository: ChannelLogoRepository,
    profileRepository: ProfileRepository,
) : ViewModel() {

    private val artwork = TitleArtwork(viewModelScope, metadataRepository, channelLogoRepository)

    /** What was asked for. [shuffles] is not part of the question: a new number is the same one, dealt again. */
    private data class Game(
        val kind: MediaKind,
        val from: PickFrom = PickFrom.Quiblo,
        val shuffles: Int = 0,
    )

    /** Null until somebody has said films or series, so that the other one is not dealt and thrown away. */
    private val game = MutableStateFlow<Game?>(null)
    private val tonight = MutableStateFlow<PickCard?>(null)
    private val facts = MutableStateFlow<Map<String, TitleMetadata>>(emptyMap())
    private var visit: Long? = null

    private val sourceId: StateFlow<Asked> = sourceRepository.observeSources()
        .map { sources -> Asked(sources.active()?.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), Asked.NotYet)

    /** Wrapped, so that not having asked is not the same as there being no playlist. */
    private data class Asked(val id: Long?, val isAnswered: Boolean = true) {
        companion object {
            val NotYet = Asked(id = null, isAnswered = false)
        }
    }

    val uiState: StateFlow<PickUiState> = combine(
        sourceId,
        profileRepository.activeProfile.map { it?.id ?: Profile.NONE_ID }.distinctUntilChanged(),
        game.filterNotNull(),
        ::Triple,
    ).flatMapLatest { (source, _, game) ->
        val blank = PickUiState(kind = game.kind, from = game.from)
        when {
            !source.isAnswered -> flowOf(blank)
            source.id == null -> flowOf(blank.copy(isLoading = false))
            else -> play(source.id, game, blank.copy(hasSource = true))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), PickUiState())

    /** What has been dealt so far, and whether there was nothing more to deal. */
    private data class Pile(val cards: List<PickCard> = emptyList(), val isOver: Boolean = false)

    private data class Table(val pile: Pile, val answers: List<PickAnswer>, val dismissed: SettledTitles) {

        /** Less whatever was marked as seen or turned down for good since it was dealt. */
        val left: List<PickCard>
            get() = answers.map { it.card.key }.let { answered ->
                pile.cards.filterNot { it.key in answered || it.key in dismissed }
            }

        val wanted: List<PickCard>
            get() = answers.filter { it.isWanted && it.card.key !in dismissed }.map { it.card }.take(PICKS_WANTED)
    }

    private val pile = MutableStateFlow(Pile())

    private fun play(sourceId: Long, game: Game, blank: PickUiState): Flow<PickUiState> = channelFlow {
        val cached = picks.cachedDeck(sourceId, game.kind, game.from)
        pile.value = cached?.let { Pile(cards = it.cards, isOver = it.isOver) } ?: Pile()
        val table = combine(
            pile,
            picks.observeAnswers(sourceId, game.kind),
            recommendations.observeDismissed(),
            ::Table,
        )
        val genres = flow {
            emit(emptyList())
            emit(picks.availableGenres(sourceId, game.kind))
        }
        launch { table.collect { keepDealt(sourceId, game, it) } }
        launch { lookUp(table) }
        combine(
            table,
            genres,
            combine(facts, artwork.posters, ::Pair),
            tonight,
        ) { now, availableGenres, (known, posters), chosen ->
            val left = now.left
            blank.copy(
                isLoading = left.isEmpty() && !now.pile.isOver,
                genres = availableGenres,
                cards = left,
                picks = now.wanted,
                hasRefusals = now.answers.any { !it.isWanted },
                tonight = chosen,
                facts = known,
                posters = posters,
            )
        }.collect { send(it) }
    }

    /** Deals another hand before this one runs out, until there is nothing left to deal. */
    private suspend fun keepDealt(sourceId: Long, game: Game, table: Table) {
        // The pile as it is now and not as it was when this was sent: one deal answers every answer given while
        // it was being dealt.
        val held = pile.value
        if (held.isOver || table.copy(pile = held).left.size >= CARDS_IN_HAND) return
        // Before the first deal and not only at the start of the class: what is popular cannot be asked for
        // without the key, and a deck that lost that race would be dealt without it. See `extraRowsFor`.
        metadataRepository.load()
        val more = picks.deal(
            sourceId = sourceId,
            kind = game.kind,
            from = game.from,
            except = held.cards.map { it.key } + table.answers.map { it.card.key },
        )
        val updated = held.copy(cards = held.cards + more, isOver = more.isEmpty())
        pile.value = updated
        picks.rememberDeck(sourceId, game.kind, game.from, updated.cards, updated.isOver)
    }

    /** The covers of the cards coming up, and the year, the genres and the plot of the one being looked at. */
    private suspend fun lookUp(table: Flow<Table>) {
        combine(table, tonight) { now, chosen -> chosen to now.left }
            .map { (chosen, left) -> (chosen ?: left.firstOrNull()) to left.take(CARDS_IN_SIGHT) }
            .distinctUntilChangedBy { (shown, next) -> shown?.channel?.id to next.map { it.channel.id } }
            .map { (shown, next) ->
                next.forEach { artwork.onVisible(it.channel) }
                shown
            }
            .filterNotNull()
            .distinctUntilChangedBy { it.channel.id }
            .collectLatest { card ->
                artwork.onVisible(card.channel)
                artwork.preview(card.channel).filterNotNull().collect { known ->
                    facts.update { it + (card.channel.stableKey to known) }
                }
            }
    }

    /**
     * Somebody has come in, asking for a film or for a series.
     *
     * @param visit a number that is new each time they do. The same one again is a screen that was only out of
     *   sight, while the thing it chose was playing, and it is left exactly as it was.
     */
    fun open(kind: MediaKind, visit: Long = 0L) {
        if (visit == this.visit) return
        this.visit = visit
        show(kind)
    }

    /** The other kind, from the beginning: a genre of films is reset when switching kinds. */
    fun show(kind: MediaKind) {
        tonight.value = null
        game.value = Game(kind = kind)
    }

    fun drawFrom(from: PickFrom) = game.update { if (it?.from == from) it else it?.copy(from = from) }

    /** One swipe. Ignored for a card that is no longer on top, which is the second half of a double press. */
    fun answer(card: PickCard, isWanted: Boolean) {
        val shown = uiState.value
        if (shown.stage != PickStage.DECK || shown.cards.firstOrNull()?.channel?.id != card.channel.id) return
        picks.answer(card, isWanted)
    }

    /**
     * The last answer, taken back, and the card on top again whatever it was drawn from.
     *
     * From three yeses this is the third of them, which makes it the way back to the deck.
     */
    fun undo() {
        val (source, current) = playingGame() ?: return
        val taken = picks.takeBack(source, current.kind) ?: return
        val updated = pile.value.let { held ->
            held.copy(cards = listOf(taken) + held.cards.filterNot { it.key == taken.key })
        }
        pile.value = updated
        picks.rememberDeck(source, current.kind, current.from, updated.cards, updated.isOver)
    }

    /** This one, tonight: off the top of the deck, out of the three, or the last word. */
    fun choose(card: PickCard) {
        tonight.value = card
    }

    fun keepLooking() {
        tonight.value = null
    }

    /** Everything turned down tonight, again. What was wanted still is. */
    fun showAgain() = again(picks::forgetRefusals)

    fun startOver() = again(picks::startOver)

    private fun again(forget: (Long, MediaKind) -> Unit) {
        val (source, current) = playingGame() ?: return
        forget(source, current.kind)
        tonight.value = null
        game.update { it?.copy(shuffles = it.shuffles + 1) }
    }

    /** Whose cards are on the table, and which game, once both are known. */
    private fun playingGame(): Pair<Long, Game>? = sourceId.value.id?.let { id -> game.value?.let { id to it } }

    private companion object {
        /** As long as the catalogue's own. See `BrowseViewModel`. */
        const val STOP_TIMEOUT_MILLIS = 5L * 60 * 1000

        /** Another hand is dealt when fewer than this are left: a large catalogue takes a moment to read. */
        const val CARDS_IN_HAND = 8

        /** The card, the two seen behind it, and the one that will be. */
        const val CARDS_IN_SIGHT = 4
    }
}
