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

package dev.quiblo.tv.remote

import dev.quiblo.core.remote.Outgoing

/** How far the television is from being found. */
enum class RadioState {
    STARTING,
    ON,
    OFF,

    /** Android asks before an app may be found by devices nearby, and nobody has said yes. */
    NOT_ALLOWED,

    /** There is no Bluetooth here, or none that others can find. */
    NONE,
}

/** The Bluetooth under Quiblo Remote. Everything about it happens on the main thread. */
internal interface RemoteRadio {

    /** Can be found from now on if this gives [RadioState.ON]. Until [stop], it is told when that changes. */
    fun start(listener: Listener): RadioState

    fun send(outgoing: Outgoing)

    fun stop()

    interface Listener {
        fun onMessage(link: String, message: ByteArray)

        fun onGone(link: String)

        /** Bluetooth was turned on or off, or refused after all: start again to learn which. */
        fun onChange(isRefused: Boolean)
    }
}
