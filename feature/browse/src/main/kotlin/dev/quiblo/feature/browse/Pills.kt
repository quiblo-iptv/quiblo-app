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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A few words of which one is on, in one pill with half of it filled: My List's two lists, films or series. */
@Composable
fun <T> PillSwitch(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = TRACK_ALPHA))
            .selectableGroup(),
    ) {
        options.forEach { option ->
            Pill(
                label = label(option),
                isSelected = option == selected,
                onClick = { onSelect(option) },
                idle = Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = TOUCH_TARGET),
            )
        }
    }
}

/** A word that is either the one chosen, in the page's own ink, or one that could be. */
@Composable
fun Pill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    idle: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = TRACK_ALPHA),
) {
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = CHIP_HEIGHT)
            .clip(CircleShape)
            .background(if (isSelected) ink else idle)
            .selectable(selected = isSelected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) MaterialTheme.colorScheme.background else ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val TOUCH_TARGET = 48.dp
private val CHIP_HEIGHT = 40.dp
private const val TRACK_ALPHA = 0.1f
