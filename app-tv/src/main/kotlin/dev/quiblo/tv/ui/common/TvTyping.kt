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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * The field the remote is on, for letters that come from Quiblo Remote and not from a keyboard.
 *
 * They go in whether or not the field was pressed: the phone has a keyboard of its own, and pressing the field would
 * put the television's over half the screen.
 */
class TvTyping {
    private var focused: Field? = null

    /** Whether the field has been pressed, and the television's own keyboard is there too. */
    val isEditing: Boolean get() = focused?.isEditing == true

    fun type(text: String) = focused?.onTyped?.invoke(text) ?: Unit

    /** Takes the letter before the cursor away. */
    fun erase() = focused?.onTyped?.invoke(null) ?: Unit

    internal class Field(val isEditing: Boolean, val onTyped: (String?) -> Unit)

    internal fun take(next: Field) {
        focused = next
    }

    internal fun leave(former: Field) {
        if (focused === former) focused = null
    }
}

val LocalTvTyping = staticCompositionLocalOf { TvTyping() }

/** Has [onTyped] told what Quiblo Remote types for as long as this field has the focus, or null for a letter to go. */
@Composable
internal fun WhileFocused(isFocused: Boolean, isEditing: Boolean, onTyped: (String?) -> Unit) {
    val typing = LocalTvTyping.current
    val latest by rememberUpdatedState(onTyped)
    if (isFocused) {
        DisposableEffect(typing, isEditing) {
            val field = TvTyping.Field(isEditing) { latest(it) }
            typing.take(field)
            onDispose { typing.leave(field) }
        }
    }
}

/** With [text] where the next letter goes, or without the letter before it when that is null. */
internal fun TextFieldValue.typed(text: String?): TextFieldValue {
    val start = when {
        text != null || !selection.collapsed -> selection.min
        selection.min == 0 -> 0
        else -> this.text.offsetByCodePoints(selection.min, -1)
    }
    val added = text.orEmpty()
    return TextFieldValue(this.text.replaceRange(start, selection.max, added), TextRange(start + added.length))
}
