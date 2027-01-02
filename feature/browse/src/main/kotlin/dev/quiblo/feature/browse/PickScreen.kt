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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dev.quiblo.core.common.cleanedForDisplay
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickReason
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.AutoDirection
import dev.quiblo.designsystem.LocalAmbientArtwork
import org.koin.androidx.compose.koinViewModel

/**
 * Pick for me: one title at a time, and three yeses make a choice (`FEAT-055`).
 *
 * A card is pushed aside with a finger or answered with the buttons under it, which say the same two things. The
 * television has the same screen with the remote's left and right in the finger's place.
 */
@Composable
fun PickScreen(
    kind: MediaKind,
    onBack: () -> Unit,
    onPlay: (Channel) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PickViewModel = koinViewModel(),
) {
    LaunchedEffect(Unit) { viewModel.open(kind) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PickContent(state = state, actions = viewModel.actions(onBack, onPlay), modifier = modifier)
}

/** Everything Pick for me draws, from a state and nothing else. */
@Composable
internal fun PickContent(state: PickUiState, actions: PickActions, modifier: Modifier = Modifier) {
    val shown = state.tonight ?: state.cards.firstOrNull()
    val ambientSink = LocalAmbientArtwork.current
    val artwork = shown?.let(state::posterOf)
    LaunchedEffect(artwork) { ambientSink(artwork) }

    val context = LocalContext.current
    val upcomingPosters = state.cards.drop(1).take(POSTER_PREFETCH_COUNT).mapNotNull(state::posterOf)
    LaunchedEffect(upcomingPosters) {
        val loader = SingletonImageLoader.get(context)
        upcomingPosters.forEach { url ->
            loader.enqueue(ImageRequest.Builder(context).data(url).build())
        }
    }

    BackHandler(enabled = state.stage != PickStage.DECK) { actions.goBackFrom(state.stage) }

    Box(modifier = modifier.fillMaxSize()) {
        if (state.tonight != null) {
            TonightPage(card = state.tonight, state = state, actions = actions)
        } else {
            Deck(state, actions)
            if (state.stage == PickStage.THREE) ThreePanel(state, actions)
        }
    }
}

/**
 * The deck, upright or on its side. On its side the card has one half of the screen and everything else the other:
 * a phone that way up has no height for a card over its words.
 */
@Composable
private fun Deck(state: PickUiState, actions: PickActions) {
    val top = state.cards.firstOrNull()
    val motion = top?.let { rememberPickCardMotion(it, PHONE_STACK) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // The three so far stand in the bar where there is no height to spare for a row of their own, since what
        // they would take it from is the card.
        val isShort = maxHeight < SHORT
        if (maxWidth > maxHeight) {
            Row(modifier = Modifier.fillMaxSize()) {
                Middle(motion, state, actions, Modifier.weight(1f).fillMaxHeight())
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Controls(state, actions, isShort)
                    if (motion != null) AboutAndAnswers(top, motion, state, actions)
                    if (!isShort) Tray(state)
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Controls(state, actions, isShort)
                Middle(motion, state, actions, Modifier.weight(1f).fillMaxWidth())
                if (motion != null) AboutAndAnswers(top, motion, state, actions)
                if (!isShort) Tray(state)
            }
        }
    }
}

/** The card, or why there is none. */
@Composable
private fun Middle(
    motion: PickCardMotion?,
    state: PickUiState,
    actions: PickActions,
    modifier: Modifier = Modifier,
) = when {
    motion != null -> Stack(motion, state, actions, modifier)

    state.isLoading -> Box(modifier = modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }

    !state.hasSource -> Words(title = null, body = stringResource(R.string.browse_no_source), modifier = modifier) { }

    else -> NothingLeft(state, actions, modifier)
}

@Composable
private fun Controls(state: PickUiState, actions: PickActions, hasTray: Boolean) {
    TopRow(state = state, actions = actions, hasTray = hasTray)
    PillSwitch(
        options = listOf(MediaKind.VOD, MediaKind.SERIES),
        selected = state.kind,
        label = { stringResource(it.labelRes) },
        onSelect = actions.onShow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EDGE),
    )
    Sources(state, actions.onDrawFrom)
}

