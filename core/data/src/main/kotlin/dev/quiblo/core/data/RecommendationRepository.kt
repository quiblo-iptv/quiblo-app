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
import dev.quiblo.core.database.dao.ChannelTitle
import dev.quiblo.core.database.dao.FavoriteDao
import dev.quiblo.core.database.dao.TitleFactRow
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Opinion
import dev.quiblo.core.model.WatchOrigin
import dev.quiblo.source.tmdb.NO_YEAR
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

/**
 * The "You May Like" row: what to suggest, and why.
 *
 * Everything difficult about this feature is in [Recommender], which is pure arithmetic and tested
 * as such. This class is the plumbing around it — read the history, read the log, read the cache,
 * match the three against the catalogue by cleaned title, hand the result over — and it is written
 * so that the plumbing has no opinions of its own to get wrong.
 *
 * **Per profile.** Watch history already is, and a suggestion row that was not would leak one
 * person's viewing to another, which is the failure profiles exist to prevent (`AC-PROF-02`).
 *
 * **Silent when it knows nothing, and silent for a while after that.** No history, no metadata
 * key, an unscanned catalogue, or a viewer who has simply not watched enough yet: all of them
 * produce an empty list, and the row above draws nothing rather than an empty shelf. The last of
 * those is `025`'s cold start and it is deliberate — see [Recommender].
 */
