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

import kotlinx.coroutines.flow.StateFlow

/** A set this phone has been paired with. */
data class Television(val address: String, val name: String)

sealed interface LinkState {
    /** Nothing has been asked of Bluetooth: the screen is not open, or the permission has not been given. */
    data object Closed : LinkState

    data object BluetoothOff : LinkState

    /** This phone cannot be a keyboard. Some makers leave that part of Bluetooth out. */
    data object Unsupported : LinkState

    /** Waiting to be found, or to be told which of [known] to go to. */
    data class Waiting(val known: List<Television>) : LinkState

    data class Connecting(val television: Television) : LinkState

    data class Connected(val television: Television) : LinkState
}

/** The phone as a Bluetooth keyboard (`FREEZE.md` Amendment 16). */
interface TelevisionLink {
    val state: StateFlow<LinkState>

    /** Offers the phone as a keyboard, which a set can then find or that [connect] takes to one. */
    fun open()

    fun connect(television: Television)

    /** One key, down and up. */
    suspend fun press(key: RemoteKey)

    /** False when [text] has something in it that no key types, and then none of it was sent. */
    suspend fun type(text: String): Boolean

    /** Lets go of the set and stops being a keyboard. */
    fun close()
}
