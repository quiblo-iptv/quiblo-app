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

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.quiblo.core.common.releaseYear
import dev.quiblo.core.data.ChannelLogoRepository
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.GuideRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.data.TitleMetadataRepository
import dev.quiblo.core.data.WatchedRepository
import dev.quiblo.core.data.WatchedTitles
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.Programme
import dev.quiblo.core.model.active
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** The two lists My List holds. */
enum class MyListSection(@param:StringRes val labelRes: Int) {
    FAVOURITES(R.string.my_list_favourites),
    WATCHED(R.string.my_list_watched),
}

/** What is being looked at: which list, which kind of it, and what was typed. */
data class MyListFilter(
    val section: MyListSection = MyListSection.FAVOURITES,
    /** Null for everything. */
    val kind: MediaKind? = null,
    val query: String = "",
) {
    /** What the list can be narrowed to: on-demand films and series only (live channels live on the Live tab). */
    val kinds: List<MediaKind>
        get() = listOf(MediaKind.VOD, MediaKind.SERIES)
}

/** What an empty list says: how something gets onto it. */
@get:StringRes
val MyListFilter.emptyTextRes: Int
    get() = when (section) {
        MyListSection.WATCHED -> R.string.my_list_watched_empty
        MyListSection.FAVOURITES -> R.string.my_list_favourites_empty
    }

/** One thing kept. */
data class MyListTile(
    val channel: Channel,
    /** When it was seen, on either list, or null for something nobody has marked. */
    val watchedAtEpochMillis: Long?,
    /** The line under the name: what the list is *about*, which is not the same for the two. */
    val note: MyListNote?,
)

/** What a tile says under its name. */
sealed interface MyListNote {
    /** The day it was seen. */
    data class Seen(val atEpochMillis: Long) : MyListNote

    /** The year it came out, when the provider wrote one. */
    data class Year(val year: Int) : MyListNote

    /** What a favourite channel is showing now. */
    data class OnNow(val programme: Programme) : MyListNote
}

/** What a group of tiles is headed with. */
sealed interface MyListHeading {
    data class OfKind(val kind: MediaKind) : MyListHeading

    data class InMonth(val month: YearMonth) : MyListHeading
}

data class MyListGroup(val heading: MyListHeading, val tiles: List<MyListTile>)

/** What My List draws. */
data class MyListUiState(
    /** True until the first real answer arrives, as [BrowseUiState.isLoading] is. */
    val isLoading: Boolean = true,
    val hasSource: Boolean = false,
    val groups: List<MyListGroup> = emptyList(),
    /** See [BrowseUiState.ratings]. */
    val ratings: Map<String, Double> = emptyMap(),
    /** See [BrowseUiState.posters]. */
    val posters: Map<String, String> = emptyMap(),
) {
    /** Every tile in the order it is drawn, which is the order the remote's channel keys walk. */
    val channels: List<Channel> get() = groups.flatMap { group -> group.tiles.map { it.channel } }
}

/**
 * What one viewer keeps: what they want near, and what they have seen (`FEAT-054`).
 *
 * One tab and two lists. They are two answers and neither is part of the other, so a title can be on both, and
 * each list shows the other's mark on it.
 *
 * Shared by the phone and the television, which draw it in shapes of their own.
 */