// Ten collaborators, and each is a different question the scorer needs answered: what was
// played, what was seen, by whom, how often, what they said about it, what the catalogue describes,
// what it holds, what they favourited, which thread to work on, and the clock. A holder around them
// would rename the list rather than shorten it — and would hide which of them a change touches.
@Suppress("LongParameterList")
class RecommendationRepository(
    private val history: WatchHistoryRepository,
    private val watched: WatchedRepository,
    private val profiles: ProfileRepository,
    private val watchEvents: WatchEventRepository,
    private val opinions: TitleOpinionRepository,
    private val titleMetadataDao: TitleMetadataDao,
    private val channelDao: ChannelDao,
    private val favoriteDao: FavoriteDao,
    /** Sixty thousand titles cleaned and matched. Not the caller's thread. */
    private val matchDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /**
     * What this viewer would probably like of one playlist, best first.
     *
     * @param kind only films or only series, or both when null.
     * @param perSeed how many each of their own titles may propose. Four for a row; more for a deck.
     * @param except titles already put in front of them, for a deck that wants the ones after those.
     * @param random when non-null, samples weighted-randomly among strong matches for Pick for me variety.
     */
    @Suppress("LongParameterList")
    suspend fun suggestions(
        sourceId: Long,
        limit: Int = Recommender.DEFAULT_LIMIT,
        kind: MediaKind? = null,
        perSeed: Int = Recommender.PER_SEED,
        except: List<TitleKey> = emptyList(),
        random: Random? = null,
    ): List<Suggestion> {
        val said = whatWasSaid(sourceId)
        // Two ways there is nothing honest to say: this profile has said nothing about anything,
        // or nothing in the catalogue has been described yet. Both draw no row at all. The third —
        // "not enough yet" — is the scorer's own, because it is a judgement rather than an absence.
        val factRows = if (said.isNothing) emptyList() else titleMetadataDao.allFactRows()
        if (factRows.isEmpty()) return emptyList()

        // Hidden categories are left out here, unlike the popular row. A suggestion is the app
        // proposing something unprompted, and proposing out of a shelf the viewer has put away
        // is the app arguing with them. A hidden writing system is the same argument, and it is
        // answered where these ids become rows — `ChannelRepository.channelsByIds`, BUG-031.
        // This viewer's hiding, because these are this viewer's suggestions: a shelf somebody
        // has hidden is a shelf they have said they do not want suggested.
        val titles = if (kind == null) {
            channelDao.titlesForMetadata(
                sourceId = sourceId,
                includeHidden = false,
                profileId = profiles.activeProfileId,
            )
        } else {
            channelDao.titlesForMetadataByKind(
                sourceId = sourceId,
                kind = kind.name,
                includeHidden = false,
                profileId = profiles.activeProfileId,
            )
        }
        val signals = PlaySignals(
            plays = watchEvents.playsByStableKey(sourceId),
            hours = watchEvents.usualHourByStableKey(sourceId),
            origins = watchEvents.strongestOriginByStableKey(sourceId),
        )

        return withContext(matchDispatcher) {
            val facts = KnownFacts(factRows)
            // Deduplicate multi-quality copies (SD/HD/FHD/4K) before scoring so we never score the
            // same film four times over on a 60k catalogue.
            val seenKeys = HashSet<TitleKey>(titles.size)
            val candidates = ArrayList<CandidateTitle>(titles.size)
            val shelves = HashMap<Pair<MediaKind, String>, String?>(titles.size)
            for (title in titles) {
                val mediaKind = title.kind.toMediaKindOrNull()
                if (mediaKind != null && (kind == null || mediaKind == kind)) {
                    val key = title.key(mediaKind)
                    val shelf = title.groupTitle.takeIf { it.isNotBlank() && it != Category.UNGROUPED_TITLE }
                    shelves.putIfAbsent(mediaKind to key.name, shelf)
                    if (seenKeys.add(key)) {
                        candidates += CandidateTitle(
                            channelId = title.id,
                            kind = mediaKind,
                            title = key.name,
                            facts = facts.of(key),
                            year = key.year,
                            category = shelf,
                        )
                    }
                }
            }
            Recommender.suggest(
                watched = seeds(said, facts, signals, shelves),
                candidates = candidates,
                now = now(),
                hourOfDay = hourOf(now()),
                limit = limit,
                settled = said.settled + except,
                perSeed = perSeed,
                random = random,
            )
        }
    }

    /**
     * Every title this viewer has already answered for: played, seen, or said no to.
     *
     * For whoever proposes something without scoring it, and for a row that was scored yesterday.
     */
    suspend fun settled(sourceId: Long): SettledTitles = SettledTitles(whatWasSaid(sourceId).settled)

    /**
     * The same for the two that are said on purpose, as they are said.
     *
     * A tile marked as seen, or as not for them, has to leave the row it was on, and the row is worked out
     * once a visit.
     */
    fun observeDismissed(): Flow<SettledTitles> =
        combine(watched.observeAll(), opinions.observeUnwanted()) { seen, unwanted ->
            SettledTitles(seen.records.map { it.key } + unwanted.map { (kind, title) -> TitleKey(kind, title) })
        }

    /** Everything this viewer has told the app about titles, in the four ways there are of telling it. */
    private data class Said(
        val played: List<PlayedTitle>,
        val seen: WatchedTitles,
        val favourites: List<FavouriteTitle>,
        val opinions: List<HeldOpinion>,
    ) {
        val isNothing: Boolean
            get() = played.isEmpty() && seen.records.isEmpty() && favourites.isEmpty() && opinions.isEmpty()

        /** Not the favourites: wanting to see something is the opposite of having answered for it. */
        val settled: List<TitleKey> by lazy(LazyThreadSafetyMode.NONE) {
            played.map { it.key } + seen.records.map { it.key } +
                opinions.filter { it.opinion == Opinion.DOWN }.map { TitleKey(it.kind, it.title) }
        }
    }

    private suspend fun whatWasSaid(sourceId: Long) = Said(
        played = history.played(sourceId),
        seen = watched.all(),
        favourites = favouriteTitles(profiles.activeProfileId, sourceId),
        opinions = opinions.held(),
    )

    /**
     * All of it as evidence, each title once.
     *
     * **In the order of how much is known.** A title that was played says how much of it, how often, at what
     * hour and from where. One that was only marked as seen says that it was watched, and when. A star says it
     * was wanted, and a thumb that it was liked — and each of those is a statement about a taste whether or not
     * the title was ever opened here (`027` #8, `BUG-145`).
     */
    private fun seeds(
        said: Said,
        facts: KnownFacts,
        signals: PlaySignals,
        shelves: Map<Pair<MediaKind, String>, String?>,
    ): List<WatchedTitle> {
        val opinionOf = said.opinions.associate { (it.kind to it.title) to it.opinion }
        val starred = said.favourites.mapTo(HashSet()) { it.stableKey }
        val told = HashSet<Pair<MediaKind, String>>()
        val seeds = mutableListOf<WatchedTitle>()

        fun tell(key: TitleKey, seed: WatchedTitle) {
            // Told once, by whoever knew the most: see above.
            if (!told.add(key.kind to key.name)) return
            seeds += seed.copy(
                facts = facts.of(key),
                opinion = opinionOf[key.kind to key.name] ?: Opinion.NONE,
                year = key.year,
                category = shelves[key.kind to key.name],
            )
        }

        said.played.forEach { title -> tell(title.key, title.toSeed(said.seen, signals, starred)) }
        said.seen.records.forEach { record ->
            tell(record.key, mark(record.key, record.watchedAtEpochMillis, isFavourite = record.stableKey in starred))
        }
        said.favourites.forEach { favourite ->
            val key = titleKeyOf(favourite.kind, favourite.title)
            tell(key, mark(key, favourite.favouritedAtEpochMillis, WatchOrigin.FAVOURITE, isFavourite = true))
        }
        said.opinions.forEach { held ->
            val key = TitleKey(held.kind, held.title)
            tell(key, mark(key, held.saidAtEpochMillis))
        }
        return seeds
    }

    /**
     * What one played title says.
     *
     * **A series by the whole of it** (`BUG-145`). Its parts are its episodes, and the furthest anybody got
     * into one of them is how much they watched of it: somebody thirty episodes in who has just opened the next
     * is not somebody who watched three per cent.
     */
    private fun PlayedTitle.toSeed(seen: WatchedTitles, signals: PlaySignals, starred: Set<String>): WatchedTitle {
        val mark = seen.find(latest.sourceId, latest.titleKey, latest.kind, latest.title)
        return WatchedTitle(
            title = key.name,
            kind = key.kind,
            facts = TitleFacts(),
            fraction = if (mark != null) 1.0 else parts.maxOf { it.watchedFraction() },
            watchedAtEpochMillis = maxOf(latest.watchedAtEpochMillis, mark?.watchedAtEpochMillis ?: 0L),
            plays = parts.maxOf { signals.plays[it.stableKey] ?: 1 },
            hourOfDay = signals.hours[latest.stableKey] ?: hourOf(latest.watchedAtEpochMillis),
            origin = parts.mapNotNull { signals.origins[it.stableKey] }
                .minByOrNull { WatchEventRepository.ORIGIN_STRENGTH.indexOf(it) } ?: WatchOrigin.ROW,
            isFavourite = latest.titleKey in starred,
        )
    }

    /**
     * A title nobody played here and somebody still said something about.
     *
     * Counted as watched in full, and the reasoning is in `hasLearnedEnough`: starring is not a weaker claim
     * than reaching the sixty-percent mark, it is a different and plainer one. The occasion is when it was
     * said, so last week's outweighs last year's exactly as a viewing would.
     */
    private fun mark(
        key: TitleKey,
        at: Long,
        origin: WatchOrigin = WatchOrigin.ROW,
        isFavourite: Boolean = false,
    ) = WatchedTitle(
        title = key.name,
        kind = key.kind,
        facts = TitleFacts(),
        fraction = 1.0,
        watchedAtEpochMillis = at,
        hourOfDay = hourOf(at),
        origin = origin,
        isFavourite = isFavourite,
    )

    /** What the event log knows about each watched title, keyed by stable key. */
    private data class PlaySignals(
        val plays: Map<String, Int>,
        val hours: Map<String, Int>,
        val origins: Map<String, WatchOrigin>,
    )

    /**
     * What this profile has starred on this source, with enough about each to score it.
     *
     * Two reads because the favourites table stores identity and nothing else — it is keyed by the
     * provider's stable key so that starring survives a playlist refresh, which is the same reason
     * the history is. The catalogue is what knows the name and the kind.
     *
     * Live channels are dropped. A starred channel says something true about a viewer and nothing
     * a film database can act on: there is no genre, no year and no runtime behind it, and a
     * suggestion drawn from one would be drawn from an empty record.
     */
    private suspend fun favouriteTitles(profileId: Long, sourceId: Long): List<FavouriteTitle> {
        val rows = favoriteDao.allFor(profileId, sourceId)
        if (rows.isEmpty()) return emptyList()

        val starredAt = rows.associate { it.stableKey to it.favoritedAtEpochMillis }
        return channelDao.findAllByStableKeys(profileId, sourceId, rows.map { it.stableKey })
            .mapNotNull { row ->
                val kind = row.channel.kind.toMediaKindOrNull()?.takeIf { it != MediaKind.LIVE }
                    ?: return@mapNotNull null
                FavouriteTitle(
                    stableKey = row.channel.stableKey,
                    title = row.channel.name,
                    kind = kind,
                    favouritedAtEpochMillis = starredAt[row.channel.stableKey] ?: 0L,
                )
            }
    }

    /**
     * When each watched title was last played, by title.
     *
     * The key is the same title a [Suggestion] names as its cause, which is what lets the cached
     * suggestions row tell that a cause has been watched again since the suggestion was made.
     * Watching something a second time is the strongest signal this app collects, and a row that
     * kept a fortnight-old answer in front of what that signal produced would be ignoring it.
     */
    suspend fun lastWatchedByTitle(sourceId: Long): Map<String, Long> =
        history.played(sourceId)
            // As [Suggestion.becauseOf] names it. By the provider's own title the two never met (`BUG-119`).
            .groupBy { it.key.name }
            .mapValues { (_, titles) -> titles.maxOf { it.latest.watchedAtEpochMillis } }

    /**
     * How much of a title was watched, from 0 to 1.
     *
     * A duration of zero means the player never learned one — a stream that reports no length, or
     * a resume point written before the first buffer. Treated as a full watch rather than as
     * nothing: the viewer opened it and it is the only fact available, and reading it as 0 would
     * throw away the whole of a household's live-adjacent viewing.
     */
    private fun HistoryEntry.watchedFraction(): Double =
        if (durationMillis <= 0L) 1.0 else (positionMillis.toDouble() / durationMillis).coerceIn(0.0, 1.0)

    /** The local hour a moment falls in, which is the only form the time-of-day signal uses. */
    private fun hourOf(epochMillis: Long): Int =
        Calendar.getInstance(TimeZone.getDefault())
            .apply { timeInMillis = epochMillis }
            .get(Calendar.HOUR_OF_DAY)

    /** One starred title, as much of it as the scorer needs. */
    private data class FavouriteTitle(
        val stableKey: String,
        val title: String,
        val kind: MediaKind,
        val favouritedAtEpochMillis: Long,
    )
}

