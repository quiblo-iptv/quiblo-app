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

package dev.quiblo.core.data

import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Pick for me: something to watch, one title at a time (`FEAT-055`).
 *
 * Deals the cards and remembers what was said to them. Which card is on top, and what three yeses lead to, is the
 * screen's.
 *
 * **Nothing that has been answered for is ever dealt**: watched, marked as seen, or turned down for good. Nor
 * anything out of a category or a writing system the viewer has hidden, on the same reasoning as the suggestions
 * row: this is the app proposing something.
 *
 * **On the device and nowhere else, and not for long.** The answers are held in memory for one evening. They are
 * about tonight, and a film somebody was too tired for on Monday belongs back in the deck on Friday.
 */
@Suppress("LongParameterList")
class PickRepository(
    private val channelDao: ChannelDao,
    private val channels: ChannelRepository,
    private val recommendations: RecommendationRepository,
    private val popularTitles: PopularTitlesRepository,
    private val profiles: ProfileRepository,
    /** Sixty thousand titles sieved and shuffled. Not the caller's thread. */
    private val matchDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** One viewer, one playlist, films or series: what the answers are about. */
    private data class Table(val profileId: Long, val sourceId: Long, val kind: MediaKind)

    private val answers = MutableStateFlow<Map<Table, List<PickAnswer>>>(emptyMap())

    /**
     * The next cards, up to [HAND_SIZE] of them, or none when there are no more.
     *
     * A hand and not the whole deck: a category is a few hundred titles and "anything" is all of them, and
     * nobody has ever reached the end of either one swipe at a time.
     *
     * @param except what has been dealt already, and what has been answered.
     */
    suspend fun deal(sourceId: Long, kind: MediaKind, from: PickFrom, except: List<TitleKey>): List<PickCard> {
        val open = openTitles(sourceId, kind, from, except)
        return when (from) {
            PickFrom.Quiblo -> suggested(sourceId, kind, open, except)
            PickFrom.Anything -> draw(open) { PickReason.AtRandom }
            is PickFrom.OneCategory -> draw(open) { PickReason.FromCategory(from.title) }
        }
    }

    /** Everything that may be dealt, by catalogue id, in an order nobody chose. */
    private suspend fun openTitles(
        sourceId: Long,
        kind: MediaKind,
        from: PickFrom,
        except: List<TitleKey>,
    ): Map<Long, TitleKey> {
        val titles = channelDao.titlesForMetadata(
            sourceId = sourceId,
            includeHidden = false,
            profileId = profiles.activeProfileId,
        )
        val settled = recommendations.settled(sourceId)
        return withContext(matchDispatcher) {
            val dealt = SettledTitles(except)
            titles.asSequence()
                .filter { it.kind == kind.name && (from !is PickFrom.OneCategory || it.groupTitle == from.title) }
                .map { it.id to it.key(kind) }
                .filterNot { (_, key) -> key in settled || key in dealt }
                .toList()
                .shuffled(random)
                .toMap(LinkedHashMap())
        }
    }

    /**
     * Cards off the top of the shuffled pile.
     *
     * Read a few at a time until there is a hand, because what becomes of an id is not known until it is read: a
     * title in a hidden writing system comes back as nothing, and on some playlists that is most of them.
     */
    private suspend fun draw(open: Map<Long, TitleKey>, reason: (Channel) -> PickReason): List<PickCard> {
        val hand = Hand(open)
        for (ids in open.keys.chunked(READ_SIZE)) {
            if (hand.isFull) break
            val read = channels.byId(ids)
            ids.forEach { hand.add(read[it], reason) }
        }
        return hand.cards
    }

    /**
     * Quiblo's own deck: mostly what this viewer may like, with two other things let in.
     *
     * What people are watching, because it is the one recommendation that does not come from them. And a title
     * that has nothing to do with either, said to be so, because a deck of nothing but more of the same is the
     * suggestions row again and they have already seen that.
     *
     * Somebody this app has learnt nothing about yet gets what is popular, and after that, or without it, the
     * whole catalogue shuffled. Each card says which of these it is, so none of it is passed off as another.
     */
    private suspend fun suggested(
        sourceId: Long,
        kind: MediaKind,
        open: Map<Long, TitleKey>,
        except: List<TitleKey>,
    ): List<PickCard> {
        val liked = recommendations.suggestions(sourceId, kind = kind, perSeed = PER_SEED, except = except)
            .associate { it.channelId to PickReason.BecauseOf(it.becauseOf) }
        val popular = popularTitles.popular(sourceId).filter { it.kind == kind }.mapNotNull { it.channelId }
            .filter { it in open && it !in liked }
        if (liked.isEmpty() && popular.isEmpty()) return draw(open) { PickReason.AtRandom }

        val others = open.keys.asSequence().filter { it !in liked && it !in popular }.take(READ_SIZE).toList()
        val byId = (liked.keys + popular + others).chunked(READ_SIZE)
            .fold(emptyMap<Long, Channel>()) { read, ids -> read + channels.byId(ids) }

        val piles = mapOf(
            Pile.LIKED to liked.entries.iterator(),
            Pile.POPULAR to popular.associateWith { PickReason.PopularNow }.entries.iterator(),
            Pile.OTHER to others.associateWith { PickReason.SomethingDifferent }.entries.iterator(),
        )
        val hand = Hand(open)
        // Ends with the last suggestion and the last popular title. The others are for among them: a run of
        // nothing else is the catalogue shuffled, and the next hand says so.
        while (!hand.isFull && (piles.getValue(Pile.LIKED).hasNext() || piles.getValue(Pile.POPULAR).hasNext())) {
            ORDER.mapNotNull { piles.getValue(it).nextOrNull() }
                .forEach { (id, reason) -> hand.add(byId[id]) { reason } }
        }
        return hand.cards
    }

    private fun <T> Iterator<T>.nextOrNull(): T? = if (hasNext()) next() else null

    private suspend fun ChannelRepository.byId(ids: List<Long>): Map<Long, Channel> =
        channelsByIds(ids).associateBy { it.id }

    /** What has been dealt of this hand. One card a title, whatever number of copies the provider lists. */
    private class Hand(private val open: Map<Long, TitleKey>) {
        private val dealt = mutableListOf<TitleKey>()
        val cards = mutableListOf<PickCard>()

        val isFull: Boolean get() = cards.size >= HAND_SIZE

        fun add(channel: Channel?, reason: (Channel) -> PickReason) {
            if (channel == null || isFull) return
            val key = open[channel.id] ?: titleKeyOf(channel.kind, channel.name)
            if (dealt.any { it.mayBe(key) }) return
            dealt += key
            cards += PickCard(channel, reason(channel))
        }
    }

    private enum class Pile { LIKED, POPULAR, OTHER }

    /** What this viewer has said tonight of one playlist's films, or of its series, in the order they said it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAnswers(sourceId: Long, kind: MediaKind): Flow<List<PickAnswer>> =
        profiles.activeProfile.map { it?.id ?: Profile.NONE_ID }.distinctUntilChanged()
            .flatMapLatest { profileId ->
                answers.map { it[Table(profileId, sourceId, kind)].orEmpty().ofTonight() }.distinctUntilChanged()
            }

    fun answer(card: PickCard, isWanted: Boolean) =
        change(card.channel.sourceId, card.channel.kind) { it + PickAnswer(card, isWanted, now()) }

    /** Takes back the last thing that was said, and gives the card back with it. */
    fun takeBack(sourceId: Long, kind: MediaKind): PickCard? {
        val last = answers.value[tableOf(sourceId, kind)].orEmpty().ofTonight().lastOrNull() ?: return null
        change(sourceId, kind) { it - last }
        return last.card
    }

    /** Lets everything turned down tonight back into the deck. The yeses stay. */
    fun forgetRefusals(sourceId: Long, kind: MediaKind) =
        change(sourceId, kind) { said -> said.filter { it.isWanted } }

    fun startOver(sourceId: Long, kind: MediaKind) = change(sourceId, kind) { emptyList() }

    private fun change(sourceId: Long, kind: MediaKind, how: (List<PickAnswer>) -> List<PickAnswer>) {
        val table = tableOf(sourceId, kind)
        answers.update { it + (table to how(it[table].orEmpty().ofTonight())) }
    }

    private fun tableOf(sourceId: Long, kind: MediaKind) = Table(profiles.activeProfileId, sourceId, kind)

    private fun List<PickAnswer>.ofTonight(): List<PickAnswer> =
        filter { now() - it.atEpochMillis < EVENING_MILLIS }

    private companion object {
        /** How many cards are dealt at once. */
        const val HAND_SIZE = 30

        /** How many catalogue rows are read at once. */
        const val READ_SIZE = 90

        /** How many cards one watched title may put in a hand. More than in a row: each is looked at alone. */
        const val PER_SEED = 8

        /** As long as an answer is about tonight. */
        const val EVENING_MILLIS = 12L * 60 * 60 * 1000

        /** Two of every three are what they may like. */
        val ORDER = listOf(Pile.LIKED, Pile.LIKED, Pile.POPULAR, Pile.LIKED, Pile.LIKED, Pile.OTHER)
    }
}
