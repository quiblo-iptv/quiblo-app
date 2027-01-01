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

package dev.quiblo.feature.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.ChannelArtCard
import dev.quiblo.feature.browse.GuideSheet
import dev.quiblo.feature.browse.MyListFilter
import dev.quiblo.feature.browse.MyListNote
import dev.quiblo.feature.browse.MyListSection
import dev.quiblo.feature.browse.MyListTile
import dev.quiblo.feature.browse.MyListUiState
import dev.quiblo.feature.browse.MyListViewModel
import dev.quiblo.feature.browse.emptyTextRes
import dev.quiblo.feature.browse.label
import dev.quiblo.feature.browse.labelRes
import dev.quiblo.feature.browse.watchedNote
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import org.koin.androidx.compose.koinViewModel
import dev.quiblo.feature.browse.R as BrowseR

/**
 * My List: what this viewer wants near, and what they have seen (`FEAT-054`).
 *
 * One tab with two lists under it, drawn as the television draws them: a switch between the two, a few words
 * to narrow either, and posters under headings.
 */
@Composable
fun MyListScreen(
    /** Opens one thing, and says which of the two lists it was opened from. */
    onOpen: (Channel, MyListSection) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyListViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    var guideFor: Channel? by remember { mutableStateOf(null) }

    Column(modifier = modifier.fillMaxSize()) {
        TitleAndSearch(query = filter.query, onQueryChange = viewModel::search)
        SectionSwitch(shown = filter.section, onShow = viewModel::show)
        KindChips(filter = filter, onPick = viewModel::narrowTo)

        when {
            state.isLoading -> Centred { CircularProgressIndicator() }

            !state.hasSource -> CentredText(stringResource(BrowseR.string.browse_no_source))

            state.groups.isEmpty() -> CentredText(
                stringResource(
                    if (filter.query.isNotBlank()) BrowseR.string.browse_no_results else filter.emptyTextRes,
                ),
            )

            else -> MyListGrid(
                state = state,
                // A list of its own to scroll, so the other one does not open halfway down.
                gridState = rememberSaveable(filter.section, saver = LazyGridState.Saver) { LazyGridState() },
                onOpen = { onOpen(it, filter.section) },
                onShowGuide = { guideFor = it },
                onToggleFavorite = viewModel::toggleFavorite,
                onVisible = viewModel::onTileVisible,
            )
        }
    }

    guideFor?.let { channel ->
        GuideSheet(
            channel = channel,
            nowNext = remember(channel.stableKey) { viewModel.nowNextFor(channel) },
            schedule = remember(channel.stableKey) { viewModel.scheduleFor(channel) },
            onOpen = { viewModel.requestFullGuide(channel) },
            onDismiss = { guideFor = null },
        )
    }
}

/** The tab's name, and the field that takes its place. The height is the same with either. */
@Composable
private fun TitleAndSearch(query: String, onQueryChange: (String) -> Unit) {
    var isSearching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val fieldFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HEADER_HEIGHT)
            .padding(start = EDGE, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSearching) {
            LaunchedEffect(Unit) { fieldFocus.requestFocus() }
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                shape = CircleShape,
                placeholder = { Text(stringResource(BrowseR.string.browse_search)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                leadingIcon = {
                    IconButton(
                        onClick = {
                            onQueryChange("")
                            isSearching = false
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(BrowseR.string.browse_close_search),
                        )
                    }
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(BrowseR.string.browse_search_clear),
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = EDGE - 4.dp)
                    .focusRequester(fieldFocus),
            )
        } else {
            Text(
                text = stringResource(BrowseR.string.my_list),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            IconButton(onClick = { isSearching = true }) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(BrowseR.string.browse_search),
                )
            }
        }
    }
}

/** Favourites or Watched: one pill, half of it filled. */
@Composable
private fun SectionSwitch(shown: MyListSection, onShow: (MyListSection) -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = EDGE, vertical = 8.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = TRACK_ALPHA))
            .selectableGroup(),
    ) {
        MyListSection.entries.forEach { section ->
            Pill(
                label = stringResource(section.labelRes),
                isSelected = section == shown,
                onClick = { onShow(section) },
                idle = Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = TOUCH_TARGET),
            )
        }
    }
}