private val PlayedTitle.key: TitleKey get() = titleKeyOf(latest.kind, latest.title)

/**
 * What a catalogue row is, by the identity that was worked out when it was written.
 *
 * Cleaned again only when that came to nothing: a row from before the identity was kept, or a name outside
 * Latin. Cleaning is eight regex passes, and there are sixty thousand rows.
 */
internal fun ChannelTitle.key(kind: MediaKind): TitleKey =
    if (searchTitle.isNotBlank()) TitleKey(kind, searchTitle, identityYear) else titleKeyOf(kind, name)

/**
 * The metadata cache, asked by name and year (`BUG-145`).
 *
 * It was asked by name alone, and of two films with one name the last one read spoke for both.
 */
private class KnownFacts(rows: List<TitleFactRow>) {

    private val byName = rows.groupBy { it.kind to it.searchTitle }
    private val parsed = java.util.IdentityHashMap<TitleFactRow, TitleFacts>(rows.size)

    /**
     * What is known of [key], or nothing.
     *
     * The year it asks for first, and then the answer filed under none — never another year's, which is
     * another film's. A title that gives no year and has only dated answers takes the first of them, because
     * there is usually one.
     */
    fun of(key: TitleKey): TitleFacts {
        val rows = byName[key.kind.name to key.name] ?: return NOTHING
        val row = rows.firstOrNull { it.year == key.year }
            ?: rows.firstOrNull { it.year == NO_YEAR }
            ?: rows.first().takeIf { key.year == NO_YEAR }
            ?: return NOTHING
        return parsed.getOrPut(row) { row.toFacts() }
    }

