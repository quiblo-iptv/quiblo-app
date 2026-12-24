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

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties

/**
 * Pressing Down into a form's row of buttons lands on [button], whichever of them is nearest.
 *
 * A field is wider than the button under its left edge, so the nearest one is the one under its middle. On
 * the playlist form that was *Not now*: a viewer who typed an address and a password with a remote, pressed
 * Down and then OK, lost all of it (`BUG-117`).
 */
internal fun Modifier.downLandsOn(button: FocusRequester): Modifier = this
    .focusProperties {
        onEnter = { if (requestedFocusDirection == FocusDirection.Down) button.requestFocus() }
    }
    .focusGroup()
