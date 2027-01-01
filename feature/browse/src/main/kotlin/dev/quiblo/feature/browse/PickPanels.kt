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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.AutoDirection

/** Three yeses: open one, or let Quiblo have the last word. Over the deck, which is one undo away. */
@Composable
internal fun BoxScope.ThreePanel(state: PickUiState, actions: PickActions) {
    val lastWord = rememberLastWord()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM_ALPHA))
            // The deck behind is out of reach while this is up. Its card is not one of the three.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = PANEL_MAX_WIDTH)
            .fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.pick_three_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.pick_three_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 20.dp),
            ) {
                state.picks.forEachIndexed { place, card ->
                    Choice(
                        card = card,
                        state = state,
                        isLit = lastWord.lit == place,
                        isPassedOver = lastWord.isChoosing && lastWord.lit != place,
                        onClick = { if (!lastWord.isChoosing) actions.onChoose(card) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Button(
                onClick = { lastWord.choose(state.picks, actions.onChoose) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.pick_let_quiblo_choose)) }
            TextButton(onClick = actions.onStartOver, enabled = !lastWord.isChoosing) {
                Text(stringResource(R.string.pick_start_over), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun Choice(
    card: PickCard,
    state: PickUiState,
    isLit: Boolean,
    isPassedOver: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = card.title
    Column(
        modifier = modifier
            .alpha(if (isPassedOver) PASSED_OVER_ALPHA else 1f)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(POSTER_ASPECT)
                .border(3.dp, if (isLit) MaterialTheme.colorScheme.primary else Color.Transparent, CHOICE_SHAPE)
                .padding(3.dp)
                .clip(CHOICE_SHAPE)
                .semantics { contentDescription = title },
        ) { PosterArtwork(state.posterOf(card)) }
        // Under the cover and not only on it: a provider's artwork does not always say what it is of.
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

/** The one. */
@Composable
internal fun TonightPage(card: PickCard, state: PickUiState, actions: PickActions) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text(
            text = stringResource(R.string.pick_tonight),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        Box(
            modifier = Modifier
                .width(TONIGHT_POSTER_WIDTH)
                .aspectRatio(POSTER_ASPECT)
                .shadow(12.dp, PICK_CARD_SHAPE)
                .clip(PICK_CARD_SHAPE),
        ) { PosterArtwork(state.posterOf(card)) }
        AutoDirection(card.title) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        FactsLine(card, state)
        state.factsOf(card)?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
            AutoDirection(overview) {
                Text(
                    text = overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = OVERVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = TEXT_MAX_WIDTH),
                )
            }
        }
        Button(
            onClick = { actions.onPlay(card.channel) },
            modifier = Modifier.padding(top = 8.dp).width(BUTTON_WIDTH).heightIn(min = 52.dp),
        ) { Text(stringResource(card.playLabelRes)) }
        TextButton(onClick = actions.onKeepLooking, modifier = Modifier.width(BUTTON_WIDTH).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.pick_keep_looking), color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** What the button that starts it says. See `pick_see_episodes`. */
val PickCard.playLabelRes: Int
    get() = if (channel.kind == MediaKind.SERIES) R.string.pick_see_episodes else R.string.pick_play

private val CHOICE_SHAPE = RoundedCornerShape(10.dp)
private val PANEL_MAX_WIDTH = 560.dp
private val TONIGHT_POSTER_WIDTH = 200.dp
private val TEXT_MAX_WIDTH = 340.dp
private val BUTTON_WIDTH = 240.dp
private const val SCRIM_ALPHA = 0.6f
private const val PASSED_OVER_ALPHA = 0.45f
private const val OVERVIEW_LINES = 5

/** Full list of movie or series genres for Pick for me. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GenrePickerSheet(
    genres: List<String>,
    selectedGenre: String?,
    onSelectGenre: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                items(items = genres, key = { it }) { genre ->
                    val isSelected = genre == selectedGenre
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectGenre(genre)
                                onDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                        Text(
                            text = genre,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }
    }
}
