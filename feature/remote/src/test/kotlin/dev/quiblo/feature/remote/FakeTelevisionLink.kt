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

package dev.quiblo.feature.remote

import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeTelevisionLink : TelevisionLink {
    override val state = MutableStateFlow<LinkState>(LinkState.Closed)
    val pressed = mutableListOf<RemoteKey>()
    val typed = mutableListOf<String>()

    override fun open() = Unit

    override fun connect(television: Television) {
        state.value = LinkState.Connected(television)
    }

    override suspend fun press(key: RemoteKey) {
        pressed += key
    }

    override suspend fun type(text: String): Boolean {
        val isTypable = pressesFor(text) != null
        if (isTypable) typed += text
        return isTypable
    }

    override fun close() {
        state.value = LinkState.Closed
    }
}
