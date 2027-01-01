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

package dev.quiblo.tv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.feature.browse.PickFan
import dev.quiblo.feature.browse.pickLabelRes
import dev.quiblo.tv.ui.common.AmbientRequest
import dev.quiblo.tv.ui.common.LocalAmbientSink
import dev.quiblo.tv.ui.common.LocalTvReturn
import dev.quiblo.tv.ui.common.focusFrame
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.feature.browse.R as BrowseR

/**
 * "Can't decide?", and a tile for each kind there is any of (`FEAT-055`).
 *
 * The phone's two tiles, laid out wide. They come back to the remote themselves: [TvCategoryList] remembers a
 * poster by its title, and these are not titles.
 */
@Composable
internal fun TvPickTiles(
    kinds: List<MediaKind>,
    coversOf: (MediaKind) -> List<String>,
    onPick: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    var opened by rememberSaveable { mutableStateOf<MediaKind?>(null) }
    val openedTile = remember { FocusRequester() }
    val returning = LocalTvReturn.current
    LaunchedEffect(Unit) {
        if (opened != null && returning.consume()) openedTile.insistOnFocus()
        opened = null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(BrowseR.string.pick_home_heading),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
            modifier = Modifier.padding(vertical = TILE_GAP / 2),
        ) {
            kinds.forEach { kind ->
                PickTile(
                    label = stringResource(kind.pickLabelRes),
                    covers = coversOf(kind),
                    onClick = {
                        opened = kind
                        onPick(kind)
                    },
                    focus = openedTile.takeIf { kind == opened },
                )
            }
        }
    }
}

@Composable
private fun PickTile(label: String, covers: List<String>, onClick: () -> Unit, focus: FocusRequester?) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    // The room is lit by what the remote is on, and the last poster it was on is not that any more.
    val ambientSink = LocalAmbientSink.current
    LaunchedEffect(isFocused) { if (isFocused) ambientSink(AmbientRequest.Drift) }

    Box(
        modifier = Modifier
            .size(TILE_WIDTH, TILE_HEIGHT)
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .focusFrame(isFocused, TILE_SHAPE)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = if (isFocused) 1f else 0.85f),
            fontFamily = QuibloDisplayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp)
                .size(width = LABEL_WIDTH, height = LABEL_HEIGHT),
        )
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.fillMaxSize().padding(end = 10.dp),
        ) { PickFan(covers = covers, cardWidth = FAN_CARD_WIDTH) }
    }
}

private val TILE_WIDTH = 288.dp
private val TILE_HEIGHT = 146.dp
private val TILE_GAP = 20.dp
private val TILE_SHAPE = RoundedCornerShape(8.dp)
private val LABEL_WIDTH = 92.dp
private val LABEL_HEIGHT = 52.dp
private val FAN_CARD_WIDTH = 72.dp
