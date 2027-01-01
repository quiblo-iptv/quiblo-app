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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.LeftToRight
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.feature.browse.PickActions
import dev.quiblo.feature.browse.PickCardMotion
import dev.quiblo.feature.browse.PickStack
import dev.quiblo.feature.browse.PickStackLook
import dev.quiblo.feature.browse.PickStage
import dev.quiblo.feature.browse.PickUiState
import dev.quiblo.feature.browse.PickViewModel
import dev.quiblo.feature.browse.actions
import dev.quiblo.feature.browse.goBackFrom
import dev.quiblo.feature.browse.rememberPickCardMotion
import dev.quiblo.feature.browse.title
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.AmbientRequest
import dev.quiblo.tv.ui.common.LocalAmbientSink
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.common.tryRequestFocus
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * Pick for me with a remote: right is yes, left is not now (`FEAT-055`).
 *
 * The phone's `PickScreen` over the same view model. The card keeps the remote for as long as there are cards, so
 * a viewer answers without looking for a button, and the line at the foot says what each key does.
 *
 * @param visit which opening of this screen this is. See `PickViewModel.open`.
 */
@Composable
fun TvPickScreen(
    kind: MediaKind,
    visit: Long,
    onPlay: (Channel) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // Not display text: a Koin scope key, never rendered.
    viewModel: PickViewModel = koinViewModel(key = "tv-pick"),
) {
    LaunchedEffect(visit) { viewModel.open(kind, visit) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TvPickContent(state = state, actions = viewModel.actions(onBack, onPlay), modifier = modifier)
}

/** Everything Pick for me draws on a television, from a state and nothing else. */
@Composable
internal fun TvPickContent(state: PickUiState, actions: PickActions, modifier: Modifier = Modifier) {
    val artwork = (state.tonight ?: state.cards.firstOrNull())?.let(state::posterOf)
    val ambientSink = LocalAmbientSink.current
    LaunchedEffect(artwork) { ambientSink(AmbientRequest.Artwork(artwork)) }

    val context = LocalContext.current
    val upcomingPosters = state.cards.drop(1).take(POSTER_PREFETCH_COUNT).mapNotNull(state::posterOf)
    LaunchedEffect(upcomingPosters) {
        val loader = SingletonImageLoader.get(context)
        upcomingPosters.forEach { url ->
            loader.enqueue(ImageRequest.Builder(context).data(url).build())
        }
    }

    BackHandler { actions.goBackFrom(state.stage) }

    Box(modifier = modifier.fillMaxSize()) {
        when (state.stage) {
            PickStage.TONIGHT -> state.tonight?.let { TvTonightPage(card = it, state = state, actions = actions) }
            PickStage.THREE -> TvThreePage(state, actions)
            PickStage.DECK -> Deck(state, actions)
        }
    }
}

@Composable
private fun Deck(state: PickUiState, actions: PickActions) {
    // Whatever the remote rests on below the chips: the card, or what there is to press when there is none.
    val table = remember { FocusRequester() }
    val chosenSource = remember { FocusRequester() }
    val allGenres = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    // Whether the viewer went up to the chips, and not merely whether the remote is on one. Android hands it to
    // the first thing on the screen whenever whatever had it goes, and the first thing here is a chip.
    var isChoosing by remember { mutableStateOf(false) }
    var isListOpen by rememberSaveable { mutableStateOf(false) }

    val top = state.cards.firstOrNull()
    val isOver = top == null && !state.isLoading && state.hasSource
    val hasPlace = top != null || isOver

    // A deck that has just been dealt, or has just run out, takes the remote. Not off the chips: whoever is
    // choosing what to draw from is not done choosing because the first answer to it has arrived.
    LaunchedEffect(hasPlace, isOver) {
        if (hasPlace && !isChoosing && !isListOpen) table.insistOnFocus()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TvPickChips(
                state = state,
                chosenSource = chosenSource,
                allGenres = allGenres,
                onShow = actions.onShow,
                onDrawFrom = actions.onDrawFrom,
                onOpenList = { isListOpen = true },
                onLeave = {
                    isChoosing = false
                    table.tryRequestFocus()
                },
                modifier = Modifier.onPreviewKeyEvent {
                    isChoosing = true
                    false
                },
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    top != null -> Table(top, state, actions, table, onUp = { chosenSource.tryRequestFocus() })
                    state.isLoading -> CircularProgressIndicator(color = Color.White)
                    !state.hasSource -> TvPickMessage(title = null, body = stringResource(R.string.tv_no_source))
                    else -> TvNothingLeft(state, actions, table)
                }
            }
        }

        if (isListOpen) {
            TvGenrePanel(
                state = state,
                onChoose = { genre ->
                    isListOpen = false
                    actions.onDrawFrom(PickFrom.OneGenre(genre))
                    // Not the card: it belongs to the deck being cleared away, and the next one is not dealt yet.
                    scope.launch { chosenSource.insistOnFocus() }
                },
                onClose = {
                    isListOpen = false
                    scope.launch { allGenres.insistOnFocus() }
                },
            )
        }
    }
}