@OptIn(ExperimentalCoroutinesApi::class)
// One collaborator for each thing a tile says: its name, its mark, its score and what is on.
@Suppress("LongParameterList")
class MyListViewModel(
    sourceRepository: SourceRepository,
    private val channelRepository: ChannelRepository,
    private val watched: WatchedRepository,
    guideRepository: GuideRepository,
    metadataRepository: TitleMetadataRepository,
    channelLogoRepository: ChannelLogoRepository,
    private val profileRepository: ProfileRepository,
    now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {

    private val guide = ChannelGuide(viewModelScope, guideRepository, now)
    private val artwork = TitleArtwork(viewModelScope, metadataRepository, channelLogoRepository)

    private val chosen = MutableStateFlow(MyListFilter())

    /**
     * What is being looked at.
     *
     * Beside [uiState] and not in it: a letter typed has to be in the field at once, and the list that answers
     * it is a query away.
     */
    val filter: StateFlow<MyListFilter> = chosen.asStateFlow()

    /** Whose list this is. The next viewer's opens as if nobody had been here (`BUG-107`). */
    private var viewer: Long = profileRepository.activeProfileId

    /** Whose list of which playlist is on the screen, once one is. See `BrowseViewModel`. */
    private var drawn: Pair<Long, Long>? = null

    init {
        // Read once, so the first posters already know whether there is anything to ask. See `BrowseViewModel`.
        viewModelScope.launch { metadataRepository.load() }
    }

    val uiState: StateFlow<MyListUiState> = combine(
        sourceRepository.observeSources().map { sources -> sources.active()?.id }.distinctUntilChanged(),
        profileRepository.activeProfile.map { it?.id ?: Profile.NONE_ID }.distinctUntilChanged(),
        ::Pair,
    ).flatMapLatest { (sourceId, profileId) ->
        if (profileId != viewer) {
            viewer = profileId
            chosen.value = MyListFilter()
        }
        if (sourceId == null) {
            flowOf(MyListUiState(isLoading = false))
        } else {
            listOn(sourceId)
                .onEach { drawn = profileId to sourceId }
                .onStart { if (drawn != profileId to sourceId) emit(MyListUiState(isLoading = true, hasSource = true)) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MyListUiState())

    private fun listOn(sourceId: Long): Flow<MyListUiState> {
        // Only the list being looked at is read, and the kind is not part of the question: a chip narrows what
        // is already there.
        val groups = chosen.map { it.section to it.query }.distinctUntilChanged()
            .flatMapLatest { (section, query) ->
                val tiles = when (section) {
                    MyListSection.FAVOURITES -> favourites(sourceId, query)
                    MyListSection.WATCHED -> seen(sourceId, query)
                }
                combine(tiles, chosen.map { it.kind }.distinctUntilChanged()) { all, kind ->
                    all.filter { kind == null || it.channel.kind == kind }.grouped(section)
                }
            }
        return combine(groups, artwork.ratings, artwork.posters) { found, ratings, posters ->
            MyListUiState(
                isLoading = false,
                hasSource = true,
                groups = found,
                ratings = ratings,
                posters = posters,
            )
        }
    }

    private fun favourites(sourceId: Long, query: String): Flow<List<MyListTile>> = combine(
        channelRepository.observeFavorites(sourceId, query),
        watched.observeAll(),
    ) { channels, seen ->
        channels
            .filter { it.kind != MediaKind.LIVE }
            .distinctBy { it.stableKey }
            .map { channel -> channel.asFavourite(seen) }
    }

    private fun Channel.asFavourite(seen: WatchedTitles): MyListTile = MyListTile(
        channel = this,
        watchedAtEpochMillis = seen.find(this)?.watchedAtEpochMillis,
        note = name.releaseYear()?.let(MyListNote::Year),
    )

    private fun seen(sourceId: Long, query: String): Flow<List<MyListTile>> =
        watched.observeList(sourceId).map { titles ->
            val trimmed = query.trim()
            titles
                .filter { it.channel.kind != MediaKind.LIVE }
                .filter { trimmed.isEmpty() || it.channel.name.contains(trimmed, ignoreCase = true) }
                .map {
                    MyListTile(
                        channel = it.channel,
                        watchedAtEpochMillis = it.watchedAtEpochMillis,
                        note = MyListNote.Seen(it.watchedAtEpochMillis),
                    )
                }
        }

    /** Favourites by what they are; what has been seen by when, latest first, as it arrives. */
    private fun List<MyListTile>.grouped(section: MyListSection): List<MyListGroup> = when (section) {
        MyListSection.FAVOURITES -> MyListFilter(section).kinds.mapNotNull { kind ->
            filter { it.channel.kind == kind }.takeIf { it.isNotEmpty() }
                ?.let { MyListGroup(MyListHeading.OfKind(kind), it) }
        }
        MyListSection.WATCHED -> groupBy { tile ->
            YearMonth.from(Instant.ofEpochMilli(tile.watchedAtEpochMillis ?: 0L).atZone(zone()))
        }.map { (month, tiles) -> MyListGroup(MyListHeading.InMonth(month), tiles) }
    }

    /** The other list, from its beginning: what was typed and picked was about the one being left. */
    fun show(section: MyListSection) =
        chosen.update { if (it.section == section) it else MyListFilter(section = section) }

    fun narrowTo(kind: MediaKind?) = chosen.update { it.copy(kind = kind) }

    fun search(text: String) = chosen.update { it.copy(query = text) }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch { channelRepository.toggleFavorite(channel) }
    }

    /**
     * A tile came into view and the list has stopped.
     *
     * A channel's programme is asked for here, where the catalogue's grid does not ask: this list shows it, and
     * is as long as somebody made it by hand.
     */
    fun onTileVisible(channel: Channel) {
        artwork.onVisible(channel)
        guide.onVisible(channel)
    }

    /** See [ChannelGuide.nowNext]. */
    fun nowNextFor(channel: Channel): Flow<List<Programme>> = guide.nowNext(channel)

    /** See [ChannelGuide.schedule]. */
    fun scheduleFor(channel: Channel): Flow<List<Programme>> = guide.schedule(channel)

    /** See [ChannelGuide.requestFull]. */
    fun requestFullGuide(channel: Channel) = guide.requestFull(channel)

    private companion object {
        /** As long as the catalogue's own. See `BrowseViewModel`. */
        const val STOP_TIMEOUT_MILLIS = 5L * 60 * 1000
    }
}
