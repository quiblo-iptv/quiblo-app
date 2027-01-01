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

package dev.quiblo.tv.ui.pick

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.feature.browse.PickUiState
import dev.quiblo.feature.browse.label
import dev.quiblo.feature.browse.labelRes
import dev.quiblo.tv.ui.common.TvChip
import dev.quiblo.tv.ui.common.TvFocusRow
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.feature.browse.R as BrowseR

/** Films or series, and what they are drawn from: two lines above the card, and one press up from it. */
@Composable
@Suppress("LongParameterList") // Each thing that can be pressed in the two lines, and where the remote goes in them.
internal fun TvPickChips(
    state: PickUiState,
    chosenSource: FocusRequester,
    allCategories: FocusRequester,
    onShow: (MediaKind) -> Unit,
    onDrawFrom: (PickFrom) -> Unit,
    onOpenList: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.focusGroup()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(BrowseR.string.pick_title),
                color = Color.White,
                fontFamily = QuibloDisplayFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                modifier = Modifier
                    .padding(end = 16.dp)
                    .semantics { heading() },
            )
            listOf(MediaKind.VOD, MediaKind.SERIES).forEach { kind ->
                TvChip(
                    label = stringResource(kind.labelRes),
                    isSelected = kind == state.kind,
                    onClick = { onShow(kind) },
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                // Down is the card's from every chip. What is nearest under the first of them is the card's text,
                // which takes no remote, and the press went nowhere.
                .onPreviewKeyEvent { event ->
                    if (event.key != Key.DirectionDown) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) onLeave()
                    true
                }
                .horizontalScroll(rememberScrollState()),
        ) {
            state.shortcuts.forEach { from ->
                TvChip(
                    label = from.label(state.categories),
                    isSelected = from == state.from,
                    onClick = { onDrawFrom(from) },
                    modifier = if (from == state.from) Modifier.focusRequester(chosenSource) else Modifier,
                )
            }
            if (state.categories.isNotEmpty()) {
                TvChip(
                    label = stringResource(BrowseR.string.pick_all_categories),
                    isSelected = false,
                    onClick = onOpenList,
                    modifier = Modifier.focusRequester(allCategories),
                )
            }
        }
    }
}

/** Every category, down the left of the screen, over a deck that waits. */
@Composable
internal fun TvCategoryPanel(state: PickUiState, onChoose: (String) -> Unit, onClose: () -> Unit) {
    val chosen = (state.from as? PickFrom.OneCategory)?.title
    val opening = remember { state.categories.indexOfFirst { it.title == chosen }.coerceAtLeast(0) }
    val openingRow = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = opening)

    LaunchedEffect(Unit) { openingRow.insistOnFocus() }
    BackHandler(onBack = onClose)

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Past its own edges, which are the margins of the page and not the edges of the screen.
            .drawBehind { drawRect(SCRIM, topLeft = Offset(-size.width, -size.height), size = size * SCRIM_REACH) }
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .clickable(interactionSource = null, indication = null, onClick = onClose),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(PANEL_WIDTH)
                .drawBehind {
                    // To the edge of the screen on the side it stands on, and a margin past the rows on the other.
                    val inner = PANEL_MARGIN.toPx()
                    val left = if (layoutDirection == LayoutDirection.Ltr) -size.width else -inner
                    drawRect(
                        color = PANEL,
                        topLeft = Offset(left, -size.height),
                        size = Size(size.width * 2 + inner, size.height * SCRIM_REACH),
                    )
                },
        ) {
            Text(
                text = stringResource(BrowseR.string.pick_categories),
                color = Color.White,
                fontFamily = QuibloDisplayFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(state.categories, key = { _, category -> category.title }) { index, category ->
                    TvFocusRow(
                        label = PickFrom.OneCategory(category.title).label(state.categories),
                        onClick = { onChoose(category.title) },
                        modifier = if (index == opening) Modifier.focusRequester(openingRow) else Modifier,
                    )
                }
            }
        }
    }
}

private val PANEL_WIDTH = 320.dp
private val PANEL_MARGIN = 24.dp
private val PANEL = Color(0xFF12141B)
private val SCRIM = Color.Black.copy(alpha = 0.55f)
private const val SCRIM_REACH = 3f
