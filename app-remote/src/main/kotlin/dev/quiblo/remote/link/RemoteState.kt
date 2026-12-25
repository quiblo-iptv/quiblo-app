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

import dev.quiblo.core.remote.RemoteButton

/** What there is to show. */
internal data class RemoteState(
    /** Nothing before the app has asked. */
    val radios: Map<Way, RadioState> = emptyMap(),
    val quiblos: List<ListedQuiblo> = emptyList(),
    val step: Step = Step.Looking(),
)

internal data class ListedQuiblo(
    val id: String,
    val name: String,
    /** This phone was paired with it. */
    val isKnown: Boolean,
    val isNear: Boolean,
    /** It is connected to as soon as it is found. */
    val isAwaited: Boolean = false,
)

internal sealed interface Step {
    /** [notice] is why the last one did not work. */
    data class Looking(val notice: Notice? = null) : Step

    data class Connecting(val name: String) : Step

    /** The same [number] has to be on both screens. [isConfirmed] is a yes on this one. */
    data class Comparing(val name: String, val number: String, val isConfirmed: Boolean = false) : Step

    data class Connected(val name: String, val buttons: Set<RemoteButton>) : Step
}

internal data class Notice(val reason: Reason, val name: String) {
    enum class Reason {
        /** It did not answer, or went away in the middle. */
        LOST,

        /** Somebody said no over there. */
        REFUSED,

        /** The page that lets a new phone in is not open there. */
        NOT_WAITING,

        /** One of the two is too old for the other. */
        OTHER_VERSION,
    }
}