    private companion object {
        val NOTHING = TitleFacts()
    }
}

/** The cache's row as the scorer wants it. */
private fun TitleFactRow.toFacts() = TitleFacts(
    genres = genres.orEmpty().splitToGenres(),
    keywords = keywordsOf(overview),
    language = originalLanguage?.takeIf { it.isNotBlank() },
    releaseYear = releaseYear ?: year.takeIf { it > 0 },
    runtimeMinutes = runtimeMinutes,
    rating = rating,
    popularity = popularity,
)

/**
 * The cache's newline-separated genre string, as a list.
 *
 * Its own function rather than [String.split] at each call site, because "what separates two
 * genres" is a fact about the cache's format and belongs in one place.
 */
private fun String.splitToGenres(): List<String> =
    split('\n').map { it.trim() }.filter { it.isNotEmpty() }

/**
 * The words in a description worth comparing two titles by.
 *
 * **From the overview this app already stores, and not from a keyword endpoint.** TMDB has one,
 * and using it would be one request per title across a sixty-thousand-title catalogue — this
 * project's provider account has been blocked twice over requests it did not need, and there is no
 * reason to learn that lesson again against a second host.
 *
 * Lowercased, stripped of punctuation, short words and stop words dropped. No stemming: an English
 * stemmer applied to a catalogue that is half Arabic and half French produces confident nonsense,
 * and the rarity weighting in [Recommender] already discounts the words that vary by inflection
 * most. What survives is nouns — *pirate*, *assassin*, *ninja*, *heist* — which is exactly what
 * makes one adventure story different from another.
 */
