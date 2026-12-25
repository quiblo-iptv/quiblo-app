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

package dev.quiblo.remote.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import dev.quiblo.core.remote.ButtonState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance

/** A round key that says when it goes down, that it still is, and when it is let go of. */
@Composable
internal fun HeldKey(
    label: String,
    onPress: (ButtonState) -> Unit,
    modifier: Modifier = Modifier,
    colour: Color = Color.Transparent,
    content: @Composable () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    val press by rememberUpdatedState(onPress)
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(touches) {
        // Each touch and its end, not whether the key looks pressed: a quick tap is over before that is drawn.
        touches.interactions.filterIsInstance<PressInteraction>().collectLatest { touch ->
            if (touch !is PressInteraction.Press) {
                press(ButtonState.UP)
                return@collectLatest
            }
            haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
            press(ButtonState.DOWN)
            delay(HOLD_MILLIS)
            while (true) {
                press(ButtonState.REPEAT)
                delay(REPEAT_MILLIS)
            }
        }
    }
    Surface(
        onClick = {},
        shape = CircleShape,
        color = colour,
        interactionSource = touches,
        modifier = modifier.semantics {
            contentDescription = label
            // A screen reader presses without touching.
            onClick {
                press(ButtonState.DOWN)
                press(ButtonState.UP)
                true
            }
        },
    ) { Box(contentAlignment = Alignment.Center) { content() } }
}

private const val HOLD_MILLIS = 450L
private const val REPEAT_MILLIS = 120L
