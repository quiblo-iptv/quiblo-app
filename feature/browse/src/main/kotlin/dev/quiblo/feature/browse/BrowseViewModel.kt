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
import androidx.paging.map
import dev.quiblo.core.data.CategoryRepository
import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.FeedRowCacheRepository
import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.PopularEntry
import dev.quiblo.core.data.PopularTitlesRepository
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
    /**
     * How many favourites there are to list on their own, or null on a screen that has no such list.
     *
     * Only Live has one (`BUG-147`). Films and series are kept in My List, which has no channels in it.
     */
    val favouriteCount: Int? = null,
    /** Whether the favourites are what is on the screen, in place of everything or a category. */
    val showsFavourites: Boolean = false,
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
     * Empty for Live: a channel is not something anyone continues.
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
    /**
     * What Quiblo can offer to pick here: films, series, both, or nothing (`FEAT-055`).
     *
     * Only [BrowseScope.FOR_YOU] fills it. Read from the catalogue and not from the rows above, because a
     * provider that added no series this month still has four thousand of them.
     */
    val pickKinds: List<MediaKind> = emptyList(),
) {
    /** Whether the favourites are worth a way in on a list that has no categories to choose from. */
    val hasFavouritesToShow: Boolean get() = showsFavourites || (favouriteCount ?: 0) > 0
}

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
 * have made "category rows and recently added at once" a state the type allowed and every reader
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
 * The two travel together everywhere — a screen is Movies, or it is Recently Added — so they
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
 * Drives Live, Movies, Series, Home and Recently Added.
 *
 * One implementation rather than five, parameterised by [feed]. What a viewer keeps is not one of them: it
 * is a list with sections, and [MyListViewModel] drives that. The screens differ in what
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
    guideRepository: GuideRepository,
    private val metadataRepository: TitleMetadataRepository,
    private val historyRepository: WatchHistoryRepository,
    channelLogoRepository: ChannelLogoRepository,
    private val popularTitles: PopularTitlesRepository,
    private val recommendations: RecommendationRepository,
    private val feedRowCache: FeedRowCacheRepository,
    private val playerSettings: PlayerSettingsRepository,
    private val profileRepository: ProfileRepository,
    /** Injected like every repository's, rather than read off the wall clock inline. */
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    /** What is on now, and the sheet about one channel. */
    private val guide = ChannelGuide(viewModelScope, guideRepository, now)

    /** Scores and covers for the tiles that have been on screen. */
    private val artwork = TitleArtwork(viewModelScope, metadataRepository, channelLogoRepository)

    private val heroItems = MutableStateFlow<List<HeroItem>>(emptyList())
    private var heroJob: Job? = null

    /** Whose choices this holds. See [startAgainFor]. */
    private var viewer: Long = profileRepository.activeProfileId

    /** Whose feed of which playlist is on the screen, once one is. */
    private var drawn: Pair<Long, Long>? = null

    private val home = HomeParts()

    init {
        // Reads the stored key once, so the first posters on screen already know whether
        // there is anything to ask. [requestPreview] samples `isEnabled` synchronously and has
        // no way to wait; [popularFor] does wait, and calls this itself rather than trusting
        // this launch to have finished — the two are not the same guarantee.
        viewModelScope.launch { metadataRepository.load() }
    }

    private val shelf = MutableStateFlow(Shelf())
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
                //
                // Only for somebody who has nothing in front of them. A tab that is come back to is showing what
                // it showed, and goes on showing it until there is something newer to put there.
                else -> feedFor(sourceId)
                    .onEach { if (!it.isLoading) drawn = profileId to sourceId }
                    .onStart {
                        if (drawn != profileId to sourceId) emit(BrowseUiState(isLoading = true, hasSource = true))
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
        home.forget()
        shelf.value = Shelf()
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

    /** What this viewer keeps, by identity: for the rows below, and for a screen that holds on to one of them. */
    val favouriteKeys: Flow<Set<String>> = activeSourceId.flatMapLatest { active ->
        (active as? ActiveSource.Resolved)?.id?.let(channelRepository::observeFavoriteKeys) ?: flowOf(emptySet())
    }.distinctUntilChanged()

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
     * Only [BrowseScope.CATALOGUE] is paged from the database. Recently Added
     * is already capped, and the television's poster grid groups its whole answer — neither is a list
     * long enough to page, and one of them cannot be paged at all. They arrive here as one page of
     * [listedItems] instead (#91): a screen that draws this stream and nothing else was once handed an
     * empty one, and that is how a favourite was saved and never shown.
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
                shelf,
                query.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
            ) { active, chosen, searchText -> Triple(active, chosen, searchText) }
                .flatMapLatest { (active, chosen, searchText) ->
                    val sourceId = (active as? ActiveSource.Resolved)?.id
                        ?: return@flatMapLatest flowOf(PagingData.empty())
                    channelRepository.pagedBrowse(
                        sourceId = sourceId,
                        kind = feed.kind,
                        groupTitle = chosen.category,
                        query = searchText,
                        favoritesOnly = chosen.isFavourites,
                    )
                }
                .cachedIn(viewModelScope)
                .withHearts()
        }

    /**
     * The hearts, put on a list that was read without them.
     *
     * After `cachedIn`, so that pressing one redraws the rows that are loaded and reads none of them again.
     */
    private fun Flow<PagingData<Channel>>.withHearts(): Flow<PagingData<Channel>> =
        combine(favouriteKeys) { page, keys ->
            page.map { channel ->
                val isFavourite = channel.stableKey in keys
                if (channel.isFavorite == isFavourite) channel else channel.copy(isFavorite = isFavourite)
            }
        }

    private fun feedFor(sourceId: Long): Flow<BrowseUiState> =
        if (feed.scope == BrowseScope.FOR_YOU) homeFor(sourceId) else listFor(sourceId)

    /**
     * Home, whose parts have nothing to do with one another.
     *
     * They used to be one answer: the page waited for the last of them, and the last of them waits for somebody
     * else's server and then for arithmetic over a whole catalogue. Each is now worked out by itself, shows what it
     * showed the last time until it is ready, and replaces that and nothing else on the page.
     */
    private fun homeFor(sourceId: Long): Flow<BrowseUiState> = combine(
        combine(
            home.recent.before(sourceId, recentlyAdded(sourceId)),
            home.kinds.before(sourceId, channelRepository.observeTitleKinds(sourceId)),
            home.history.before(sourceId, historyFor(sourceId)),
            home.popular.before(sourceId, popularFor(sourceId)),
            // What was answered for meanwhile is left out of what is remembered as well.
            combine(home.suggested.before(sourceId, suggestedFor(sourceId)), recommendations.observeDismissed()) {
                    rows, dismissed ->
                rows?.without(dismissed)
            },
            ::HomePage,
        ),
        heroFor(sourceId),
        combine(artwork.ratings, artwork.posters, ::Pair),
    ) { page, hero, (scores, art) ->
        val recent = page.recent?.items.orEmpty()
        val extras = page.popular.orEmpty() + page.suggested.orEmpty()
        if (hero.isEmpty() && (recent.isNotEmpty() || extras.isNotEmpty())) refreshHeroItems(recent, extras)
        BrowseUiState(
            isLoading = page.isLoading,
            hasSource = true,
            items = recent,
            orderedByDate = page.recent?.orderedByDate ?: true,
            ratings = scores,
            posters = art,
            history = page.history.orEmpty(),
            extraRows = extras,
            heroItems = hero,
            pickKinds = page.kinds.orEmpty(),
        )
    }

    /** What each part of Home has to show, or null for one that has not said yet. */
    private data class HomePage(
        val recent: BrowseRows?,
        val kinds: List<MediaKind>?,
        val history: List<HistoryEntry>?,
        val popular: List<FeedRow>?,
        val suggested: List<FeedRow>?,
    ) {
        /**
         * Whether it is too soon to draw.
         *
         * Everything that stands above the newest titles is either remembered or a small read, and is waited for:
         * a page that grew from the top would move under the remote. The newest titles are a search through the
         * catalogue, and are only waited for when there is nothing else, so as not to say that there is nothing.
         */
        val isLoading: Boolean
            get() = kinds == null || history == null || popular == null || suggested == null ||
                (recent == null && listOf(kinds, history, popular, suggested).all { it.isEmpty() })
    }

    /** What each part of Home last had to show, for as long as this lives and the same viewer is watching. */
    private class HomeParts {
        val recent = Kept<BrowseRows>()
        val kinds = Kept<List<MediaKind>>()
        val history = Kept<List<HistoryEntry>>()
        val popular = Kept<List<FeedRow>>()
        val suggested = Kept<List<FeedRow>>()

        fun forget() = listOf(recent, kinds, history, popular, suggested).forEach { it.forget() }
    }

    /** The last thing one part of Home had to show, and the playlist it was about. */
    private class Kept<T : Any> {
        private var last: Pair<Long, T>? = null

        fun forget() {
            last = null
        }

        /** [fresh], after what there was before it, or after a null that says there was nothing. */
        fun before(sourceId: Long, fresh: Flow<T>): Flow<T?> = flow {
            emit(last?.takeIf { it.first == sourceId }?.second)
            emitAll(fresh.onEach { last = sourceId to it })
        }
    }

    private fun recentlyAdded(sourceId: Long): Flow<BrowseRows> = channelRepository.observeRecentlyAdded(
        sourceId = sourceId,
        limit = feed.recentLimit,
        sinceEpochMillis = now() - RECENT_WINDOW_MILLIS,
    ).map { BrowseRows(it.items, orderedByDate = it.orderedByDate) }

    private fun listFor(sourceId: Long): Flow<BrowseUiState> = combine(
        // A chosen category can go while it is chosen: collapsed or hidden in Settings, or dropped by the
        // provider. The list stayed filtered by it, and on both apps the control that would have
        // cleared it had gone with the category (`BUG-107`). Cleared at its one source, because the
        // paged list reads that and not this.
        categoriesFor(sourceId).onEach { categories ->
            shelf.update { chosen ->
                if (chosen.category == null || categories.any { it.title == chosen.category }) chosen else Shelf()
            }
        },
        shelf,
        // Debounced so a fast typist does not issue a query per keystroke. Short enough
        // to stay well inside the 200ms budget in AC-FAV-05.
        query.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
    ) { categories, chosen, searchText ->
        Triple(categories, chosen, searchText)
    }.flatMapLatest { (categories, chosen, searchText) ->
        val rows = when (feed.scope) {
            // No search term: this feed has no field to type one into, and applying the one
            // left over from another screen would silently filter a list the viewer never
            // asked to filter.
            BrowseScope.RECENTLY_ADDED -> recentlyAdded(sourceId)

            BrowseScope.CATEGORY_ROWS ->
                channelRepository.observeCategoryRows(sourceId, feed.kind, searchText).map(::BrowseRows)

            // Paged, and therefore not here. `pagedItems` carries the rows; this scope's `items`
            // stays empty rather than holding a second unpaged copy of the same query, which
            // would be the whole cost this scope exists to have removed.
            //
            // Home is not a list. See [homeFor].
            BrowseScope.CATALOGUE, BrowseScope.FOR_YOU -> flowOf(BrowseRows(emptyList()))
        }
        combine(
            rows,
            guideFor(sourceId),
            combine(artwork.ratings, artwork.posters, ::Pair),
            historyFor(sourceId),
            favouriteCountFor(sourceId),
        ) { list, guide, (scores, art), history, favourites ->
            BrowseUiState(
                isLoading = false,
                hasSource = true,
                categories = categories,
                selectedCategory = chosen.category,
                favouriteCount = favourites,
                showsFavourites = chosen.isFavourites,
                items = list.items,
                orderedByDate = list.orderedByDate,
                query = searchText,
                nowPlaying = guide.nowPlaying,
                guideOutcome = guide.outcome,
                ratings = scores,
                posters = art,
                history = history,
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
     */
    private fun heroFor(sourceId: Long): Flow<List<HeroItem>> =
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

    /**
     * What people are watching: last week's list at once, and today's when it has been fetched.
     *
     * Not subscribed to the catalogue, and neither is [suggestedFor]. Neither is a live view of anything: the
     * popular list changes weekly, and the suggestions are arithmetic over a history that only moves when
     * something is watched, which is not while this screen is open.
     *
     * **Keyed on the metadata key, and nothing is fetched until that key is known.** This is the
     * defect the shape exists for. The popular row cannot be fetched without the key, the key
     * lives in an encrypted store, and reading it is a `MasterKey` build plus a keystore round
     * trip — so a build that merely *sampled* `apiKey.value` lost a race it was never told it
     * was in, read null, skipped the fetch, and left the row empty for the life of the screen
     * with nothing to ask again. Awaiting [TitleMetadataRepository.load] removes the race;
     * keying on the value afterwards is what makes a key pasted into Settings mid-session fill
     * the row rather than wait for a relaunch.
     *
     * Nothing here fails loudly. A refusal, a missing key or an unscanned catalogue all produce
     * an empty list, and an empty row is not drawn at all.
     */
    private fun popularFor(sourceId: Long): Flow<List<FeedRow>> = flow {
        emit(rememberedRows(sourceId) { it.isRanked })
        metadataRepository.load()
        // No `distinctUntilChanged`: `apiKey` is a StateFlow and already conflates.
        emitAll(metadataRepository.apiKey.map { popularRows(sourceId) })
    }

    /** What this viewer may like: as it was last worked out, and then as it works out now. Nobody is asked for it. */
    private fun suggestedFor(sourceId: Long): Flow<List<FeedRow>> = flow {
        emit(rememberedRows(sourceId) { !it.isRanked })
        emit(suggestedRows(sourceId))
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
    private suspend fun rememberedRows(sourceId: Long, isWanted: (FeedRowId) -> Boolean): List<FeedRow> {
        val cached = feedRowCache.cached(sourceId).filterKeys(isWanted)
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

    private suspend fun popularRows(sourceId: Long): List<FeedRow> {
        val popular = popularTitles.popular(sourceId)
        val byId = channelsById(popular.mapNotNull { it.channelId })

        // A title the provider carries but the script filter has removed comes back from
        // `channelsByIds` as nothing at all, and is drawn as unavailable — which it is, to this
        // viewer, for as long as they have hidden its writing system.
        val rows = POPULAR_ROWS.mapNotNull { (rowId, kind) ->
            val items = popular.filter { it.kind == kind }.map { entry ->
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
            FeedRow(rowId, items).takeIf { items.isNotEmpty() }
        }
        requestArtwork(rows)
        rememberPopular(sourceId, popular, byId)
        return rows
    }

    private suspend fun suggestedRows(sourceId: Long): List<FeedRow> {
        val suggestions = recommendations.suggestions(sourceId)
        val byId = channelsById(suggestions.map { it.channelId })
        val items = suggestions.mapNotNull { suggestion ->
            byId[suggestion.channelId]?.let { FeedRowItem.Playable(channel = it, caption = suggestion.becauseOf) }
        }
        val rows = if (items.isEmpty()) emptyList() else listOf(FeedRow(FeedRowId.YOU_MAY_LIKE, items))
        requestArtwork(rows)
        rememberSuggestions(sourceId, suggestions, byId)
        return rows
    }

    private suspend fun channelsById(ids: List<Long>): Map<Long, Channel> =
        if (ids.isEmpty()) emptyMap() else channelRepository.channelsByIds(ids.distinct()).associateBy { it.id }

    /**
     * Artwork for anything the provider gave none for, exactly as the poster grid asks for it. Without this a
     * suggestion row on a catalogue with no covers is grey rectangles. An unavailable tile is not asked about: it
     * already carries the artwork the list it came from supplied, and there is no catalogue row to look one up for.
     */
    private fun requestArtwork(rows: List<FeedRow>) = rows.flatMap { it.items }
        .filterIsInstance<FeedRowItem.Playable>()
        .forEach { artwork.request(it.channel.stableKey, it.channel.name, it.channel.kind) }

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
    private suspend fun rememberPopular(sourceId: Long, popular: List<PopularEntry>, byId: Map<Long, Channel>) {
        POPULAR_ROWS.forEach { (rowId, kind) ->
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
    }

    /** See [rememberPopular], which says how the two differ. */
    private suspend fun rememberSuggestions(
        sourceId: Long,
        suggestions: List<Suggestion>,
        byId: Map<Long, Channel>,
    ) {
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
    private data class BrowseRows(
        val items: List<Channel>,
        val orderedByDate: Boolean = true,
    )

    /**
     * The provider's categories, for the two feeds that show them.
     *
     * The phone's catalogue draws them as a filter rail; the television's poster grid draws one
     * row per category and reads this for their *order*, which is the provider's and cannot be
     * recovered from the items. Recently Added is a single list with no rail, and
     * was subscribing to a query whose every answer it threw away at the state boundary.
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
     * The same reasoning as [historyFor] immediately below, in the other direction: each
     * feed subscribes to what it can display and to nothing else.
     */
    private fun guideFor(sourceId: Long): Flow<GuideFeed> =
        if (feed.kind == MediaKind.LIVE) {
            combine(guide.observeNowPlaying(sourceId), guide.outcome, ::GuideFeed)
        } else {
            flowOf(GuideFeed())
        }

    /** Nothing for films and series, whose favourites are in My List. */
    private fun favouriteCountFor(sourceId: Long): Flow<Int?> =
        if (feed.kind == MediaKind.LIVE && feed.scope == BrowseScope.CATALOGUE) {
            channelRepository.observeFavoriteCount(sourceId, feed.kind)
        } else {
            flowOf(null)
        }

    /** What part of a list is on the screen: a category, the viewer's favourites, or neither, which is all of it. */
    private data class Shelf(val category: String? = null, val isFavourites: Boolean = false)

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
     * The "continue watching" feed for this screen.
     *
     * Nothing for Live, which records no position. Nothing for Recently Added either: it
     * answers what the provider has just put on, and what the viewer was halfway through is
     * the opposite of new.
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
                    .forEach { artwork.request(it.titleKey, it.title, it.kind) }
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

    /** A row scrolled into view and the list has stopped. See [ChannelGuide.onVisible]. */
    fun onRowVisible(channel: Channel) {
        if (channel.kind != MediaKind.LIVE) return
        artwork.requestLogo(channel)
        guide.onVisible(channel)
    }

    /**
     * A poster came into view, and only from a poster grid.
     *
     * Separate from [onRowVisible] rather than folded into it, because the two prefetch
     * different things for different reasons: a list row displays a guide entry and a
     * poster displays a score, and a list row showing a film has no use for either.
     */
    fun onPosterVisible(channel: Channel) = artwork.onVisible(channel)

    /** What the preview banner over a catalogue says about the title the remote is resting on. */
    fun titlePreview(channel: Channel): Flow<TitleMetadata?> = artwork.preview(channel)

    /** Now and next for one channel, for the detail sheet (AC-EPG-02). */
    fun nowNextFor(channel: Channel): Flow<List<Programme>> = guide.nowNext(channel)

    /** Everything stored for one channel across the window a timeline draws (INC-F4). */
    fun scheduleFor(channel: Channel): Flow<List<Programme>> = guide.schedule(channel)

    /** Asks the panel for the whole listing, on an explicit request from the viewer (INC-F4). */
    fun requestFullGuide(channel: Channel) = guide.requestFull(channel)

    fun selectCategory(groupTitle: String?) {
        shelf.value = Shelf(category = groupTitle)
    }

    /** Shows the viewer's own channels in place of a category. */
    fun selectFavourites() {
        shelf.value = Shelf(isFavourites = true)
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

        val POPULAR_ROWS = listOf(
            FeedRowId.POPULAR_MOVIES to MediaKind.VOD,
            FeedRowId.POPULAR_SERIES to MediaKind.SERIES,
        )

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

        /**
         * How long the remembered suggestions row may grow to.
         *
         * It is appended to rather than replaced, so it needs a ceiling or a household that opens
         * the app every evening for a year has a row a thousand tiles long. Twenty is what the
         * scorer returns in one pass, which makes the cap "about one pass' worth of the best of
         * them" rather than a number chosen for its own sake.
         */
        const val SUGGESTION_ROW_LIMIT = 20

        const val HERO_ITEM_COUNT = 5
    }
}