/**
 * The words on the left, the card, and the three places on the right, with the keys under them all.
 *
 * From the left in every language. Right is yes because the places it goes to are on the right, and a page that
 * turned itself round would leave the key pointing away from them.
 */
@Composable
private fun Table(
    card: PickCard,
    state: PickUiState,
    actions: PickActions,
    focus: FocusRequester,
    onUp: () -> Unit,
) {
    val motion = rememberPickCardMotion(card, TV_STACK)
    val hands = Hands(
        onNo = { motion.leave(isWanted = false) { actions.onAnswer(card, it) } },
        onYes = { motion.leave(isWanted = true) { actions.onAnswer(card, it) } },
        onWatch = { if (!motion.isLeaving) actions.onChoose(card) },
        onUndo = { if (state.canUndo && !motion.isLeaving) actions.onUndo() },
        onUp = onUp,
    )

    LeftToRight {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                TvAboutCard(card = card, state = state, modifier = Modifier.weight(1f).widthIn(max = WORDS_MAX_WIDTH))
                CardInHand(card, state, motion, hands, focus)
                Spacer(modifier = Modifier.size(PEEK_ROOM))
                TvPickPlaces(state)
            }
            TvPickKeys(hands = hands, canUndo = state.canUndo)
        }
    }
}

/** What each key does to the card on top. Shared by the card, which hears them, and the line that names them. */
internal class Hands(
    val onNo: () -> Unit,
    val onYes: () -> Unit,
    val onWatch: () -> Unit,
    val onUndo: () -> Unit,
    val onUp: () -> Unit,
)

/**
 * The stack, in the one place on the screen that holds the remote.
 *
 * The place holds it and not the card, which is gone at every answer. The outline stays where it is while one
 * card leaves it and the next comes forward into it.
 */
@Composable
private fun CardInHand(
    card: PickCard,
    state: PickUiState,
    motion: PickCardMotion,
    hands: Hands,
    focus: FocusRequester,
) {
    var isFocused by remember { mutableStateOf(false) }
    val title = card.title

    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val height = (maxHeight - RING_GAP * 2).coerceAtMost(CARD_HEIGHT)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = height * POSTER_ASPECT + RING_GAP * 2, height = height + RING_GAP * 2)
                .focusRequester(focus)
                .onFocusChanged { isFocused = it.isFocused }
                .onPreviewKeyEvent { event -> event.handledBy(hands) }
                .semantics { contentDescription = title }
                .clickable(interactionSource = null, indication = null, onClick = hands.onWatch),
        ) {
            PickStack(
                cards = state.cards,
                motion = motion,
                look = TV_STACK,
                stampStyle = STAMP_STYLE,
                modifier = Modifier.size(width = height * POSTER_ASPECT, height = height),
            ) { shown ->
                TvPickPoster(shown, state)
            }
            if (isFocused) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(BorderStroke(RING_WIDTH, Color.White), RING_SHAPE),
                )
            }
        }
    }
}

/**
 * True for a key that was for the card.
 *
 * A held key is one answer. It repeats twenty times a second, and that is a hand of cards gone by the time a
 * viewer lets go.
 */
private fun KeyEvent.handledBy(hands: Hands): Boolean {
    val act = when (key) {
        Key.DirectionLeft -> hands.onNo
        Key.DirectionRight -> hands.onYes
        Key.DirectionDown -> hands.onUndo
        Key.DirectionUp -> hands.onUp
        else -> return false
    }
    if (type == KeyEventType.KeyDown && nativeKeyEvent.repeatCount == 0) act()
    return true
}

private const val POSTER_PREFETCH_COUNT = 3
private val COLUMN_GAP = 28.dp
private val WORDS_MAX_WIDTH = 400.dp

/** Where the two cards behind show, past the edge of the one in front. */
private val PEEK_ROOM = 24.dp
private val CARD_HEIGHT = 336.dp
internal const val POSTER_ASPECT = 2f / 3f
internal val CARD_SHAPE = RoundedCornerShape(12.dp)
private val RING_GAP = 5.dp
private val RING_WIDTH = 3.dp
private val RING_SHAPE = RoundedCornerShape(17.dp)
private val STAMP_STYLE = TextStyle(
    fontFamily = QuibloDisplayFamily,
    fontSize = 20.sp,
    fontWeight = FontWeight.SemiBold,
)

/** The cards behind stand to the side, where a wide screen has room and a card's own height is all there is. */
private val TV_STACK = PickStackLook(
    shape = CARD_SHAPE,
    peek = DpOffset(28.dp, 0.dp),
    shrink = 0.08f,
    origin = TransformOrigin.Center,
    flight = 130f,
    isFading = true,
    stampInset = 14.dp,
)
