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
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.quiblo.core.data.CategoryRepository
import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.FeedRowCacheRepository
import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.PopularEntry
import dev.quiblo.core.data.PopularTitlesRepository
import dev.quiblo.core.data.PreviewOutcome
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.RecommendationRepository
import dev.quiblo.core.data.SettledTitles
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.Suggestion
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.data.WatchHistoryRepository
import dev.quiblo.core.data.titleKeyOf
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowEntry
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Programme
import dev.quiblo.core.model.TitleMetadata
import dev.quiblo.core.model.active
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** What a browse screen renders. */
data class BrowseUiState(
    /**
     * True until the first real answer arrives.
     *
     * Distinct from "no source" on purpose. The two were conflated, so every browse screen
     * opened by telling the user to add a playlist — including when they had one and it was
     * still loading. Advice that is wrong for the first second is worse than a spinner.
     */
    val isLoading: Boolean = true,
    val hasSource: Boolean = false,
    val categories: List<Category> = emptyList(),
    val selectedCategory: String? = null,
    val items: List<Channel> = emptyList(),
    /**
     * Whether [items] are in the order the provider dated them, or in the order it listed them.
     *
     * Only [BrowseScope.RECENTLY_ADDED] ever sets this false, and it is not decoration: a row
     * built from the end of a playlist is "the latest entries in your playlist" and titling it
     * "Recently Added" would be a claim about dates that nobody made.
     */
    val orderedByDate: Boolean = true,
    val query: String = "",
    /** What is airing now, keyed by channel identity. Empty for sources with no guide. */
    val nowPlaying: Map<String, Programme> = emptyMap(),
    /**
     * How the last guide request went, or null when none has been made yet.
     *
     * Here so a live list can say *why* it is showing no programmes. [nowPlaying] being empty
     * is the same picture whether the panel is refusing this app, has no listings for these
     * channels, or has simply not been asked yet — and only one of those is worth a viewer
     * telephoning their provider about.
     */
    val guideOutcome: GuideOutcome? = null,
    /**
     * Scores from the metadata service, keyed by channel identity.
     *
     * Empty unless the user has configured a key, and filled in only for rows that have
     * actually been on screen. A tile with no entry shows no badge rather than a blank one:
     * "not fetched" and "no score" are the same thing to a poster.
     */
    val ratings: Map<String, Double> = emptyMap(),
    /**
     * Artwork found elsewhere, keyed by channel identity.
     *
     * Two sources feed it and neither is ever preferred over the provider's own: TMDB
     * posters for films and series, and the iptv-org reference list for live channels. A
     * panel's own artwork is the artwork for the thing being served, and second-guessing it
     * is how a grid ends up showing the wrong film's poster.
     *
     * One map rather than two because the consumer's question is one question — "is there
     * anything to show in this empty frame?" — and a tile has no use for the distinction.
     */
    val posters: Map<String, String> = emptyMap(),
    /**
     * What the user has already started, most recent first.
     *
     * Empty for Live and for Favourites: a channel is not something anyone continues, and
     * Favourites is a list the user built by hand rather than one built by watching.
     */
    val history: List<HistoryEntry> = emptyList(),
    /**
     * Rows beside the main one, for the feed that has more than one.
     *
     * Only [BrowseScope.FOR_YOU] fills it. A list of lists rather than two named fields because
     * the screen draws them in order and a row that has nothing in it is simply absent — which is
     * the whole of how "no key" and "no history" are rendered.
     */
    val extraRows: List<FeedRow> = emptyList(),
    /**
     * Items for the hero slider at the top of the screen.
     *
     * Only [BrowseScope.FOR_YOU] fills it, using titles from Recently Added and the extra rows
     * that have TMDB metadata.
     */
    val heroItems: List<HeroItem> = emptyList(),
)

/** One item in the hero slider, with its channel and metadata. */
data class HeroItem(val channel: Channel, val metadata: TitleMetadata)

/**
 * One extra row, and enough about each tile to draw it.
 *
 * [FeedRowItem.rank] is TMDB's position within its own kind and [FeedRowItem.caption] is the
 * title that caused a suggestion. Both are nullable and both are usually null: a poster row is
 * the ordinary case and these two are the exceptions that earn their extra field.
 */
data class FeedRow(val id: FeedRowId, val items: List<FeedRowItem>)

/**
 * A tile on a For You row, which may or may not have a catalogue row behind it.
 *
 * A sealed pair rather than a nullable [Channel], because the difference is the whole of what the
 * screen does with it: one can be opened and the other can only explain itself. A nullable field
 * would let a caller forget, and forgetting here means handing the player a title with no stream.
 */
sealed interface FeedRowItem {

    /** Where this title sits in the list it came from. Only the popular rows have one. */
    val rank: Int?

    /** A line under the title, saying why the tile is here. Only the suggestions row has one. */
    val caption: String?

    /** A title this provider carries. */
    data class Playable(
        val channel: Channel,
        override val rank: Int? = null,
        override val caption: String? = null,
    ) : FeedRowItem

    /**
     * A title this provider does not carry.
     *
     * It keeps its place in the ranking and is drawn from what the metadata service said, because
     * a top ten with its unavailable places quietly removed is a top ten a viewer cannot read.
     * There is no channel and no stream behind it, and the screen is what says so when it is
     * opened.
     */
    data class Unavailable(
        val key: String,
        val title: String,
        val kind: MediaKind,
        val posterUrl: String?,
        override val rank: Int?,
    ) : FeedRowItem {
        override val caption: String? get() = null
    }
}

/**
 * "Have we already asked about this one?", for a catalogue too big to remember all of.
 *
 * The four prefetch guards were unbounded sets that only ever grew: scroll a 67,000-item
 * catalogue and every one of those stable keys is retained for the life of the ViewModel, to
 * answer a question about rows that left the screen an hour ago.
 *
 * A bounded, insertion-ordered set instead. Forgetting the oldest entry costs at worst one
 * repeated request for a row scrolled back to after thousands of others — and every one of these
 * call paths is already idempotent and cached a layer below, which is why forgetting is safe here
 * and would not be somewhere else. The capacity is several screenfuls in every direction.
 *
 * Synchronised rather than concurrent: `LinkedHashMap` in access order has no lock-free
 * equivalent, and the critical section is a single map operation on the main thread.
 */
internal class RecentKeys(private val capacity: Int = DEFAULT_CAPACITY) {