@Composable
private fun TopRow(state: PickUiState, actions: PickActions, hasTray: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = actions.onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.detail_back))
        }
        Text(
            text = stringResource(R.string.pick_title),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (hasTray) Slots(state, slotWidth = 24.dp)
        IconButton(onClick = actions.onUndo, enabled = state.canUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.pick_undo_last))
        }
    }
}

/** What the deck is drawn from, and the way to every genre available. */
@Composable
private fun Sources(state: PickUiState, onDrawFrom: (PickFrom) -> Unit) {
    var isListOpen by rememberSaveable { mutableStateOf(false) }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = EDGE, vertical = 8.dp),
    ) {
        state.shortcuts.forEach { from ->
            Pill(
                label = from.label(),
                isSelected = from == state.from,
                onClick = { onDrawFrom(from) },
                modifier = Modifier.widthIn(max = CHIP_MAX_WIDTH),
            )
        }
        if (state.genres.isNotEmpty()) {
            Pill(
                label = stringResource(R.string.pick_all_genres),
                isSelected = false,
                onClick = { isListOpen = true },
            )
        }
    }

    if (isListOpen) {
        GenrePickerSheet(
            genres = state.genres,
            selectedGenre = (state.from as? PickFrom.OneGenre)?.genre,
            onSelectGenre = { genre -> onDrawFrom(PickFrom.OneGenre(genre)) },
            onDismiss = { isListOpen = false },
            title = stringResource(R.string.pick_genres),
        )
    }
}

/** What there is to know about the card on top, and the three things that can be said to it. */
@Composable
private fun AboutAndAnswers(card: PickCard, motion: PickCardMotion, state: PickUiState, actions: PickActions) {
    val answer: (Boolean) -> Unit = { isWanted -> actions.onAnswer(card, isWanted) }
    AboutCard(card, state)
    Answers(
        onNo = { motion.leave(isWanted = false, answer) },
        onYes = { motion.leave(isWanted = true, answer) },
        onWatch = { actions.onChoose(card) },
    )
}

/** The stack, as large as what is left of the screen lets a poster be. */
@Composable
private fun Stack(motion: PickCardMotion, state: PickUiState, actions: PickActions, modifier: Modifier = Modifier) {
    val card = state.cards.first()
    val density = LocalDensity.current.density
    val label = card.title + CARD_LABEL_SEPARATOR + stringResource(R.string.pick_watch_now)
    BoxWithConstraints(
        contentAlignment = Alignment.BottomCenter,
        // The cards behind show over the top of the one in front, so they need somewhere to be.
        modifier = modifier.padding(top = STACK_HEADROOM, bottom = 12.dp),
    ) {
        val height = minOf(maxHeight, CARD_MAX_HEIGHT, (maxWidth - EDGE * 2) / POSTER_ASPECT)
        PickStack(
            cards = state.cards,
            motion = motion,
            look = PHONE_STACK,
            stampStyle = MaterialTheme.typography.titleLarge,
            modifier = Modifier.size(width = height * POSTER_ASPECT, height = height),
            topModifier = Modifier
                .shadow(CARD_SHADOW, PICK_CARD_SHAPE)
                .semantics { contentDescription = label }
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !motion.isLeaving,
                    state = rememberDraggableState { delta -> motion.drag(delta / density) },
                    onDragStopped = { velocity ->
                        motion.release(velocity / density) { isWanted -> actions.onAnswer(card, isWanted) }
                    },
                )
                .clickable(role = Role.Button) { actions.onChoose(card) },
        ) { shown ->
            PosterArtwork(state.posterOf(shown))
        }
    }
}

