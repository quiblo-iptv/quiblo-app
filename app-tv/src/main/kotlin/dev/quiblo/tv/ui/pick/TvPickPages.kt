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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.feature.browse.PickActions
import dev.quiblo.feature.browse.PickUiState
import dev.quiblo.feature.browse.playLabelRes
import dev.quiblo.feature.browse.rememberLastWord
import dev.quiblo.feature.browse.title
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.detail.DetailButton
import dev.quiblo.feature.browse.R as BrowseR

/** Three yeses: open one, or let Quiblo have the last word, which is where the remote starts. */
@Composable
internal fun TvThreePage(state: PickUiState, actions: PickActions) {
    val lastWord = rememberLastWord()
    val quiblo = remember { FocusRequester() }
    LaunchedEffect(Unit) { quiblo.insistOnFocus() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Heading(stringResource(BrowseR.string.pick_three_title))
        Text(
            text = stringResource(BrowseR.string.pick_three_body_remote),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 16.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            state.picks.forEachIndexed { place, card ->
                Choice(
                    card = card,
                    state = state,
                    isLit = lastWord.lit == place,
                    isPassedOver = lastWord.isChoosing && lastWord.lit != place,
                    onClick = { if (!lastWord.isChoosing) actions.onChoose(card) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 12.dp)) {
            DetailButton(
                label = stringResource(BrowseR.string.pick_let_quiblo_choose),
                isPrimary = true,
                onClick = { lastWord.choose(state.picks, actions.onChoose) },
                modifier = Modifier.focusRequester(quiblo),
            )
            DetailButton(
                label = stringResource(BrowseR.string.pick_start_over),
                onClick = { if (!lastWord.isChoosing) actions.onStartOver() },
            )
        }
    }
}

@Composable
private fun Choice(card: PickCard, state: PickUiState, isLit: Boolean, isPassedOver: Boolean, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused || isLit) CHOICE_GROWTH else 1f, label = "choice")
    val ring = when {
        isLit -> MaterialTheme.colorScheme.primary
        isFocused -> Color.White
        else -> Color.Transparent
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(CHOICE_WIDTH)
            .alpha(if (isPassedOver) PASSED_OVER_ALPHA else 1f)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(width = CHOICE_WIDTH, height = CHOICE_WIDTH / POSTER_ASPECT)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .border(3.dp, ring, CHOICE_SHAPE)
                .padding(4.dp)
                .clip(CHOICE_SHAPE),
        ) { TvPickPoster(card, state) }
        // Under the cover and not only on it: a provider's artwork does not always say what it is of.
        Text(
            text = card.title,
            color = Color.White.copy(alpha = if (isFocused) 1f else 0.75f),
            fontSize = 15.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** The one. */
@Composable
internal fun TvTonightPage(card: PickCard, state: PickUiState, actions: PickActions) {
    val play = remember { FocusRequester() }
    LaunchedEffect(Unit) { play.insistOnFocus() }

    Row(
        horizontalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .size(width = TONIGHT_WIDTH, height = TONIGHT_WIDTH / POSTER_ASPECT)
                .clip(CARD_SHAPE),
        ) { TvPickPoster(card, state) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = TONIGHT_WORDS)) {
            Text(
                text = stringResource(BrowseR.string.pick_tonight),
                color = MaterialTheme.colorScheme.primary,
                fontFamily = QuibloDisplayFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
            TvPickFacts(card = card, state = state, plotLines = TONIGHT_PLOT_LINES)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 16.dp)) {
                DetailButton(
                    label = stringResource(card.playLabelRes),
                    isPrimary = true,
                    onClick = { actions.onPlay(card.channel) },
                    modifier = Modifier.focusRequester(play),
                )
                DetailButton(
                    label = stringResource(BrowseR.string.pick_keep_looking),
                    onClick = actions.onKeepLooking,
                )
            }
        }
    }
}

/** Everything has been answered: says which of two things that means, and what to do about it. */
@Composable
internal fun TvNothingLeft(state: PickUiState, actions: PickActions, focus: FocusRequester) {
    val canSuggest = state.from != PickFrom.Quiblo
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvPickMessage(
            title = stringResource(
                if (state.hasRefusals) BrowseR.string.pick_empty_title else BrowseR.string.pick_empty_new_title,
            ),
            body = stringResource(
                if (state.hasRefusals) BrowseR.string.pick_empty_body else BrowseR.string.pick_empty_new_body,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 20.dp)) {
            if (canSuggest) {
                DetailButton(
                    label = stringResource(BrowseR.string.pick_let_quiblo_suggest),
                    isPrimary = true,
                    onClick = { actions.onDrawFrom(PickFrom.Quiblo) },
                    modifier = Modifier.focusRequester(focus),
                )
            }
            if (state.hasRefusals) {
                DetailButton(
                    label = stringResource(BrowseR.string.pick_show_again),
                    onClick = actions.onShowAgain,
                    modifier = if (canSuggest) Modifier else Modifier.focusRequester(focus),
                )
            }
        }
    }
}

@Composable
internal fun TvPickMessage(title: String?, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let { Heading(it) }
        Text(text = body, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontFamily = QuibloDisplayFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        textAlign = TextAlign.Center,
    )
}

private val CHOICE_WIDTH = 156.dp
private val CHOICE_SHAPE = RoundedCornerShape(10.dp)
private const val CHOICE_GROWTH = 1.06f
private const val PASSED_OVER_ALPHA = 0.45f
private val TONIGHT_WIDTH = 240.dp
private val TONIGHT_WORDS = 440.dp
private const val TONIGHT_PLOT_LINES = 5