    private val seen = object : LinkedHashMap<String, Unit>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>): Boolean =
            size > capacity
    }

    /** @return true when [key] had not been seen, which is the caller's cue to go and ask. */
    fun add(key: String): Boolean = synchronized(seen) { seen.put(key, Unit) == null }

    /** Forgets [key], so the next sighting asks again. */
    fun remove(key: String) {
        synchronized(seen) { seen.remove(key) }
    }

    private companion object {
        /**
         * Several screenfuls in each direction on the largest layout, which is a television grid.
         */
        const val DEFAULT_CAPACITY = 512
        const val INITIAL_CAPACITY = 64
        const val LOAD_FACTOR = 0.75f
    }
}

/**
 * What a browse screen is a list *of*, as opposed to what kind of thing is in it.
 *
 * **This was a boolean until Recently Added arrived**, and a second boolean beside it would
 * have made "favourites and recently added at once" a state the type allowed and every reader
 * downstream had to be trusted never to produce. An enum cannot express it, so nothing has to
 * check. `TvBarSpot` in the television app is the same decision for the same reason.
 */
enum class BrowseScope {
    /**
     * The provider's catalogue for one [MediaKind], as a flat list.
     *
     * Paged. The list is the whole of a kind — tens of thousands of rows on a real account — and
     * every screen using this scope draws it as one flat grid or one flat list, which is the
     * shape Paging is for. [BrowseUiState.items] is empty here on purpose; the rows arrive
     * through [BrowseViewModel.pagedItems].
     */
    CATALOGUE,

    /**
     * The same catalogue, but only the first tiles of each category.
     *
     * The television's poster grid, and the one browse screen Paging is wrong for: it groups its
     * whole answer into a row per category, and a paged list has no whole to group. Capping each
     * category in SQL gives it an answer the size of what it draws instead of the size of the
     * catalogue — which is what it was reading before, thirty thousand rows at a time, to show
     * about forty per row.
     */
    CATEGORY_ROWS,

    /** Titles this viewer marked, across every kind. Ignores the script filter, by design. */
    FAVOURITES,

    /**
     * The newest films and series on the service, merged and newest first.
     *
     * The one scope [BrowseFeed.kind] says nothing about: it spans films and series together,
     * which is what "what is new" means to somebody looking at a service rather than at a
     * catalogue.
     */
    RECENTLY_ADDED,

    /**
     * The television's For You tab: three rows about three different questions.
     *
     * What the provider added lately, what the world is watching of the things this provider
     * carries, and what this viewer is likely to want. The first is [RECENTLY_ADDED]'s own feed
     * and arrives in `items`; the other two are [BrowseUiState.extraRows], because they are
     * lists of a different shape — one carries a rank and the other carries a reason.
     */
    FOR_YOU,
}

/**
 * Which feed a browse screen is showing.
 *
 * The two travel together everywhere — a screen is Movies, or it is Favourites — so they
 * are one argument rather than two that can be passed in the wrong combination.
 */
data class BrowseFeed(
    val kind: MediaKind,
    val scope: BrowseScope = BrowseScope.CATALOGUE,
) {
    /**
     * How many titles [BrowseScope.RECENTLY_ADDED] keeps.
     *
     * A cap rather than a page: the row is walked with a D-pad, and nobody presses right forty
     * times. Reading more would cost a query nobody scrolls to the end of.
     *
     * Fifteen since `023`, down from forty. Forty was chosen as "more than anyone will walk",
     * which is an argument for the number being harmless rather than for it being right — and it
     * is not harmless on the row above two others, where the answer to "what is new" wants to be
     * short enough to be an answer.
     */
    val recentLimit: Int get() = RECENT_LIMIT

    private companion object {
        const val RECENT_LIMIT = 15
    }
}

