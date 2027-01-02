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
import dev.quiblo.core.model.FeedRowId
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
    private val catalogue: CatalogueInMemory,
    private val feedRows: FeedRowCacheRepository,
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
        // Nothing to come back to. A deck asked for while the playlist was still arriving had no cards in it, and
        // remembering that was saying so for the rest of the evening.
        if (cards.isEmpty()) return
        val key = DeckKey(profiles.activeProfileId, sourceId, kind, from)
        decks[key] = DeckEntry(CachedPickDeck(cards, isOver), now())
    }

    /**
     * The next cards, up to [HAND_SIZE] of them, or none when there are no more.
     *
     * Out of [CatalogueInMemory], which is why it takes no time. When that is still being read a short hand is
     * dealt without it, for somebody to look at meanwhile: what Home last suggested, what is popular, and a
     * sample of the rest. The hand after that one is the real thing.
     *
     * @param except what has been dealt already, and what has been answered.
     */
    suspend fun deal(sourceId: Long, kind: MediaKind, from: PickFrom, except: List<TitleKey>): List<PickCard> {
        val settled = recommendations.settled(sourceId)
        val dealt = SettledTitles(except)
        val hidden = hiddenScripts.first()
        val pool = catalogue.poolIfHeld(sourceId)
        val deal = Deal(sourceId, kind, settled, dealt, hidden)
        return when {
            from is PickFrom.Quiblo -> suggested(deal, pool, except)
            from is PickFrom.OneGenre && pool != null -> deal.drawn(pool, from.genre)
            from is PickFrom.OneGenre -> sampleGenreHand(sourceId, kind, from.genre, settled, dealt, hidden)
            else -> deal.anything(pool, HAND_SIZE) { PickReason.AtRandom }
        }
    }

    /** What every hand of one deal has in common. */
    private data class Deal(
        val sourceId: Long,
        val kind: MediaKind,
        val settled: SettledTitles,
        val dealt: SettledTitles,
        val hidden: Set<TitleScript>,
    )

    /** Chance, out of memory or out of the database. */
    private suspend fun Deal.anything(
        pool: CandidatePool?,
        limit: Int,
        excludeIds: Set<Long> = emptySet(),
        reason: (Channel) -> PickReason,
    ): List<PickCard> {
        if (pool == null) return sampleRandomHand(sourceId, kind, settled, dealt, hidden, limit, excludeIds, reason)
        val hand = Hand(settled, dealt, limit)
        fill(hand, pool, reason) { it.channelId !in excludeIds }
        return hand.cards
    }

    /** A genre: what is known to be of it, and then what the provider files under its name. */
    private suspend fun Deal.drawn(pool: CandidatePool, genre: String): List<PickCard> {
        val hand = Hand(settled, dealt, HAND_SIZE)
        fill(hand, pool, { PickReason.FromGenre(genre) }) { title ->
            title.facts.genres.any { genre in normalizeMetadataGenre(it) }
        }
        val shelves = HashMap<String, Boolean>()
        fill(hand, pool, { PickReason.FromGenre(genre) }) { title ->
            title.category?.let { shelf -> shelves.getOrPut(shelf) { matchesGenreKeyword(shelf, genre) } } == true
        }
        return hand.cards
    }

    /** Fills [hand] with whatever [isWanted] lets through, in no order, reading only the rows that go into it. */
    private suspend fun Deal.fill(
        hand: Hand,
        pool: CandidatePool,
        reason: (Channel) -> PickReason,
        isWanted: (CandidateTitle) -> Boolean,
    ) {
        if (hand.isFull) return
        val hiddenMask = hidden.toMask()
        val open = withContext(matchDispatcher) {
            pool.candidates.filter {
                it.kind == kind && isWanted(it) && it.key !in settled && it.key !in dealt &&
                    (it.scriptMask == SCRIPT_MASK_UNKNOWN || (hiddenMask and it.scriptMask) == 0)
            }.shuffled(random)
        }
        for (some in open.asSequence().chunked(READ_SIZE)) {
            if (hand.isFull) break
            val byId = channels.byId(some.map { it.channelId })
            some.forEach { hand.add(byId[it.channelId], reason) }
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
    private suspend fun suggested(deal: Deal, pool: CandidatePool?, except: List<TitleKey>): List<PickCard> {
        val (sourceId, kind) = deal
        val limit = if (pool == null) FIRST_HAND_SIZE else HAND_SIZE
        val liked = if (pool == null) lastSuggested(sourceId, kind) else likedNow(sourceId, kind, except)
        // As it was last heard of: nobody in front of a deck should be waiting for somebody else's server.
        val popular = popularTitles.held(sourceId)
            .filter { it.kind == kind }
            .mapNotNull { it.channelId }
            .filter { it !in liked }
            .associateWith { PickReason.PopularNow }

        // Home's row was kept and the popular one knows nothing of this viewer, so either may name a title in a
        // category they have put away since.
        val named = liked + popular
        val visible = named.keys.toList().ifEmpty { null }
            ?.let { channelDao.visibleIds(profiles.activeProfileId, it).toSet() }.orEmpty()
        val byId = visible.chunked(READ_SIZE)
            .fold(emptyMap<Long, Channel>()) { read, ids -> read + channels.byId(ids) }
        fun open(pile: Map<Long, PickReason>) = pile.entries.mapNotNull { (id, reason) ->
            byId[id]?.takeIf { !isExcluded(it, deal.settled, deal.dealt) }?.let { it to reason }
        }

        val validLiked = open(liked)
        val validPopular = open(popular)
        if (validLiked.isEmpty() && validPopular.isEmpty()) return deal.anything(pool, limit) { PickReason.AtRandom }

        val others = deal.anything(pool, OTHER_SAMPLE_SIZE, named.keys) { PickReason.SomethingDifferent }
            .map { it.channel to it.reason }
        val piles = mapOf(
            Pile.LIKED to validLiked.iterator(),
            Pile.POPULAR to validPopular.iterator(),
            Pile.OTHER to others.iterator(),
        )
        val hand = Hand(deal.settled, deal.dealt, limit)
        while (!hand.isFull && (piles.getValue(Pile.LIKED).hasNext() || piles.getValue(Pile.POPULAR).hasNext())) {
            ORDER.mapNotNull { piles.getValue(it).nextOrNull() }
                .forEach { (channel, reason) -> hand.add(channel) { reason } }
        }
        // Something to look at for as long as the catalogue takes, or the next hand would be asked for at once.
        if (pool == null) others.forEach { (channel, reason) -> hand.add(channel) { reason } }
        return hand.cards
    }

    private suspend fun likedNow(sourceId: Long, kind: MediaKind, except: List<TitleKey>): Map<Long, PickReason> =
        recommendations.suggestions(
            sourceId = sourceId,
            limit = QUIBLO_SUGGESTION_LIMIT,
            kind = kind,
            perSeed = PER_SEED,
            except = except,
            random = random,
            mayWait = false,
        ).associate { it.channelId to PickReason.BecauseOf(it.becauseOf) }

    /** What Home suggested the last time it worked it out, which is kept from one day to the next. */
    private suspend fun lastSuggested(sourceId: Long, kind: MediaKind): Map<Long, PickReason> {
        val because = feedRows.cached(sourceId)[FeedRowId.YOU_MAY_LIKE].orEmpty()
            .filter { it.kind == kind }
            .mapNotNull { row -> row.stableKey?.let { key -> row.becauseOf?.let { key to it } } }
            .toMap()
        if (because.isEmpty()) return emptyMap()
        return channels.channelsByStableKeys(sourceId, because.keys.toList()).shuffled(random)
            .associate { it.id to PickReason.BecauseOf(because.getValue(it.stableKey)) }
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

        /** How many while the catalogue is being read. Few, so that the hand worth waiting for comes soon after. */
        const val FIRST_HAND_SIZE = 12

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
