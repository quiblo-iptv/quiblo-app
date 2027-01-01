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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowLeft
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickReason
import dev.quiblo.designsystem.AutoDirection
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.feature.browse.PICKS_WANTED
import dev.quiblo.feature.browse.PickUiState
import dev.quiblo.feature.browse.label
import dev.quiblo.feature.browse.pickFacts
import dev.quiblo.feature.browse.title
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.onTap
import dev.quiblo.feature.browse.R as BrowseR

/** Why this one, what it is, and what it is about. */
@Composable
internal fun TvAboutCard(card: PickCard, state: PickUiState, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Text(
            text = card.reason.label(state.categories),
            // The one card that is not there because of them says so in the accent, or it reads as a mistake.
            color = if (card.reason == PickReason.SomethingDifferent) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.White.copy(alpha = 0.75f)
            },
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TvPickFacts(card = card, state = state, plotLines = PLOT_LINES)
    }
}

/** The title, the score and the facts, and as much of the plot as there is room for. */
@Composable
internal fun TvPickFacts(card: PickCard, state: PickUiState, plotLines: Int) {
    val metadata = state.factsOf(card)
    AutoDirection(card.title) {
        Text(
            text = card.title,
            color = Color.White,
            fontFamily = QuibloDisplayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 34.sp,
            lineHeight = 40.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        metadata?.rating?.takeIf { it > 0.0 }?.let { rating ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.tv_pick_rating, rating),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Text(
            text = pickFacts(card, metadata),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    metadata?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
        AutoDirection(overview) {
            Text(
                text = overview,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                maxLines = plotLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** The yeses so far, one above the other, and the places for the rest. */
@Composable
internal fun TvPickPlaces(state: PickUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(PICKS_WANTED) { place ->
            val pick = state.picks.getOrNull(place)
            Box(
                modifier = Modifier
                    .size(width = PLACE_WIDTH, height = PLACE_WIDTH / POSTER_ASPECT)
                    .clip(PLACE_SHAPE)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.28f), PLACE_SHAPE),
            ) {
                pick?.let { TvPickPoster(it, state) }
            }
        }
        Text(
            text = stringResource(BrowseR.string.pick_count, state.picks.size, PICKS_WANTED),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 14.sp,
        )
    }
}

/** A cover, or what stands for one that did not come. */
@Composable
internal fun TvPickPoster(card: PickCard, state: PickUiState) {
    Box(modifier = Modifier.fillMaxSize().background(NO_POSTER), contentAlignment = Alignment.Center) {
        val url = state.posterOf(card)
        if (url == null) {
            NoPoster()
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { NoPoster() },
            )
        }
    }
}

@Composable
private fun NoPoster() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Filled.Movie,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size(28.dp),
        )
    }
}

/**
 * What each key does, along the foot.
 *
 * Words and not buttons: nothing here takes the remote, which belongs to the card. A finger can press them, on
 * the handsets this app also runs on.
 */
@Composable
internal fun TvPickKeys(hands: Hands, canUndo: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 10.dp),
    ) {
        KeyHint(Icons.AutoMirrored.Filled.ArrowLeft, stringResource(BrowseR.string.pick_no), hands.onNo)
        KeyHint(Icons.AutoMirrored.Filled.ArrowRight, stringResource(BrowseR.string.pick_yes), hands.onYes)
        KeyHint(null, stringResource(BrowseR.string.pick_watch_now), hands.onWatch)
        KeyHint(
            icon = Icons.Filled.ArrowDropDown,
            label = stringResource(BrowseR.string.pick_undo),
            onTap = hands.onUndo,
            modifier = Modifier.alpha(if (canUndo) 1f else DIMMED),
        )
        KeyHint(Icons.Filled.ArrowDropUp, stringResource(R.string.tv_pick_categories), hands.onUp)
    }
}

/** @param icon the key's arrow, or null for the one in the middle, which has its name on it. */
@Composable
private fun KeyHint(icon: ImageVector?, label: String, onTap: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .onTap(onTap)
            .semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .background(Color.White.copy(alpha = 0.16f), KEY_SHAPE),
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = Color.White)
            } else {
                Text(
                    text = stringResource(R.string.tv_pick_ok),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 15.sp,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

private const val PLOT_LINES = 4
private val PLACE_WIDTH = 64.dp
private val PLACE_SHAPE = RoundedCornerShape(6.dp)
private val KEY_SHAPE = RoundedCornerShape(6.dp)
private val NO_POSTER = Color(0xFF1B1E27)
private const val DIMMED = 0.35f
