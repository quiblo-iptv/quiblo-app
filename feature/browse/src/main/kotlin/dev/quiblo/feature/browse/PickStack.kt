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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.PickCard
import dev.quiblo.designsystem.QuibloColours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.pow
import kotlin.math.sign

/**
 * Where the top card is: under a finger, on its way back, or on its way out.
 *
 * In density-independent pixels to the right of where it rests. Right is yes whichever way the page reads,
 * since the card is an object being pushed and not a line of text.
 */
@Stable
class PickCardMotion internal constructor(private val scope: CoroutineScope, private val look: PickStackLook) {

    private val x = Animatable(0f)

    val offset: Float get() = x.value

    /** From 0, resting, to 1, far enough to count as an answer. What is behind it rises by as much. */
    val nearness: Float get() = (offset.absoluteValue / ENOUGH).coerceAtMost(1f)

    /** True once it has been answered. A second press in the same breath is not a second answer. */
    var isLeaving: Boolean by mutableStateOf(false)
        private set

    fun drag(by: Float) {
        if (!isLeaving) scope.launch { x.snapTo(x.value + by) }
    }

    /**
     * The finger has gone. Far enough, or fast enough the same way, is an answer; anything less goes back.
     *
     * @param velocity in the same units as [offset], a second.
     */
    fun release(velocity: Float, onAnswer: (Boolean) -> Unit) {
        val isFlung = velocity.absoluteValue > FLING && velocity.sign == offset.sign
        if (nearness >= 1f || isFlung) {
            leave(isWanted = offset > 0f, onAnswer)
        } else {
            scope.launch { x.animateTo(0f, spring()) }
        }
    }

    /** Sends the card off to the side of its answer, and gives the answer once it has gone. */
    fun leave(isWanted: Boolean, onAnswer: (Boolean) -> Unit) {
        if (isLeaving) return
        isLeaving = true
        scope.launch {
            val gone = if (isWanted) look.flight else -look.flight
            x.animateTo(gone, tween(FLIGHT_MILLIS, easing = LinearOutSlowInEasing))
            onAnswer(isWanted)
        }
    }

    companion object {
        /** How far is far enough. About a third of a phone. */
        const val ENOUGH = 110f

        /** A flick. Slower than this is somebody letting go. */
        private const val FLING = 900f
        private const val FLIGHT_MILLIS = 240
    }
}

/** A new one for each card: the next card starts where a card rests, whatever became of the last. */
@Composable
fun rememberPickCardMotion(card: PickCard, look: PickStackLook): PickCardMotion {
    val scope = rememberCoroutineScope()
    return remember(card.channel.id, look) { PickCardMotion(scope, look) }
}

/** How a stack of cards sits, which a phone and a television do differently. */
@Immutable
data class PickStackLook(
    val shape: Shape,
    /** How far behind the top one each card shows. */
    val peek: DpOffset,
    /** How much smaller each is than the one in front of it. */
    val shrink: Float,
    /** The edge the ones behind are lined up by. */
    val origin: TransformOrigin,
    /** How far an answered card goes before it is gone. */
    val flight: Float,
    /** Whether it fades on its way, for a screen it does not reach the edge of. */
    val isFading: Boolean,
    val stampInset: Dp,
)

/**
 * The card and the two behind it (`FEAT-055`).
 *
 * The two behind are real. They are the next titles, and they come forward as the one in front is pushed aside.
 *
 * @param topModifier on the top card alone: what answers the finger, or the remote.
 */
@Composable
fun PickStack(
    cards: List<PickCard>,
    motion: PickCardMotion,
    look: PickStackLook,
    stampStyle: TextStyle,
    modifier: Modifier = Modifier,
    topModifier: Modifier = Modifier,
    poster: @Composable (PickCard) -> Unit,
) {
    Box(modifier = modifier) {
        cards.take(CARDS_SHOWN).withIndex().reversed().forEach { (depth, card) ->
            // By card and not by place, so the picture a card had behind the others is the one it comes forward with.
            key(card.channel.id) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            if (depth == 0) {
                                translationX = motion.offset.dp.toPx()
                                rotationZ = motion.offset / TILT
                                if (look.isFading && motion.isLeaving) {
                                    val flown = motion.offset.absoluteValue / look.flight
                                    alpha = (1f - flown * flown).coerceIn(0f, 1f)
                                }
                            } else {
                                val behind = depth - motion.nearness
                                transformOrigin = look.origin
                                scaleX = 1f - look.shrink * behind
                                scaleY = 1f - look.shrink * behind
                                translationX = look.peek.x.toPx() * behind
                                translationY = look.peek.y.toPx() * behind
                            }
                        }
                        .then(if (depth == 0) topModifier else Modifier)
                        .clip(look.shape)
                        .drawWithContent {
                            drawContent()
                            val behind = if (depth == 0) 0f else depth - motion.nearness
                            drawRect(Color.Black.copy(alpha = 1f - LIT_BEHIND.pow(behind)))
                        },
                ) {
                    poster(card)
                    if (depth == 0) Stamps(motion, look, stampStyle)
                }
            }
        }
    }
}

/** What letting go now would say. Not read out: the buttons under the card are the same two answers. */
@Composable
private fun BoxScope.Stamps(motion: PickCardMotion, look: PickStackLook, style: TextStyle) {
    Stamp(
        text = stringResource(R.string.pick_yes),
        colour = QuibloColours.Glow,
        style = style,
        tilt = -STAMP_TILT,
        strength = { motion.offset / PickCardMotion.ENOUGH },
        modifier = Modifier.align(Alignment.TopStart).padding(look.stampInset),
    )
    Stamp(
        text = stringResource(R.string.pick_no),
        colour = QuibloColours.Paper,
        style = style,
        tilt = STAMP_TILT,
        strength = { -motion.offset / PickCardMotion.ENOUGH },
        modifier = Modifier.align(Alignment.TopEnd).padding(look.stampInset),
    )
}

@Composable
@Suppress("LongParameterList") // One word, and everything that differs between the two of them.
private fun Stamp(
    text: String,
    colour: Color,
    style: TextStyle,
    tilt: Float,
    strength: () -> Float,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = style,
        color = QuibloColours.Ink,
        maxLines = 1,
        modifier = modifier
            .graphicsLayer {
                rotationZ = tilt
                alpha = strength().takeIf { it > STAMP_FROM }?.coerceAtMost(1f) ?: 0f
            }
            .background(colour, MaterialTheme.shapes.small)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .clearAndSetSemantics { },
    )
}

private const val CARDS_SHOWN = 3

/** How far to the side turns it by one degree. */
private const val TILT = 18f

/** How much light is left on a card for each one in front of it. */
private const val LIT_BEHIND = 0.6f
private const val STAMP_TILT = 8f

/** A finger resting on the card moves it a little, and that is not an answer. */
private const val STAMP_FROM = 0.1f
