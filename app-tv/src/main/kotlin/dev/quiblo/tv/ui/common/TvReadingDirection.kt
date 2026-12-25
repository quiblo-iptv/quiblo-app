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

package dev.quiblo.tv.ui.common

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.LayoutDirection

/**
 * This key as a row reads it: right is on and left is back, whichever side the row starts from.
 *
 * In Arabic the system lays a row out from the right, so the item after this one is on the *left* of it
 * and the arrow that points at it is Left (`BUG-093`). Compose's own focus search goes by where things
 * are and has always been right. A key read by hand has to be asked the same question.
 *
 * Not for the player's own arrows. Left is back in time in every language, and so is the bar it moves.
 */
internal fun Key.alongTheRow(direction: LayoutDirection): Key = when {
    direction == LayoutDirection.Ltr -> this
    this == Key.DirectionLeft -> Key.DirectionRight
    this == Key.DirectionRight -> Key.DirectionLeft
    else -> this
}
