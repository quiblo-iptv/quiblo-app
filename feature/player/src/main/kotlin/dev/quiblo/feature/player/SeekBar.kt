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

package dev.quiblo.feature.player

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Where the film is, and a finger on it.
 *
 * **The film moves once, when the finger lifts (`BUG-102`).** Every step of a drag used to be a seek of its
 * own, and a seek on a stream is a request to the provider and a wait for its answer: dragging across a
 * film asked for dozens of places nobody wanted, and the picture stood still until the last one came.
 * The clock and the bar follow the finger meanwhile, which is what says where it will land.
 *
 * @param onDragging told when a finger goes down on the bar and when it leaves, so that the controls are
 *   not taken away from under it.
 */
@Composable
internal fun SeekBar(
    positionMillis: Long,
    durationMillis: Long,
    onSeek: (Long) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: positionMillis.toFloat()

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text = shown.toLong().asClock(), color = Color.White)
        Slider(
            value = shown,
            onValueChange = {
                if (dragged == null) onDragging(true)
                dragged = it
            },
            onValueChangeFinished = {
                dragged?.let { onSeek(it.toLong()) }
                dragged = null
                onDragging(false)
            },
            valueRange = 0f..durationMillis.toFloat(),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Text(text = durationMillis.asClock(), color = Color.White)
    }
}