/**
 * Drives Live, Movies, Series, Favourites and Recently Added.
 *
 * One implementation rather than five, parameterised by [feed]. The screens differ in what
 * they show, not in how they behave.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
// Seven collaborators, and every one of them answers a different question this screen puts
// on the page: what is in the catalogue, how it is grouped, what is on now, what it scores,
// and what has already been watched. Bundling them into a holder would hide the count
// without reducing it, and the alternative — four screens instead of one parameterised
// ViewModel — is the duplication this class exists to avoid.
@Suppress("LongParameterList")
class BrowseViewModel(
    private val feed: BrowseFeed,
    sourceRepository: SourceRepository,
    private val channelRepository: ChannelRepository,
    private val categoryRepository: CategoryRepository,
    private val guideRepository: GuideRepository,
    private val metadataRepository: TitleMetadataRepository,
    private val historyRepository: WatchHistoryRepository,
    private val channelLogoRepository: ChannelLogoRepository,
    private val popularTitles: PopularTitlesRepository,
    private val recommendations: RecommendationRepository,
    private val feedRowCache: FeedRowCacheRepository,
    private val playerSettings: PlayerSettingsRepository,
    private val profileRepository: ProfileRepository,
    /** Injected like every repository's, rather than read off the wall clock inline. */
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    /**
     * Channels whose guide has already been requested this session.
     *
     * Rows are re-composed constantly while scrolling; without this the same channel
     * would be fetched dozens of times.
     */
    private val guideRequested = RecentKeys()

    /** Caps concurrent guide requests so scrolling cannot stampede a panel. */
    private val guideLimiter = Semaphore(MAX_CONCURRENT_GUIDE_FETCHES)

    /**
     * Channels whose *full* listing has been asked for this session.
     *
     * Kept apart from [guideRequested]: a channel whose now/next is already cached still has
     * a day of listings nobody has fetched, so one set cannot answer both questions.
     */
    private val fullGuideRequested = RecentKeys()

    /** The same two guards for the metadata service, which rate-limits per key. */
    private val ratingRequested = RecentKeys()
    private val ratingLimiter = Semaphore(MAX_CONCURRENT_RATING_FETCHES)

    /** The same guard again, for the channel logo index. */
    private val logoRequested = RecentKeys()

    private val ratings = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val posters = MutableStateFlow<Map<String, String>>(emptyMap())
    private val heroItems = MutableStateFlow<List<HeroItem>>(emptyList())
    private var heroJob: Job? = null

    /** Whose choices this holds. See [startAgainFor]. */
    private var viewer: Long = profileRepository.activeProfileId

    init {
        // Reads the stored key once, so the first posters on screen already know whether
        // there is anything to ask. [requestPreview] samples `isEnabled` synchronously and has
        // no way to wait; [extraRowsFor] does wait, and calls this itself rather than trusting
        // this launch to have finished — the two are not the same guarantee.
        viewModelScope.launch { metadataRepository.load() }
    }

    private val selectedCategory = MutableStateFlow<String?>(null)
    private val query = MutableStateFlow("")

    val currentQuery: StateFlow<String> = query.asStateFlow()

    /**
     * Which source is active, wrapped so "not asked yet" is not indistinguishable from
     * "there are none". A nullable id cannot express the difference, and that is exactly
     * the distinction the empty state depends on.
     */
    private sealed interface ActiveSource {
        data object Unknown : ActiveSource
        data class Resolved(val id: Long?) : ActiveSource
    }

    private val activeSourceId: StateFlow<ActiveSource> = sourceRepository.observeSources()
        .map { sources -> ActiveSource.Resolved(sources.active()?.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ActiveSource.Unknown)

    val uiState: StateFlow<BrowseUiState> = combine(
        activeSourceId,
        profileRepository.activeProfile.map { it?.id ?: Profile.NONE_ID }.distinctUntilChanged(),
        ::Pair,
    )
        .flatMapLatest { (active, profileId) ->
            startAgainFor(profileId)
            val sourceId = (active as? ActiveSource.Resolved)?.id
            when {
                active is ActiveSource.Unknown -> flowOf(BrowseUiState(isLoading = true))
                sourceId == null -> flowOf(BrowseUiState(isLoading = false, hasSource = false))
                // Room answers quickly but not instantly, and a 20k list is not instant to
                // map. Show the spinner until the first page of rows actually exists.
                else -> feedFor(sourceId).onStart {
                    emit(BrowseUiState(isLoading = true, hasSource = true))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), BrowseUiState())

    /**
     * Forgets what the last viewer chose here, when it is somebody else's turn (`BUG-107`).
     *
     * This outlives a change of profile, and so did everything in it: the next person's Movies opened on
     * the last one's category and search, and Home's slider held five titles picked from what the last
     * one had watched. The feed itself starts again too, because its suggestions are worked out once.
     *
     * Done here, between one viewer's feed and the next, and not from a collector of its own: the old
     * feed picks a new slider the moment it sees an empty one, and would pick it from its own rows.
     */
    private fun startAgainFor(profileId: Long) {
        if (profileId == viewer) return
        viewer = profileId
        heroJob?.cancel()
        heroItems.value = emptyList()
        selectedCategory.value = null
        query.value = ""
    }

    /**
     * The rows of every scope but the catalogue, as [pagedItems] hands them to the screen (#91).
     *
     * Only when the rows themselves change: a rating or a poster arriving changes [uiState] but
     * not the list, and a new page for each would make the grid diff the whole list again. Not
     * while they are still being read, which is a different thing from there being none.
     */
    internal val listedItems: Flow<List<Channel>> =
        uiState.filterNot { it.isLoading }.map { it.items }.distinctUntilChanged()

    /**
     * The catalogue, a page at a time, for the screens that draw it flat.
     *
     * **Separate from [uiState] rather than a field inside it, and that is Paging's own shape
     * rather than a preference.** `PagingData` is a stream of loads, not a value: putting one in
     * a `StateFlow` of screen state would mean every unrelated change to that state — a rating
     * arriving, a poster resolving, a category chip moving — handing the grid a "new" pager and
     * throwing away its scroll position along with every page already loaded.
     *
     * `cachedIn` is what makes the stream survive a configuration change, and it belongs to the
     * ViewModel because that is the only thing here that outlives one.
     *
     * Only [BrowseScope.CATALOGUE] is paged from the database. Favourites is a list somebody built
     * by hand, Recently Added is already capped at forty, and the television's poster grid groups
     * its whole answer — none of the three is a list long enough to page, and two of them cannot
     * be paged at all. They arrive here as one page of [listedItems] instead (#91): the phone's
     * Favourites screen draws this stream and nothing else, and it used to be handed an empty one
     * — so a favourite was saved and never shown.
     */
    val pagedItems: Flow<PagingData<Channel>> =
        if (feed.scope != BrowseScope.CATALOGUE) {
            // With its load states, because a list handed over whole has none of its own and the screen
            // was left waiting for a first page that had already come. An empty Favourites was a blank
            // screen, where there is a sentence to say so (`BUG-110`).
            listedItems.map { PagingData.from(it, sourceLoadStates = ALL_THERE) }
        } else {
            combine(
                activeSourceId,
                selectedCategory,
                query.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
            ) { active, selected, searchText -> Triple(active, selected, searchText) }
                .flatMapLatest { (active, selected, searchText) ->
                    val sourceId = (active as? ActiveSource.Resolved)?.id
                        ?: return@flatMapLatest flowOf(PagingData.empty())
                    channelRepository.pagedBrowse(
                        sourceId = sourceId,
                        kind = feed.kind,
                        groupTitle = selected,
                        query = searchText,
                    )
                }
                .cachedIn(viewModelScope)
        }

    private fun feedFor(sourceId: Long) = combine(
        // A chosen category can go while it is chosen: collapsed or hidden in Settings, or dropped by the
        // provider. The list stayed filtered by it, and on both apps the control that would have
        // cleared it had gone with the category (`BUG-107`). Cleared at its one source, because the
        // paged list reads that and not this.
        categoriesFor(sourceId).onEach { categories ->
            selectedCategory.update { chosen -> chosen?.takeIf { categories.any { it.title == chosen } } }
        },
        selectedCategory,
        // Debounced so a fast typist does not issue a query per keystroke. Short enough
        // to stay well inside the 200ms budget in AC-FAV-05.
        query.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
    ) { categories, selected, searchText ->
        Triple(categories, selected, searchText)
    }.flatMapLatest { (categories, selected, searchText) ->
        val rows = when (feed.scope) {
            BrowseScope.FAVOURITES ->
                channelRepository.observeFavorites(sourceId, searchText).map(::BrowseRows)
            // No search term: this feed has no field to type one into, and applying the one
            // left over from another screen would silently filter a list the viewer never
            // asked to filter.
            BrowseScope.RECENTLY_ADDED ->
                channelRepository.observeRecentlyAdded(
                    sourceId = sourceId,
                    limit = feed.recentLimit,
                    sinceEpochMillis = now() - RECENT_WINDOW_MILLIS,
                ).map { BrowseRows(it.items, orderedByDate = it.orderedByDate) }

            // The first of the three For You rows is the newest-first feed exactly as the tab
            // used to be. The other two are fetched once and held in `extraRows`.
            BrowseScope.FOR_YOU ->
                channelRepository.observeRecentlyAdded(
                    sourceId = sourceId,
                    limit = feed.recentLimit,
                    sinceEpochMillis = now() - RECENT_WINDOW_MILLIS,
                ).map { BrowseRows(it.items, orderedByDate = it.orderedByDate) }

            BrowseScope.CATEGORY_ROWS ->
                channelRepository.observeCategoryRows(sourceId, feed.kind, searchText).map(::BrowseRows)

            // Paged, and therefore not here. `pagedItems` carries the rows; this scope's `items`
            // stays empty rather than holding a second unpaged copy of the same query, which
            // would be the whole cost this scope exists to have removed.
            BrowseScope.CATALOGUE -> flowOf(BrowseRows(emptyList()))
        }
        combine(
            rows,
            guideFor(sourceId),
            combine(ratings, posters) { r, p -> r to p },
            combine(historyFor(sourceId), extraRowsFor(sourceId)) { entries, extras -> entries to extras },
            heroFor(sourceId),
        ) { list, guide, (scores, art), (history, extras), hero ->
            val hasContent = list.items.isNotEmpty() || extras.isNotEmpty()
            if (feed.scope == BrowseScope.FOR_YOU && hero.isEmpty() && hasContent) {
                refreshHeroItems(list.items, extras)
            }
            BrowseUiState(
                isLoading = false,
                hasSource = true,
                categories = categories,
                selectedCategory = selected,
                items = list.items,
                orderedByDate = list.orderedByDate,
                query = searchText,
                nowPlaying = guide.nowPlaying,
                guideOutcome = guide.outcome,
                ratings = scores,
                posters = art,
                history = history,
                extraRows = extras,
                heroItems = hero,
            )
        }
    }

    /**
     * The slider's five titles, with their hearts kept current (`030` #4).
     *
     * [heroItems] holds channels *by value*, chosen once and then left alone, so the `isFavorite`
     * on each of them is as old as the choice. That is what made the heart on the slider do
     * nothing: the tap wrote a favourite and the picture on screen still held the copy taken
     * before it. Reading the favourited keys for the source and re-stamping the five is one small
     * query and the answer arrives as the write lands, which is the feedback that was missing.
     *
     * Titles of another playlist are left out, for the same reason (`BUG-103`): the choice outlives
     * the playlist it was made from. Removing one left its films on the slider, where the heart wrote
     * a favourite for a playlist that no longer existed and took the app down with it. Left out, the
     * slider is empty, and an empty one is chosen again from what is there now.
     *
     * Only the Home feed has a slider. Everything else hands its own list straight through rather
     * than paying for a subscription nothing draws.
     */
    private fun heroFor(sourceId: Long): Flow<List<HeroItem>> =
        if (feed.scope != BrowseScope.FOR_YOU) {
            heroItems
        } else {
            combine(heroItems, channelRepository.observeFavoriteKeys(sourceId)) { hero, favourites ->
                hero.filter { it.channel.sourceId == sourceId }.map { item ->
                    val isFavourite = item.channel.stableKey in favourites
                    if (isFavourite == item.channel.isFavorite) {
                        item
                    } else {
                        item.copy(channel = item.channel.copy(isFavorite = isFavourite))
                    }
                }
            }
        }

    /**
     * The two rows that are not a query.
     *
     * Not subscribed to the catalogue. Neither row is a live view of anything: the popular list
     * changes weekly, and the suggestions are arithmetic over a history that only moves when
     * something is watched — which is not while this screen is open. A `Flow` that re-ran on
     * every write to the database would recompute a sixty-thousand-title match for nothing.
     *
     * **Keyed on the metadata key, and nothing is built until that key is known.** This is the
     * defect the shape exists for. The popular row cannot be fetched without the key, the key
     * lives in an encrypted store, and reading it is a `MasterKey` build plus a keystore round
     * trip — so a build that merely *sampled* `apiKey.value` lost a race it was never told it
     * was in, read null, skipped the fetch, and left the row empty for the life of the screen
     * with nothing to ask again. Awaiting [TitleMetadataRepository.load] removes the race;
     * keying on the value afterwards is what makes a key pasted into Settings mid-session fill
     * the row rather than wait for a relaunch.
     *
     * One build per distinct key, not two: waiting is what keeps the null pass — a full
     * suggestions match over the catalogue — from being paid for and thrown away.
     *
     * Nothing here fails loudly. A refusal, a missing key or an unscanned catalogue all produce
     * an empty list, and an empty row is not drawn at all.
     */
    private fun extraRowsFor(sourceId: Long): Flow<List<FeedRow>> =
        if (feed.scope != BrowseScope.FOR_YOU) {
            flowOf(emptyList())
        } else {
            flow {
                // Last night's rows, drawn straight away. Everything below this line is minutes
                // of arithmetic on a large account, and the whole reason the rows are kept is
                // that a viewer should not watch an empty shelf while it happens.
                emit(cachedExtraRows(sourceId))
                metadataRepository.load()
                // No `distinctUntilChanged`: `apiKey` is a StateFlow and already conflates.
                emitAll(metadataRepository.apiKey.map { buildExtraRows(sourceId) })
            }.combine(recommendations.observeDismissed()) { rows, dismissed -> rows.without(dismissed) }
        }

    /**
     * The rows less what the viewer has just answered for (`FEAT-054`).
     *
     * They go to a suggestion, press the eye because they saw it years ago, and come back to a row that still
     * suggests it. The row is worked out once a visit and the answer is known now. The popular rows keep
     * everything: they say what people are watching, and that stays true of something already seen.
     */
    private fun List<FeedRow>.without(dismissed: SettledTitles): List<FeedRow> = mapNotNull { row ->
        if (row.id.isRanked) return@mapNotNull row
        val items = row.items.filterNot { item ->
            item is FeedRowItem.Playable && titleKeyOf(item.channel.kind, item.channel.name) in dismissed
        }
        row.copy(items = items).takeIf { items.isNotEmpty() }
    }

    /**
     * The rows as they were last worked out, with their titles resolved against the catalogue now.
     *
     * Titles are looked up by the provider's stable key rather than by row id, because a refresh
     * reassigns every id in the catalogue. Anything that no longer resolves is simply absent,
     * which on the popular rows means the tile is drawn as unavailable — because to this viewer,
     * now, it is.
     */
    private suspend fun cachedExtraRows(sourceId: Long): List<FeedRow> {
        val cached = feedRowCache.cached(sourceId)
        if (cached.isEmpty()) return emptyList()

        val wanted = cached.values.flatten().mapNotNull { it.stableKey }.distinct()
        val byKey = channelRepository.channelsByStableKeys(sourceId, wanted).associateBy { it.stableKey }

        return FeedRowId.entries.mapNotNull { rowId ->
            val items = cached[rowId].orEmpty().mapNotNull { it.toItem(byKey) }
            FeedRow(rowId, items).takeIf { items.isNotEmpty() }
        }
    }

    /**
     * One remembered entry as a tile.
     *
     * A ranking keeps its place whether or not the title resolves — that is the whole of what an
     * unavailable tile is. A suggestion does not: suggesting something that cannot be opened is
     * the app proposing a title it has no way to play.
     */
    private fun FeedRowEntry.toItem(byKey: Map<String, Channel>): FeedRowItem? {
        val channel = stableKey?.let { byKey[it] }
        return when {
            channel != null -> FeedRowItem.Playable(channel = channel, rank = rank, caption = becauseOf)
            rowId.isRanked -> FeedRowItem.Unavailable(
                key = "${rowId.name}-$rank",
                title = title,
                kind = kind,
                posterUrl = posterUrl,
                rank = rank,
            )
            else -> null
        }
    }

    private suspend fun buildExtraRows(sourceId: Long): List<FeedRow> {
        val popular = popularTitles.popular(sourceId)
        val suggestions = recommendations.suggestions(sourceId)

        // One read for all three rows. Resolving each list separately would be several queries
        // for one question, and the ids overlap more often than not.
        val wanted = (popular.mapNotNull { it.channelId } + suggestions.map { it.channelId }).distinct()
        val byId = if (wanted.isEmpty()) emptyMap() else channelRepository.channelsByIds(wanted).associateBy { it.id }

        // A title the provider carries but the script filter has removed comes back from
        // `channelsByIds` as nothing at all, and is drawn as unavailable — which it is, to this
        // viewer, for as long as they have hidden its writing system.
        val popularRows = popular.groupBy { it.kind }.mapValues { (_, entries) ->
            entries.map { entry ->
                val channel = entry.channelId?.let { byId[it] }
                if (channel != null) {
                    FeedRowItem.Playable(channel = channel, rank = entry.rank)
                } else {
                    FeedRowItem.Unavailable(
                        // not display text: a list key, so a film and a series at the same rank cannot reuse a row.
                        key = "${entry.kind.name}-${entry.rank}",
                        title = entry.title,
                        kind = entry.kind,
                        posterUrl = entry.posterUrl,
                        rank = entry.rank,
                    )
                }
            }
        }
        val suggestionRow = suggestions.mapNotNull { suggestion ->
            byId[suggestion.channelId]?.let { FeedRowItem.Playable(channel = it, caption = suggestion.becauseOf) }
        }

        // Artwork for anything the provider gave none for, exactly as the poster grid asks for
        // it. Without this a suggestion row on a catalogue with no covers is grey rectangles.
        // An unavailable tile is not asked about: it already carries the artwork the list it came
        // from supplied, and there is no catalogue row to look one up for.
        (popularRows.values.flatten() + suggestionRow)
            .filterIsInstance<FeedRowItem.Playable>()
            .forEach { requestPreview(it.channel.stableKey, it.channel.name, it.channel.kind) }

        rememberRows(sourceId, popular, suggestions, byId)

        return buildList {
            popularRows[MediaKind.VOD]?.takeIf { it.isNotEmpty() }
                ?.let { add(FeedRow(FeedRowId.POPULAR_MOVIES, it)) }
            popularRows[MediaKind.SERIES]?.takeIf { it.isNotEmpty() }
                ?.let { add(FeedRow(FeedRowId.POPULAR_SERIES, it)) }
            if (suggestionRow.isNotEmpty()) add(FeedRow(FeedRowId.YOU_MAY_LIKE, suggestionRow))
        }
    }

    /**
     * Writes down what was just worked out, so the next open draws it immediately.
     *
     * The two kinds of row are remembered differently on purpose. **A ranking is replaced**: it is
     * one answer arrived at all at once, and appending to last week's top ten would give a list of
     * twenty in which the number means two different things. **Suggestions are appended to**: the
     * same history scored twice a fortnight apart returns mostly the same titles in a different
     * order, and a shelf that reshuffles itself for no visible reason is one nobody learns the
     * shape of. What is there stays where it is; anything new goes on the end.
     *
     * Nothing here is awaited by the row above it. A cache that failed to write would cost the
     * next open the time this open already spent, which is not a reason to keep a viewer waiting.
     */
    private suspend fun rememberRows(
        sourceId: Long,
        popular: List<PopularEntry>,
        suggestions: List<Suggestion>,
        byId: Map<Long, Channel>,
    ) {
        FeedRowId.entries.filter { it.isRanked }.forEach { rowId ->
            val kind = if (rowId == FeedRowId.POPULAR_MOVIES) MediaKind.VOD else MediaKind.SERIES
            val entries = popular.filter { it.kind == kind }.mapIndexed { index, entry ->
                FeedRowEntry(
                    rowId = rowId,
                    position = index,
                    stableKey = entry.channelId?.let { byId[it]?.stableKey },
                    title = entry.title,
                    posterUrl = entry.posterUrl,
                    kind = entry.kind,
                    rank = entry.rank,
                )
            }
            if (entries.isNotEmpty()) feedRowCache.replace(sourceId, rowId, entries)
        }

        if (suggestions.isEmpty()) return
        // Every remembered tile asked about again, and not only the ones this pass came up with. The list it
        // was given used to be the fresh answer alone, so whatever the scorer did not happen to say twice was
        // taken for a title the provider had dropped, and the row reshuffled on every visit (`BUG-145`).
        val answered = recommendations.settled(sourceId)
        val remembered = feedRowCache.cached(sourceId)[FeedRowId.YOU_MAY_LIKE].orEmpty().mapNotNull { it.stableKey }
        val stillWanted = channelRepository.channelsByStableKeys(sourceId, remembered)
            .filterNot { titleKeyOf(it.kind, it.name) in answered }
            .mapTo(HashSet()) { it.stableKey }

        feedRowCache.append(
            sourceId = sourceId,
            rowId = FeedRowId.YOU_MAY_LIKE,
            fresh = suggestions.mapIndexed { index, suggestion ->
                FeedRowEntry(
                    rowId = FeedRowId.YOU_MAY_LIKE,
                    position = index,
                    stableKey = byId[suggestion.channelId]?.stableKey,
                    // The provider's own name, which is what the tile draws. A suggestion whose
                    // channel did not resolve is dropped rather than remembered under a blank.
                    title = byId[suggestion.channelId]?.name.orEmpty(),
                    kind = suggestion.kind,
                    becauseOf = suggestion.becauseOf,
                )
            },
            watchedSince = recommendations.lastWatchedByTitle(sourceId),
            stillWanted = stillWanted,
            limit = SUGGESTION_ROW_LIMIT,
        )
    }

    /**
     * One feed's rows, and whether their order is the provider's dates or its list.
     *
     * Only Recently Added can answer the second with "no", but it travels with the rows rather
     * than beside them: the two are read in the same breath at the state boundary, and a
     * separate flow for one boolean would be a second thing to keep in step with the first.
     */
    private data class BrowseRows(val items: List<Channel>, val orderedByDate: Boolean = true)

    /**
     * The provider's categories, for the two feeds that show them.
     *
     * The phone's catalogue draws them as a filter rail; the television's poster grid draws one
     * row per category and reads this for their *order*, which is the provider's and cannot be
     * recovered from the items. Favourites and Recently Added are single lists with no rail, and
     * both were subscribing to a query whose every answer they threw away at the state boundary.
     * The same reasoning as [guideFor] and [historyFor]: a feed subscribes to what it can
     * display, and to nothing else.
     */
    private fun categoriesFor(sourceId: Long): Flow<List<Category>> =
        if (feed.scope in CATALOGUE_SCOPES) {
            /*
             * No categories at all when the viewer has collapsed them (`029` #3).
             *
             * Reported as an empty list rather than as a second flag on the state, because every
             * screen that draws categories already has to handle a provider that sent none — the
             * phone hides its filter chip, and the television groups everything under one heading.
             * Answering "there are none" is therefore the whole feature on both, and neither
             * screen needs a branch it did not already have.
             */
            playerSettings.mergeCategories.flatMapLatest { merged ->
                if (merged) flowOf(emptyList()) else categoryRepository.observeCategories(sourceId, feed.kind)
            }
        } else {
            flowOf(emptyList())
        }

    /**
     * What is on now, for the feeds that can actually show it.
     *
     * A film has no programme and a poster has nowhere to put one, so Movies and Series
     * were combining in a query whose every answer they discarded — and it is not a cheap
     * query: it asks for every programme airing now across the whole source.
     *
     * Keyed on [BrowseFeed.kind] alone rather than also excluding favourites, because the
     * favourites feed is built with [MediaKind.LIVE] and *does* render a programme line
     * for the live channels in it. Excluding it would have been a silent regression on a
     * screen that displays this today.
     *
     * The same reasoning as [historyFor] immediately below, in the other direction: each
     * feed subscribes to what it can display and to nothing else.
     */
    private fun guideFor(sourceId: Long): Flow<GuideFeed> =
        if (feed.kind == MediaKind.LIVE) {
            combine(guideRepository.observeNowPlaying(sourceId), guideOutcome, ::GuideFeed)
        } else {
            flowOf(GuideFeed())
        }

    /**
     * The programmes and the reason there are none, together.
     *
     * One value rather than two more arguments to the `combine` below. They are also one fact:
     * a screen reading "nothing is airing" needs the second half to know what to say about it.
     */
    private data class GuideFeed(
        val nowPlaying: Map<String, Programme> = emptyMap(),
        val outcome: GuideOutcome? = null,
    )

    /**
     * How the guide requests have gone so far on this feed.
     *
     * Kept as a running summary rather than per channel. Per channel would be more precise and
     * would say nothing more: the two answers worth putting on a screen are "your provider is
     * refusing us" and "your provider has no listings for these channels", and both are facts
     * about the account rather than about one row.
     */
    private val guideOutcome = MutableStateFlow<GuideOutcome?>(null)

    /**
     * Folds one channel's answer into that summary.
     *
     * The precedence is the point. One channel with listings proves the guide works, so
     * [GuideOutcome.STORED] outranks everything and is never overwritten — otherwise a working
     * guide would report itself broken the moment it met one channel the panel knows nothing
     * about, which on a large account is most of them. Below that, a refusal outranks silence,
     * because it is the one a viewer can do something about.
     */
    private fun recordGuideOutcome(outcome: GuideOutcome) {
        guideOutcome.update { current ->
            when {
                current == GuideOutcome.STORED || outcome == GuideOutcome.STORED -> GuideOutcome.STORED
                current == GuideOutcome.BLOCKED || outcome == GuideOutcome.BLOCKED -> GuideOutcome.BLOCKED
                else -> outcome
            }
        }
    }

    /**
     * The "continue watching" feed for this screen.
     *
     * Nothing for Live, which records no position, and nothing for Favourites, which is a
     * list the user curated rather than one derived from what they watched — putting
     * history there would mix two different meanings of "things I care about" into one
     * screen. Nothing for Recently Added either, for the third meaning: it answers what the
     * provider has just put on, and what the viewer was halfway through is the opposite of
     * new.
     *
     * Artwork is requested for entries the provider gave none for, which is the same
     * request the poster grid makes and therefore usually already answered from the cache.
     */
    private fun historyFor(sourceId: Long): Flow<List<HistoryEntry>> =
        if ((feed.scope !in CATALOGUE_SCOPES && feed.scope != BrowseScope.FOR_YOU) || feed.kind == MediaKind.LIVE) {
            flowOf(emptyList())
        } else {
            val kinds = if (feed.scope == BrowseScope.FOR_YOU) {
                listOf(MediaKind.VOD, MediaKind.SERIES)
            } else {
                listOf(feed.kind)
            }
            historyRepository.observeContinueWatching(sourceId, kinds).onEach { entries ->
                entries.filter { it.artworkUrl.isNullOrBlank() }
                    .forEach { requestPreview(it.titleKey, it.title, it.kind) }
            }
        }

    /**
     * The playable row behind a history entry, or null once the provider has dropped it.
     *
     * History is keyed by provider identity so it survives a refresh; a detail screen is
     * reached by row id, which does not. This is the join between the two, and the null is
     * the honest answer for a film the provider has since removed.
     */
    suspend fun channelForHistory(entry: HistoryEntry): Channel? =
        channelRepository.findByStableKey(entry.sourceId, entry.titleKey)

    /**
     * Called as a row scrolls into view.
     *
     * Guide data is fetched for what the user can actually see rather than for the whole
     * account, because a 20,000-channel account would otherwise mean 20,000 requests.
     *
     * Only live channels have a guide. Series carry a `providerStreamId` too — it is the
     * series id, not a stream id — so without the [MediaKind] check, scrolling the Series
     * tab fires a `get_short_epg` per row that can only ever come back empty. Panels
     * count those against their anti-flood rules and start refusing the account, which
     * takes series details and refresh down with it.
     *
     * **Every guide request goes through here, including the top-of-list prefetch.** That
     * prefetch — `017`'s fix for a television list that drew blank until somebody focused a row
     * — used to live in this class, which could see the whole list. The list is paged now, so
     * the screen is what knows which rows exist and `TvLiveScreen` calls this for the first ten
     * of them. Nothing about the guard moved: the kind check, the stream-id check, the
     * once-per-session dedupe and the concurrency limit are all still here, and there is still
     * no path around them.
     */
    fun onRowVisible(channel: Channel) {
        if (channel.kind != MediaKind.LIVE) return
        requestChannelLogo(channel)
        if (channel.providerStreamId == null) return
        if (!guideRequested.add(channel.stableKey)) return

        viewModelScope.launch {
            guideLimiter.withPermit {
                val outcome = if (guideRepository.hasGuideFor(channel.sourceId, channel.stableKey)) {
                    // Already cached from an earlier session, and it counts: the screen is
                    // about to draw a programme line, so the guide plainly works here.
                    GuideOutcome.STORED
                } else {
                    guideRepository.refreshGuideFor(channel)
                }
                recordGuideOutcome(outcome)
            }
        }
    }

    /**
     * Called as a poster comes into view, and only from the poster grid.
     *
     * Separate from [onRowVisible] rather than folded into it, because the two prefetch
     * different things for different reasons: a list row displays a guide entry and a
     * poster displays a score, and a list row showing a film has no use for either. The
     * kind check keeps live channels out — a television channel is not a title, and asking
     * a film database about one returns whatever film shares its name.
     */
    fun onPosterVisible(channel: Channel) {
        // A live channel gets its logo looked up and nothing else. No guide: a card shows
        // no programme, and a grid holds several times more items than a list, so asking
        // the panel per tile is a burst of requests whose answers nothing renders — the
        // behaviour that got this project's account blocked twice.
        if (channel.kind == MediaKind.LIVE) {
            requestChannelLogo(channel)
            return
        }
        requestPreview(channel.stableKey, channel.name, channel.kind)
    }

    /**
     * Looks up a missing logo in the channel reference list.
     *
     * Only for a channel the playlist gave no artwork for, and only when the user has
     * turned the feature on — the repository enforces the second part, and the first is
     * enforced here so a playlist with complete artwork never reaches it at all.
     *
     * Costs no network request per channel: the whole index is one file, downloaded once
     * and then queried locally. Guarded by the same set as the metadata lookups because
     * scrolling re-composes the same rows constantly.
     */
    private fun requestChannelLogo(channel: Channel) {
        if (!channel.logoUrl.isNullOrBlank()) return
        if (!logoRequested.add(channel.stableKey)) return

        viewModelScope.launch {
            val logo = channelLogoRepository.logoFor(channel)
            if (logo == null) {
                // Nothing was found, or nothing was asked because the feature is off.
                // Forgetting the row is what lets logos fill in when the switch is turned
                // on mid-session, rather than staying blank until the app restarts.
                logoRequested.remove(channel.stableKey)
                return@launch
            }
            posters.update { it + (channel.stableKey to logo) }
        }
    }

    /**
     * Fetches a film's or series' score and poster.
     *
     * Per visible tile rather than per category, deliberately. A category can hold
     * thousands of films, and asking about all of them the moment it is opened would spend
     * the user's whole rate limit on titles they scrolled past — the same mistake as
     * requesting a guide for 20,000 channels, made against a service that answers with a
     * hard limit rather than a slow one. There is no batch endpoint that would make the
     * whole-category version cheap; TMDB has no way to ask about many titles at once.
     *
     * Costs one request per title once, then nothing: the answer, including "no match",
     * is cached in the database across launches.
     *
     * The poster comes back in the same response as the score, so filling the very common
     * gap where a panel lists a series with no cover at all costs nothing extra. It is
     * offered rather than applied: the tile still prefers the provider's own artwork and
     * only reaches for this when there is none.
     *
     * @param key what the answer is filed under — a channel's identity, or a history
     *   entry's title key, which for a film are the same string.
     */
    private fun requestPreview(key: String, title: String, kind: MediaKind) {
        if (!ratingRequested.add(key)) return

        viewModelScope.launch {
            ratingLimiter.withPermit {
                if (!metadataRepository.isEnabled) {
                    // Nothing was asked, so nothing has been answered. Forgetting the row
                    // again is what lets tiles fill in when a user adds a key mid-session,
                    // instead of staying blank until the app is restarted.
                    ratingRequested.remove(key)
                    return@withPermit
                }
                val preview = when (val outcome = metadataRepository.previewOutcomeFor(title, kind)) {
                    is PreviewOutcome.Found -> outcome.metadata

                    // The service answered and holds nothing. Remembered, so the tile costs
                    // nothing the next twenty times it scrolls past.
                    PreviewOutcome.NoMatch -> return@withPermit

                    /*
                     * Nothing usable came back — a rate limit, a dropped connection, a panel of
                     * tiles all asking at once on a television that has just woken its Wi-Fi.
                     *
                     * **Forgotten rather than remembered, and that is `030` #2.** A refusal is not
                     * an answer about this title, but the guard above could not tell the two
                     * apart: one failed request left a poster blank for the rest of the session
                     * while the very same title opened with its cover on a detail screen, which
                     * fetches for itself. Forgetting the key lets the next pass over this tile ask
                     * again; a genuine miss is cached in the database, so the cost of being wrong
                     * about which kind of null this was is a local read.
                     */
                    PreviewOutcome.Unanswered -> {
                        ratingRequested.remove(key)
                        return@withPermit
                    }
                }
                // update {} rather than `value = value + x`, which is a read-modify-write with
                // four of these in flight. It is safe today only because viewModelScope resumes
                // on Main.immediate — not a property this code should be depending on.
                preview.rating?.let { rating -> ratings.update { it + (key to rating) } }
                preview.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    posters.update { it + (key to url) }
                }
            }
        }
    }

    /**
     * What the preview banner over a catalogue says about the title the remote is resting on.
     *
     * **Local first, and the network only once the remote has stopped.** The cached record —
     * often the cheap half a poster tile already fetched, with a year and artwork but no plot —
     * is emitted straight away, so the banner keeps up with a held remote for free. The full
     * record is asked for only after [PREVIEW_SETTLE_MILLIS] on the same title, which a caller
     * collecting with the title as its key cancels the moment the remote moves on: walking a row
     * costs no requests at all, and resting on a title costs the one its detail screen would
     * have made anyway, cached across launches like every other answer.
     *
     * Empty for a live channel and when the metadata service is off. Neither has anything to add
     * to the name and the artwork the banner already has.
     */
    fun titlePreview(channel: Channel): Flow<TitleMetadata?> = flow {
        if (channel.kind == MediaKind.LIVE || !metadataRepository.isEnabled) {
            emit(null)
            return@flow
        }
        val cached = metadataRepository.cachedPreviewFor(channel.name, channel.kind)
        emit(cached)
        if (cached != null && !cached.isPartial) return@flow

        delay(PREVIEW_SETTLE_MILLIS)
        // Through the same limiter as the poster lookups: this is the same rate limit.
        val full = ratingLimiter.withPermit { metadataRepository.forTitle(channel.name, channel.kind) }
        if (full != null) emit(full)
    }

    /** Now and next for one channel, for the detail sheet (AC-EPG-02). */
    fun nowNextFor(channel: Channel) = guideRepository.observeNowNext(channel.sourceId, channel.stableKey)

    /**
     * Everything stored for one channel across the window a timeline draws (INC-F4).
     *
     * Read from storage, so the timeline opens on whatever was last cached and fills in when
     * [requestFullGuide] answers. With no connection it draws the cache and nothing waits.
     */
    fun scheduleFor(channel: Channel): Flow<List<Programme>> {
        val window = guideWindow(now())
        return guideRepository.observeSchedule(
            sourceId = channel.sourceId,
            channelKey = channel.stableKey,
            fromEpochMillis = window.first,
            toEpochMillis = window.last,
        )
    }

    /**
     * Asks the panel for the whole listing, on an explicit request from the viewer (INC-F4).
     *
     * Deliberately not folded into [onRowVisible]: this is the heavier `get_simple_data_table`
     * call, and a list makes that request per row it passes. Long-pressing one channel is a
     * viewer asking once, which is the only shape this call is safe in (AC-TV-05).
     *
     * Requested once per channel per session, on the same reasoning as the now/next prefetch —
     * a sheet reopened while scrolling should not ask the panel again for a listing it has.
     */
    fun requestFullGuide(channel: Channel) {
        if (channel.kind != MediaKind.LIVE) return
        if (channel.providerStreamId == null) return
        if (!fullGuideRequested.add(channel.stableKey)) return

        viewModelScope.launch { recordGuideOutcome(guideRepository.refreshFullGuideFor(channel)) }
    }

    fun selectCategory(groupTitle: String?) {
        selectedCategory.value = groupTitle
    }

    fun search(text: String) {
        query.value = text
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch { channelRepository.toggleFavorite(channel) }
    }

    fun removeFromHistory(entry: HistoryEntry) {
        viewModelScope.launch {
            val seriesStableKey = entry.seriesStableKey
            if (seriesStableKey != null) {
                // A series tile represents the whole programme collapsed to the episode last watched.
                // Removing only that episode leaves the row showing the episode before it, which reads
                // to a viewer as the action failing. So we remove the whole series.
                historyRepository.removeSeriesFromHistory(entry.sourceId, seriesStableKey)
            } else {
                historyRepository.removeFromHistory(entry.sourceId, entry.stableKey)
            }
        }
    }

    fun shuffleHeroItems() {
        val state = uiState.value
        refreshHeroItems(state.items, state.extraRows)
    }

    private fun refreshHeroItems(recent: List<Channel>, extras: List<FeedRow>) {
        heroJob?.cancel()
        heroJob = viewModelScope.launch {
            val extraChannels = extras.flatMap { it.items }
                .filterIsInstance<FeedRowItem.Playable>()
                .map { it.channel }
            val candidates = (recent + extraChannels).distinctBy { it.stableKey }
            val hero = candidates.mapNotNull { channel ->
                metadataRepository.cachedPreviewFor(channel.name, channel.kind)?.let { HeroItem(channel, it) }
            }.shuffled().take(HERO_ITEM_COUNT)
            heroItems.value = hero
        }
    }

    private companion object {
        /**
         * The two scopes that are a provider's catalogue rather than a list about the viewer.
         *
         * Both show the provider's categories and both show what was left half-watched; they
         * differ only in the shape they read it in — a page of the whole kind, or the top of
         * each category. Naming the pair once is what stops the next scope-conditional feed
         * being added to one of them and quietly missing from the other, which is how the
         * television lost its category order the first time this split existed.
         */
        val CATALOGUE_SCOPES = setOf(BrowseScope.CATALOGUE, BrowseScope.CATEGORY_ROWS)

        /** A list that is handed over whole: nothing is on its way, and there is no more of it. */
        val ALL_THERE = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = false),
            prepend = LoadState.NotLoading(endOfPaginationReached = true),
            append = LoadState.NotLoading(endOfPaginationReached = true),
        )

        /**
         * How long a feed keeps reading after its screen stops looking (`030` #6).
         *
         * Five seconds, which is the usual figure for surviving a rotation, and a television does
         * not rotate. What it does is move between four tabs, and only the tab on screen is
         * composed — so a viewer who spent ten seconds in Movies and pressed back to Home paid for
         * the whole Movies query again, and a household switching profile paid for every tab.
         *
         * Five minutes is chosen against what is actually held: the rows a shelf screen keeps are
         * capped per category in SQL, so this is tens of tiles per tab rather than a catalogue.
         * The subscription still ends, so an app left in the background is not reading anything.
         */
        const val STOP_TIMEOUT_MILLIS = 5L * 60 * 1000
        const val SEARCH_DEBOUNCE_MILLIS = 120L

        /**
         * How far back "recently added" reaches: thirty days.
         *
         * A cap on age rather than only on count. Without it a service that added forty films
         * last March fills the row with them forever, and a tab that answers "what is new"
         * with last spring is answering a question nobody asked.
         */
        const val RECENT_WINDOW_MILLIS = 30L * 24 * 60 * 60 * 1000
        const val MAX_CONCURRENT_GUIDE_FETCHES = 3

        /**
         * How long the remembered suggestions row may grow to.
         *
         * It is appended to rather than replaced, so it needs a ceiling or a household that opens
         * the app every evening for a year has a row a thousand tiles long. Twenty is what the
         * scorer returns in one pass, which makes the cap "about one pass' worth of the best of
         * them" rather than a number chosen for its own sake.
         */
        const val SUGGESTION_ROW_LIMIT = 20

        /**
         * Four at a time against the metadata service.
         *
         * Higher than the guide limit because TMDB is a public API sized for this, where
         * the panel on the other end of a guide request is one user's subscription and the
         * thing this project keeps getting blocked by.
         */
        const val MAX_CONCURRENT_RATING_FETCHES = 4

        /** How long the remote rests on a title before the preview banner asks about its plot. */
        const val PREVIEW_SETTLE_MILLIS = 700L
        const val HERO_ITEM_COUNT = 5
    }
}
