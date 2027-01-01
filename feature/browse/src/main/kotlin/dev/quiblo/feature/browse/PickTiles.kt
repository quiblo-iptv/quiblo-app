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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.QuibloColours
import dev.quiblo.designsystem.QuibloMark
import dev.quiblo.designsystem.posterLift

/** What the tile that deals one of these is called. */
val MediaKind.pickLabelRes: Int
    get() = if (this == MediaKind.SERIES) R.string.pick_random_series else R.string.pick_random_movie

/**
 * Two covers of one kind for its tile, off the shelves already on the screen.
 *
 * Nothing is looked up for them: a tile that had to ask for its pictures would be the one thing on Home still
 * loading. Fewer than two leaves a plain card in the fan.
 */
fun BrowseUiState.pickCovers(kind: MediaKind): List<String> {
    val onShelves = extraRows.flatMap { row -> row.items.filterIsInstance<FeedRowItem.Playable>().map { it.channel } }
    return (onShelves + items).asSequence()
        .filter { it.kind == kind }
        .mapNotNull { it.coverOn(this) }
        .distinct()
        .take(2)
        .toList()
}

private fun Channel.coverOn(state: BrowseUiState): String? =
    logoUrl?.takeIf { it.isNotBlank() } ?: state.posters[stableKey]

/** "Can't decide?", and a tile for each kind there is any of (`FEAT-055`). */
@Composable
internal fun PickTiles(
    kinds: List<MediaKind>,
    coversOf: (MediaKind) -> List<String>,
    onPick: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text(
            text = stringResource(R.string.pick_home_heading),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(bottom = 8.dp)
                .semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            kinds.forEach { kind ->
                PickTile(
                    label = stringResource(kind.pickLabelRes),
                    covers = coversOf(kind),
                    onClick = { onPick(kind) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PickTile(label: String, covers: List<String>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .posterLift(interactionSource, TILE_SHAPE)
            .clip(TILE_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        // The foot of the cards is under the edge of the tile, as a hand of cards is under the table's.
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .height(FAN_HEIGHT)
                .clipToBounds()
                .padding(top = 8.dp),
        ) { PickFan(covers = covers, cardWidth = FAN_CARD_WIDTH) }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** Two covers and the card in front of them, face down. The phone's tile and the television's both hold one. */
@Composable
fun PickFan(covers: List<String>, cardWidth: Dp, modifier: Modifier = Modifier) {
    val cardHeight = cardWidth / POSTER_ASPECT
    val shape = RoundedCornerShape(cardWidth / CORNER_SHARE)
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.size(width = cardWidth * FAN_WIDTH, height = cardHeight * FAN_TALL),
    ) {
        listOf(-1, 1).forEachIndexed { index, side ->
            Box(
                modifier = Modifier
                    .offset(x = cardWidth * FAN_SPREAD * side, y = cardHeight * FAN_DROP)
                    .graphicsLayer { rotationZ = FAN_TILT * side }
                    .size(cardWidth, cardHeight)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                covers.getOrNull(index)?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(cardWidth, cardHeight),
                    )
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(cardWidth, cardHeight)
                .background(QuibloColours.Ink, shape)
                .border(1.5.dp, QuibloColours.Paper, shape),
        ) {
            QuibloMark(
                colour = QuibloColours.Paper,
                lit = true,
                modifier = Modifier.size(cardWidth * MARK_SHARE),
            )
        }
    }
}

private val TILE_SHAPE = RoundedCornerShape(16.dp)
private val FAN_CARD_WIDTH = 64.dp
private val FAN_HEIGHT = 92.dp

private const val FAN_WIDTH = 2.3f
private const val FAN_TALL = 1.15f
private const val FAN_SPREAD = 0.55f
private const val FAN_DROP = 0.09f
private const val FAN_TILT = 12f
private const val CORNER_SHARE = 8f
private const val MARK_SHARE = 0.5f
