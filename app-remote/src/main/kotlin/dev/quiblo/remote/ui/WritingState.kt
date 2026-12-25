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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.quiblo.core.remote.ButtonState
import dev.quiblo.remote.link.Typing

/** A field here that the one over there follows, letter by letter. */
internal class WritingState(private val onType: (String) -> Unit, private val onErase: (ButtonState) -> Unit) {

    var field by mutableStateOf(TextFieldValue())
        private set

    fun change(next: TextFieldValue) {
        val typing = Typing.between(field.text, next.text)
        field = next
        repeat(typing.erase) {
            onErase(ButtonState.DOWN)
            onErase(ButtonState.UP)
        }
        if (typing.text.isNotEmpty()) onType(typing.text)
    }

    /** The last letter over there, which may be one that was not typed here. */
    fun erase(state: ButtonState) {
        val text = field.text
        if (state != ButtonState.UP && text.isNotEmpty()) {
            val shorter = text.substring(0, text.offsetByCodePoints(text.length, -1))
            field = TextFieldValue(shorter, TextRange(shorter.length))
        }
        onErase(state)
    }

    /** Only here: what was typed stays where it went. */
    fun clear() {
        if (field.text.isNotEmpty()) field = TextFieldValue()
    }
}

@Composable
internal fun rememberWriting(onType: (String) -> Unit, onErase: (ButtonState) -> Unit): WritingState {
    val type by rememberUpdatedState(onType)
    val erase by rememberUpdatedState(onErase)
    return remember { WritingState(onType = { type(it) }, onErase = { erase(it) }) }
}