@Composable
private fun KindChips(filter: MyListFilter, onPick: (MediaKind?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = EDGE)
            .padding(bottom = 8.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (listOf<MediaKind?>(null) + filter.kinds).forEach { kind ->
            Pill(
                label = stringResource(kind?.labelRes ?: BrowseR.string.my_list_all),
                isSelected = kind == filter.kind,
                onClick = { onPick(kind) },
                idle = MaterialTheme.colorScheme.onBackground.copy(alpha = TRACK_ALPHA),
                modifier = Modifier.heightIn(min = CHIP_HEIGHT),
            )
        }
    }
}

/** A word that is either the one chosen, in the page's own ink, or one that could be. */
@Composable
private fun Pill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    idle: Color,
    modifier: Modifier = Modifier,
) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(if (isSelected) ink else idle)
            .selectable(selected = isSelected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) MaterialTheme.colorScheme.background else ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
@Suppress("LongParameterList") // What can be done with a tile, one parameter each.
private fun MyListGrid(
    state: MyListUiState,
    gridState: LazyGridState,
    onOpen: (Channel) -> Unit,
    onShowGuide: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onVisible: (Channel) -> Unit,
) {
    AskForWhatIsInView(state, gridState, onVisible)

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 104.dp),
        contentPadding = PaddingValues(start = EDGE, end = EDGE, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.groups.forEach { group ->
            item(key = group.heading.toString(), span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = group.heading.label(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .semantics { heading() },
                )
            }
            items(items = group.tiles, key = { it.channel.id }) { tile ->
                val channel = tile.channel
                ChannelArtCard(
                    channel = channel,
                    rating = state.ratings[channel.stableKey],
                    fallbackPosterUrl = state.posters[channel.stableKey],
                    onClick = { onOpen(channel) },
                    // What a channel has instead of a page. The catalogue's list keeps it here too.
                    onLongClick = if (channel.kind == MediaKind.LIVE) {
                        { onShowGuide(channel) }
                    } else {
                        null
                    },
                    onToggleFavorite = { onToggleFavorite(channel) },
                    note = tile.note?.text(),
                    isSeen = tile.isSeenHere(),
                )
            }
        }
    }
}

/** The eye goes on a favourite. In Watched every tile has been seen, and the heading has said so. */
private fun MyListTile.isSeenHere(): Boolean = watchedAtEpochMillis != null && note !is MyListNote.Seen

@Composable
private fun MyListNote.text(): String = when (this) {
    is MyListNote.Seen -> watchedNote(atEpochMillis)
    is MyListNote.Year -> year.toString()
    is MyListNote.OnNow -> programme.title
}

/**
 * Asks for the covers and the programmes of what is on screen, once it has stopped moving.
 *
 * The rule the catalogue has and for its reason: a fling passes hundreds of tiles nobody read.
 */
@Composable
private fun AskForWhatIsInView(state: MyListUiState, gridState: LazyGridState, onVisible: (Channel) -> Unit) {
    LaunchedEffect(gridState, state.groups) {
        val byId = state.channels.associateBy { it.id }
        snapshotFlow {
            if (gridState.isScrollInProgress) null else gridState.layoutInfo.visibleItemsInfo.map { it.key }
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { keys -> keys.forEach { key -> byId[key]?.let(onVisible) } }
    }
}

@Composable
private fun Centred(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun CentredText(text: String) = Centred {
    Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

/** The screen's own margin, which its grid and its rows share. */
private val EDGE = 16.dp

/** As tall as the search field, so that opening it moves nothing under it. */
private val HEADER_HEIGHT = 64.dp
private val TOUCH_TARGET = 48.dp
private val CHIP_HEIGHT = 40.dp
private const val TRACK_ALPHA = 0.1f
