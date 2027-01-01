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

package dev.quiblo.tv.ui.mylist

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.feature.browse.MyListFilter
import dev.quiblo.feature.browse.MyListGroup
import dev.quiblo.feature.browse.MyListNote
import dev.quiblo.feature.browse.MyListSection
import dev.quiblo.feature.browse.MyListTile
import dev.quiblo.feature.browse.MyListUiState
import dev.quiblo.feature.browse.MyListViewModel
import dev.quiblo.feature.browse.emptyTextRes
import dev.quiblo.feature.browse.label
import dev.quiblo.feature.browse.labelRes
import dev.quiblo.feature.browse.watchedNote
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.browse.TvCategoryList
import dev.quiblo.tv.ui.browse.TvCategoryRow
import dev.quiblo.tv.ui.browse.TvRowItem
import dev.quiblo.tv.ui.browse.TvTileMark
import dev.quiblo.tv.ui.browse.posterWidthFor
import dev.quiblo.tv.ui.common.AmbientRequest
import dev.quiblo.tv.ui.common.LocalAmbientSink
import dev.quiblo.tv.ui.common.TvChip
import org.koin.androidx.compose.koinViewModel
import dev.quiblo.feature.browse.R as BrowseR

/**
 * My List: what the viewer keeps near, and what they have seen (`FEAT-054`).
 *
 * The phone's `MyListScreen`, over the same view model, laid out for a remote. A row per month or per kind
 * rather than one grid, because walking down a grid passes every poster on the way, and the rows are
 * [TvCategoryList]'s for the reason the search results are: a second row is a second place for #008.
 */
@Composable
fun TvMyListScreen(
    /** Hands over the whole list, so a channel opened from it has the others to zap through. */
    onOpen: (List<Channel>, Int, MyListSection) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MyListViewModel = koinViewModel(key = "tv-my-list"),
) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Whatever film the last tab was lit by is not on this one. See the same line in `TvSearchScreen`.
    val ambientSink = LocalAmbientSink.current
    LaunchedEffect(Unit) { ambientSink(AmbientRequest.Drift) }

    Column(modifier = modifier.fillMaxSize()) {
        MyListChips(filter = filter, onSection = viewModel::show, onKind = viewModel::narrowTo)
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                !state.hasSource -> Message(stringResource(R.string.tv_no_source))
                state.groups.isEmpty() -> Message(stringResource(filter.emptyTextRes))
                else -> MyListRows(
                    state = state,
                    section = filter.section,
                    onVisible = viewModel::onTileVisible,
                    onOpen = { index -> onOpen(state.channels, index, filter.section) },
                )
            }
        }
    }
}

/**
 * Which list, and which of it, on one line under the bar.
 *
 * Two questions and one row, with a rule between them: a second row of chips is a poster's worth of height that
 * the rows below do not have.
 */
@Composable
private fun MyListChips(filter: MyListFilter, onSection: (MyListSection) -> Unit, onKind: (MediaKind?) -> Unit) {
    val onScreen = remember { FocusRequester() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            // The whole width, so that it is above every poster and not only above the ones under the chips.
            .fillMaxWidth()
            .padding(top = 8.dp)
            // On the list that is on screen, from above and from below. The nearest chip to the middle of the
            // bar is a kind, and the nearest to the third poster is another.
            .focusProperties { onEnter = { onScreen.requestFocus() } }
            .focusGroup(),
    ) {
        MyListSection.entries.forEach { section ->
            TvChip(
                label = stringResource(section.labelRes),
                isSelected = section == filter.section,
                onClick = { onSection(section) },
                modifier = if (section == filter.section) Modifier.focusRequester(onScreen) else Modifier,
            )
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .width(1.dp)
                .height(24.dp)
                .background(Color.White.copy(alpha = 0.25f)),
        )
        TvChip(
            label = stringResource(BrowseR.string.my_list_all),
            isSelected = filter.kind == null,
            onClick = { onKind(null) },
        )
        filter.kinds.forEach { kind ->
            TvChip(
                label = stringResource(kind.labelRes),
                isSelected = filter.kind == kind,
                onClick = { onKind(kind) },
            )
        }
    }
}

@Composable
private fun MyListRows(
    state: MyListUiState,
    section: MyListSection,
    onVisible: (Channel) -> Unit,
    onOpen: (Int) -> Unit,
) {
    val before = state.groups.runningFold(0) { passed, group -> passed + group.tiles.size }
    val rows = state.groups.mapIndexed { index, group -> group.asRow(section, startsAt = before[index]) }

    // Sized from the room the chips have left. See `posterWidthFor`.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        TvCategoryList(
            rows = rows,
            ratings = state.ratings,
            posters = state.posters,
            onVisible = onVisible,
            onItemClick = { onOpen(it.flatIndex) },
            posterWidth = posterWidthFor(maxHeight, hasCaptions = true),
        )
    }
}

@Composable
private fun MyListGroup.asRow(section: MyListSection, startsAt: Int) = TvCategoryRow(
    title = heading.label(),
    items = tiles.mapIndexed { index, tile ->
        TvRowItem(
            channel = tile.channel,
            flatIndex = startsAt + index,
            // Never null, so the line is kept before what is on a channel has been answered for.
            caption = tile.note?.text().orEmpty(),
            mark = tile.markIn(section),
        )
    },
)

@Composable
private fun MyListNote.text(): String = when (this) {
    is MyListNote.Seen -> watchedNote(atEpochMillis)
    is MyListNote.Year -> year.toString()
    is MyListNote.OnNow -> programme.title
}

private fun MyListTile.markIn(section: MyListSection): TvTileMark? = when (section) {
    MyListSection.FAVOURITES -> TvTileMark.SEEN.takeIf { watchedAtEpochMillis != null }
    MyListSection.WATCHED -> TvTileMark.FAVOURITE.takeIf { channel.isFavorite }
}

@Composable
private fun Message(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
    }
}