@Composable
private fun AboutCard(card: PickCard, state: PickUiState) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        AutoDirection(card.title) {
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FactsLine(card, state)
        Text(
            text = card.reason.label(),
            style = MaterialTheme.typography.bodyMedium,
            // The one card that is not there because of them says so in the accent, or it reads as a mistake.
            color = if (card.reason == PickReason.SomethingDifferent) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The score and the facts. The line is kept when there are none, or the buttons would move with every card. */
@Composable
internal fun FactsLine(card: PickCard, state: PickUiState) {
    val metadata = state.factsOf(card)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        metadata?.rating?.takeIf { it > 0.0 }?.let { rating ->
            Text(
                text = stringResource(R.string.title_facts_rating, rating),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        Text(
            text = pickFacts(card, metadata),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Answers(onNo: () -> Unit, onYes: () -> Unit, onWatch: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Answer(Icons.Filled.Close, stringResource(R.string.pick_no), onNo)
        Answer(Icons.Filled.PlayArrow, stringResource(R.string.pick_watch_now), onWatch)
        Answer(Icons.Filled.Check, stringResource(R.string.pick_yes), onYes, isLit = true)
    }
}

/** A round button and its word, which are one target: a thumb lands on either. */
@Composable
private fun Answer(icon: ImageVector, label: String, onClick: () -> Unit, isLit: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .widthIn(min = 96.dp)
            .clip(PICK_CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .background(if (isLit) scheme.primary else scheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(icon, contentDescription = null, tint = if (isLit) scheme.onPrimary else scheme.onSurface)
        }
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

/** Everything has been answered: says which of two things that means, and what to do about it. */
@Composable
private fun NothingLeft(state: PickUiState, actions: PickActions, modifier: Modifier = Modifier) {
    Words(
        title = stringResource(if (state.hasRefusals) R.string.pick_empty_title else R.string.pick_empty_new_title),
        body = stringResource(if (state.hasRefusals) R.string.pick_empty_body else R.string.pick_empty_new_body),
        modifier = modifier,
    ) {
        if (state.from != PickFrom.Quiblo) {
            Button(onClick = { actions.onDrawFrom(PickFrom.Quiblo) }) {
                Text(stringResource(R.string.pick_let_quiblo_suggest))
            }
        }
        if (state.hasRefusals) {
            FilledTonalButton(onClick = actions.onShowAgain) { Text(stringResource(R.string.pick_show_again)) }
        }
    }
}

@Composable
private fun Words(
    title: String?,
    body: String,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
    ) {
        title?.let { Text(text = it, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center) }
        Text(text = body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        actions()
    }
}

/** The yeses so far, and the places for the rest. */
@Composable
private fun Tray(state: PickUiState) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        Slots(state, slotWidth = 30.dp)
        Text(
            text = stringResource(R.string.pick_count_tonight, state.picks.size, PICKS_WANTED),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Slots(state: PickUiState, slotWidth: Dp) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(PICKS_WANTED) { place ->
            Box(
                modifier = Modifier
                    .size(width = slotWidth, height = slotWidth / POSTER_ASPECT)
                    .clip(SLOT_SHAPE)
                    .background(ink.copy(alpha = SLOT_ALPHA))
                    .border(1.dp, ink.copy(alpha = SLOT_EDGE_ALPHA), SLOT_SHAPE),
            ) {
                state.picks.getOrNull(place)?.let { PosterArtwork(state.posterOf(it)) }
            }
        }
    }
}

/** A title as it is drawn, without what the provider wrote around it. */
val PickCard.title: String get() = channel.name.cleanedForDisplay()

private const val POSTER_PREFETCH_COUNT = 3
private val EDGE = 16.dp
private val CHIP_MAX_WIDTH = 220.dp

/** Shorter than this, the card is given the tray's row. A phone of 640 dp is this, less its own bars. */
private val SHORT = 640.dp
private val CARD_MAX_HEIGHT = 480.dp
private val STACK_HEADROOM = 40.dp
private val CARD_SHADOW = 12.dp
internal val PICK_CARD_SHAPE = RoundedCornerShape(16.dp)
private val SLOT_SHAPE = RoundedCornerShape(5.dp)
private const val SLOT_ALPHA = 0.1f
private const val SLOT_EDGE_ALPHA = 0.28f
internal const val POSTER_ASPECT = 2f / 3f

// Not display text: the pause between a title and what tapping it does.
private const val CARD_LABEL_SEPARATOR = ". "

/** The cards behind stand over the top edge, where there is room for them. */
private val PHONE_STACK = PickStackLook(
    shape = PICK_CARD_SHAPE,
    peek = DpOffset(0.dp, (-14).dp),
    shrink = 0.06f,
    origin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 0f),
    flight = 460f,
    isFading = false,
    stampInset = 16.dp,
)