internal fun keywordsOf(overview: String?): Set<String> {
    if (overview.isNullOrBlank()) return emptySet()
    return overview.lowercase()
        // Split on a regex of separators rather than a spread of chars: a spread copies its array
        // on every call, and this runs once per catalogue title.
        .split(WORD_SEPARATORS)
        .asSequence()
        .map { it.trim('\'', '’') }
        .filter { it.length >= MINIMUM_KEYWORD_LENGTH }
        .filterNot { it in STOP_WORDS }
        .filterNot { it.all(Char::isDigit) }
        .take(MAX_KEYWORDS)
        .toSet()
}

private val WORD_SEPARATORS = Regex("[\\s.,;:!?\"()\\[\\]{}\\-\u2014/\\\\\u2026]+")

private const val MINIMUM_KEYWORD_LENGTH = 4

/**
 * A ceiling on how many words one description contributes.
 *
 * A synopsis is a paragraph; a plot summary somebody pasted in is a page. Without a cap the second
 * would overlap with everything by sheer volume, which is the same failure as not weighting by
 * rarity at all.
 */
private const val MAX_KEYWORDS = 40

/**
 * Words a description shares with half the catalogue.
 *
 * English only, and short on purpose. The rarity weighting does most of this work already — a word
 * in every second overview scores near zero whether or not it is on this list — so the list exists
 * to keep the *sets* small rather than to correct the scores. Adding a language's worth of stop
 * words here would be a maintenance burden for a rounding error.
 */
private val STOP_WORDS = setOf(
    "about", "after", "again", "against", "their", "there", "these", "those", "which", "while",
    "with", "from", "into", "over", "under", "between", "before", "being", "been", "have", "has",
    "had", "that", "this", "they", "them", "then", "than", "when", "what", "will", "would",
    "could", "should", "must", "must", "only", "also", "just", "more", "most", "some", "such",
    "very", "much", "many", "each", "every", "other", "another", "himself", "herself", "itself",
    "themselves", "story", "series", "film", "movie", "season", "episode", "episodes", "based",
    "life", "lives", "years", "year", "time", "world", "people", "young", "family", "friends",
    "back", "away", "down", "through", "where", "who", "whose", "him", "her", "his", "she",
    "must", "find", "finds", "help", "helps", "make", "makes", "take", "takes", "come", "comes",
)
