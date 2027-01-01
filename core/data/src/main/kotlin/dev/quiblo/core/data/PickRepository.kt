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

import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.common.toMask
import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.database.dao.escapeForLike
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** A deck kept in memory for this evening so returning to Pick for me does not reload it. */
data class CachedPickDeck(val cards: List<PickCard>, val isOver: Boolean)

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
 * **On the device and nowhere else, and not for long.** The answers and dealt decks are held in memory for one
 * evening. They are about tonight, and a film somebody was too tired for on Monday belongs back in the deck on
 * Friday.
 */
@Suppress("LongParameterList")
class PickRepository(
    private val channelDao: ChannelDao,
    private val channels: ChannelRepository,
    private val recommendations: RecommendationRepository,
    private val popularTitles: PopularTitlesRepository,
    private val profiles: ProfileRepository,
    private val titleMetadataDao: TitleMetadataDao? = null,
    private val hiddenScripts: Flow<Set<TitleScript>> = flowOf(emptySet()),
    private val matchDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** One viewer, one playlist, films or series: what the answers are about. */
    private data class Table(val profileId: Long, val sourceId: Long, val kind: MediaKind)

    private data class DeckKey(val profileId: Long, val sourceId: Long, val kind: MediaKind, val from: PickFrom)

    private data class DeckEntry(val deck: CachedPickDeck, val atEpochMillis: Long)

    private val answers = MutableStateFlow<Map<Table, List<PickAnswer>>>(emptyMap())
    private val decks = ConcurrentHashMap<DeckKey, DeckEntry>()

    /**
     * Movie or series genres available for [kind], ordered by frequency.
     *
     * Prefers TMDB metadata genres normalized to standard genre names (e.g. Action, Comedy, Horror, Sci-Fi). When
     * metadata has not been scanned yet or covers few genres, falls back to detecting standard genre names inside
     * visible provider category titles — never returning raw IPTV provider prefixes.
     */
    suspend fun availableGenres(sourceId: Long, kind: MediaKind): List<String> {
        val rawMetadata = titleMetadataDao?.genresForKind(kind.name).orEmpty()
        val groupTitles = if (rawMetadata.size < MIN_METADATA_FOR_GENRES) {
            channelDao.distinctGroupTitlesForKind(sourceId, kind.name, profiles.activeProfileId)
        } else {
            emptyList()
        }
        return withContext(matchDispatcher) {
            val counts = linkedMapOf<String, Int>()
            rawMetadata.forEach { blob ->
                blob.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .flatMap { normalizeMetadataGenre(it).asSequence() }
                    .forEach { genre -> counts[genre] = (counts[genre] ?: 0) + 1 }
            }
            val detected = linkedSetOf<String>()
            groupTitles.forEach { group ->
                STANDARD_GENRES.forEach { genre ->
                    if (genre !in counts && matchesGenreKeyword(group, genre)) detected += genre
                }
            }
            counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key } + detected.sorted()
        }
    }

    /** Returns the cached evening deck for `(sourceId, kind, from)` if still fresh, or null. */
    fun cachedDeck(sourceId: Long, kind: MediaKind, from: PickFrom): CachedPickDeck? {
        val key = DeckKey(profiles.activeProfileId, sourceId, kind, from)
        val entry = decks[key] ?: return null
        return if (now() - entry.atEpochMillis < EVENING_MILLIS) {
            entry.deck
        } else {
            decks.remove(key)
            null
        }
    }

    /** Remembers the current deck in memory so returning to Pick for me skips re-dealing. */
    fun rememberDeck(sourceId: Long, kind: MediaKind, from: PickFrom, cards: List<PickCard>, isOver: Boolean) {
        val key = DeckKey(profiles.activeProfileId, sourceId, kind, from)
        decks[key] = DeckEntry(CachedPickDeck(cards, isOver), now())
    }

    /**
     * The next cards, up to [HAND_SIZE] of them, or none when there are no more.
     *
     * Uses bounded SQL sampling for random and genre decks and randomized taste-weighted scoring for Quiblo's
     * own deck so dealing completes in milliseconds even on 60,000+ item playlists.
     *
     * @param except what has been dealt already, and what has been answered.
     */
    suspend fun deal(sourceId: Long, kind: MediaKind, from: PickFrom, except: List<TitleKey>): List<PickCard> {
        val settled = recommendations.settled(sourceId)
        val dealt = SettledTitles(except)
        val hidden = hiddenScripts.first()
        return when (from) {
            PickFrom.Quiblo -> suggested(sourceId, kind, settled, dealt, hidden, except)
            PickFrom.Anything -> sampleRandomHand(sourceId, kind, settled, dealt, hidden) { PickReason.AtRandom }
            is PickFrom.OneGenre -> sampleGenreHand(sourceId, kind, from.genre, settled, dealt, hidden)
        }
    }

    private suspend fun sampleRandomHand(
        sourceId: Long,
        kind: MediaKind,
        settled: SettledTitles,
        dealt: SettledTitles,
        hidden: Set<TitleScript>,
        limit: Int = HAND_SIZE,
        excludeIds: Set<Long> = emptySet(),
        reason: (Channel) -> PickReason,
    ): List<PickCard> {
        val hand = Hand(settled, dealt, limit)
        val profileId = profiles.activeProfileId
        val hiddenMask = hidden.toMask()
        var round = 0
        var hasMore = true
        while (round < MAX_SAMPLE_ROUNDS && !hand.isFull && hasMore) {
            val sampled = channelDao.sampleRandom(
                profileId = profileId,
                sourceId = sourceId,
                kind = kind.name,
                hiddenMask = hiddenMask,
                unknownMask = SCRIPT_MASK_UNKNOWN,
                limit = SAMPLE_SIZE,
            )
            sampled.toPlayableChannels(hidden)
                .filterNot { it.id in excludeIds }
                .forEach { hand.add(it, reason) }
            hasMore = sampled.size >= SAMPLE_SIZE
            round++
        }
        return hand.cards
    }

    private suspend fun sampleGenreHand(
        sourceId: Long,
        kind: MediaKind,
        genre: String,
        settled: SettledTitles,
        dealt: SettledTitles,
        hidden: Set<TitleScript>,
    ): List<PickCard> {
        val hand = Hand(settled, dealt, HAND_SIZE)
        val profileId = profiles.activeProfileId
        val hiddenMask = hidden.toMask()
        val (primary, alt) = genreMetadataAliases(genre)
        val byMetadata = channelDao.sampleRandomByGenre(
            profileId = profileId,
            sourceId = sourceId,
            kind = kind.name,
            genre = primary,
            altGenre = alt,
            hiddenMask = hiddenMask,
            unknownMask = SCRIPT_MASK_UNKNOWN,
            limit = SAMPLE_SIZE,
        )
        byMetadata.toPlayableChannels(hidden).forEach { hand.add(it) { PickReason.FromGenre(genre) } }
        if (!hand.isFull) {
            for (keyword in genreSearchKeywords(genre)) {
                if (hand.isFull) break
                val byGroup = channelDao.sampleRandomByGroupKeyword(
                    profileId = profileId,
                    sourceId = sourceId,
                    kind = kind.name,
                    keyword = escapeForLike(keyword),
                    hiddenMask = hiddenMask,
                    unknownMask = SCRIPT_MASK_UNKNOWN,
                    limit = SAMPLE_SIZE,
                )
                byGroup.toPlayableChannels(hidden)
                    .filter { matchesGenreKeyword(it.groupTitle, genre) }
                    .forEach { hand.add(it) { PickReason.FromGenre(genre) } }
            }
        }
        return hand.cards
    }

    /**
     * Quiblo's own deck: mostly what this viewer may like (randomized across top taste matches so each session
     * brings fresh titles), interleaved with what people are watching and an occasional wildcard.
     */
    @Suppress("LongMethod")
    private suspend fun suggested(
        sourceId: Long,
        kind: MediaKind,
        settled: SettledTitles,
        dealt: SettledTitles,
        hidden: Set<TitleScript>,
        except: List<TitleKey>,
    ): List<PickCard> {
        val liked = recommendations.suggestions(
            sourceId = sourceId,
            limit = QUIBLO_SUGGESTION_LIMIT,
            kind = kind,
            perSeed = PER_SEED,
            except = except,
            random = random,
        ).associate { it.channelId to PickReason.BecauseOf(it.becauseOf) }

        val popularCandidates = popularTitles.popular(sourceId)
            .filter { it.kind == kind }
            .mapNotNull { it.channelId }
            .filter { it !in liked }
        val visiblePopular = if (popularCandidates.isEmpty()) {
            emptySet()
        } else {
            channelDao.visibleIds(profiles.activeProfileId, popularCandidates).toSet()
        }
        val popularIds = popularCandidates.filter { it in visiblePopular }

        val byId = (liked.keys + popularIds).chunked(READ_SIZE)
            .fold(emptyMap<Long, Channel>()) { read, ids -> read + channels.byId(ids) }

        val validLiked = liked.entries.mapNotNull { (id, reason) ->
            byId[id]?.takeIf { !isExcluded(it, settled, dealt) }?.let { it to reason }
        }
        val validPopular = popularIds.mapNotNull { id ->
            byId[id]?.takeIf { !isExcluded(it, settled, dealt) }?.let { it to PickReason.PopularNow }
        }
        if (validLiked.isEmpty() && validPopular.isEmpty()) {
            return sampleRandomHand(sourceId, kind, settled, dealt, hidden) { PickReason.AtRandom }
        }

        val others = sampleRandomHand(
            sourceId = sourceId,
            kind = kind,
            settled = settled,
            dealt = dealt,
            hidden = hidden,
            limit = OTHER_SAMPLE_SIZE,
            excludeIds = liked.keys + popularIds.toSet(),
        ) { PickReason.SomethingDifferent }.map { it.channel to it.reason }

        val piles = mapOf(
            Pile.LIKED to validLiked.iterator(),
            Pile.POPULAR to validPopular.iterator(),
            Pile.OTHER to others.iterator(),
        )
        val hand = Hand(settled, dealt, HAND_SIZE)
        while (!hand.isFull && (piles.getValue(Pile.LIKED).hasNext() || piles.getValue(Pile.POPULAR).hasNext())) {
            ORDER.mapNotNull { piles.getValue(it).nextOrNull() }
                .forEach { (channel, reason) -> hand.add(channel) { reason } }
        }
        return hand.cards
    }

    private fun isExcluded(channel: Channel, settled: SettledTitles, dealt: SettledTitles): Boolean {
        val key = titleKeyOf(channel.kind, channel.name)
        return key in settled || key in dealt
    }

    private fun List<ChannelWithFavorite>.toPlayableChannels(hidden: Set<TitleScript>): List<Channel> =
        hidingUncomputedScripts(hidden, { it.channel.scriptMask }, { it.channel.name })
            .map { it.channel.toDomain(isFavorite = it.isFavorite) }

    private fun <T> Iterator<T>.nextOrNull(): T? = if (hasNext()) next() else null

    private suspend fun ChannelRepository.byId(ids: List<Long>): Map<Long, Channel> =
        channelsByIds(ids).associateBy { it.id }

    /** What has been dealt of this hand. One card a title, whatever number of copies the provider lists. */
    private class Hand(
        private val settled: SettledTitles,
        private val previouslyDealt: SettledTitles,
        private val limit: Int,
    ) {
        private val dealt = mutableListOf<TitleKey>()
        val cards = mutableListOf<PickCard>()

        val isFull: Boolean get() = cards.size >= limit

        fun add(channel: Channel?, reason: (Channel) -> PickReason) {
            if (channel == null || isFull) return
            val key = titleKeyOf(channel.kind, channel.name)
            if (key in settled || key in previouslyDealt || dealt.any { it.mayBe(key) }) return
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

    /** Lets everything turned down tonight back into the deck and clears cached decks so a fresh hand is dealt. */
    fun forgetRefusals(sourceId: Long, kind: MediaKind) {
        clearDecksFor(sourceId, kind)
        change(sourceId, kind) { said -> said.filter { it.isWanted } }
    }

    fun startOver(sourceId: Long, kind: MediaKind) {
        clearDecksFor(sourceId, kind)
        change(sourceId, kind) { emptyList() }
    }

    private fun clearDecksFor(sourceId: Long, kind: MediaKind) {
        val profileId = profiles.activeProfileId
        decks.keys.removeIf { it.profileId == profileId && it.sourceId == sourceId && it.kind == kind }
    }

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

        /** How many rows SQL samples at once so duplicates and settled titles still yield a full hand. */
        const val SAMPLE_SIZE = 120

        /** Upper bound on random SQL sampling passes when many titles are already settled. */
        const val MAX_SAMPLE_ROUNDS = 3

        /** How many catalogue rows are read at once by id. */
        const val READ_SIZE = 90

        /** Wildcard sample size for Quiblo's "Something different" slots. */
        const val OTHER_SAMPLE_SIZE = 24

        /** Enough taste-matched suggestions to fill a hand and keep variety high. */
        const val QUIBLO_SUGGESTION_LIMIT = 40

        /** How many cards one watched title may put in a hand. More than in a row: each is looked at alone. */
        const val PER_SEED = 8

        /** Below this many described titles, also inspect group titles for standard genre names. */
        const val MIN_METADATA_FOR_GENRES = 20

        /** As long as an answer and cached deck are about tonight. */
        const val EVENING_MILLIS = 12L * 60 * 60 * 1000

        /** Two of every three are what they may like. */
        val ORDER = listOf(Pile.LIKED, Pile.LIKED, Pile.POPULAR, Pile.LIKED, Pile.LIKED, Pile.OTHER)

        val STANDARD_GENRES = listOf(
            "Action",
            "Adventure",
            "Animation",
            "Anime",
            "Comedy",
            "Crime",
            "Documentary",
            "Drama",
            "Family",
            "Fantasy",
            "History",
            "Horror",
            "Kids",
            "Music",
            "Mystery",
            "Romance",
            "Sci-Fi",
            "Thriller",
            "War",
            "Western",
        )

        val GENRE_KEYWORDS: Map<String, List<String>> = mapOf(
            "Comedy" to listOf("Comedy", "Comedies"),
            "Documentary" to listOf("Documentary", "Documentaries"),
            "Kids" to listOf("Kids", "Children"),
            "Music" to listOf("Music", "Musical", "Musicals"),
            "Sci-Fi" to listOf("Sci-Fi", "Sci Fi", "Scifi", "Science Fiction"),
            "Thriller" to listOf("Thriller", "Thrillers"),
        )

        val GENRE_REGEXES: Map<String, Regex> = STANDARD_GENRES.associateWith { genre ->
            val pattern = genreSearchKeywords(genre).joinToString("|") { Regex.escape(it) }
            Regex("(?i)(?:^|[^\\p{L}\\p{N}])(?:$pattern)(?:$|[^\\p{L}\\p{N}])")
        }

        fun normalizeMetadataGenre(raw: String): List<String> = when (raw) {
            "Science Fiction" -> listOf("Sci-Fi")
            "Action & Adventure" -> listOf("Action", "Adventure")
            "Sci-Fi & Fantasy" -> listOf("Sci-Fi", "Fantasy")
            "War & Politics" -> listOf("War")
            "TV Movie" -> emptyList()
            else -> listOf(raw)
        }

        fun genreMetadataAliases(genre: String): Pair<String, String> = when (genre) {
            "Sci-Fi" -> "Science Fiction" to "Sci-Fi & Fantasy"
            "Action" -> "Action" to "Action & Adventure"
            "Adventure" -> "Adventure" to "Action & Adventure"
            "Fantasy" -> "Fantasy" to "Sci-Fi & Fantasy"
            "War" -> "War" to "War & Politics"
            else -> genre to ""
        }

        fun genreSearchKeywords(genre: String): List<String> = GENRE_KEYWORDS[genre] ?: listOf(genre)

        fun matchesGenreKeyword(groupTitle: String, genre: String): Boolean {
            if (groupTitle.isBlank()) return false
            val regex = GENRE_REGEXES[genre] ?: Regex(
                "(?i)(?:^|[^\\p{L}\\p{N}])${Regex.escape(genre)}(?:$|[^\\p{L}\\p{N}])",
            )
            return regex.containsMatchIn(groupTitle)
        }
    }
}
