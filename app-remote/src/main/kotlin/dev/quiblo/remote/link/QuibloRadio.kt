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

package dev.quiblo.remote.link

/** What can carry a message. Which of the two a Quiblo can hear depends on what its television allows an app. */
internal enum class Way { BLUETOOTH, HOME_NETWORK }

/** How one of them is on this phone. */
internal enum class RadioState { ON, OFF, NOT_ALLOWED, NONE }

/**
 * What carries messages to a Quiblo and back. What they say is `:core:remote`.
 *
 * A Quiblo has no address of its own to be remembered by. What Bluetooth calls it changes every few minutes, which is
 * how it keeps from being followed around, and at home it is on another port each time.
 */
internal interface QuibloRadio {

    /** All of it on the main thread. */
    interface Listener {
        /** Something that says it is a Quiblo is near. Told again for as long as it is. */
        fun onFound(address: String)

        /** [call] got through, and there is somebody to talk to. */
        fun onOpen(address: String)

        fun onMessage(address: String, message: ByteArray)

        /** The call is over, or never got through. Not told after [hangUp]. */
        fun onClosed(address: String)

        /** It went on or off. What was open is closed, and nothing is looked for until it is asked to again. */
        fun onChange(state: RadioState)
    }

    fun start(listener: Listener): RadioState

    fun look(isLooking: Boolean)

    fun call(address: String)

    fun send(address: String, message: ByteArray)

    /** Whether something is still waiting to be sent. */
    fun isBehind(address: String): Boolean

    fun hangUp(address: String)

    fun stop()
}
