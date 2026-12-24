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

package dev.quiblo.tv.setup

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What somebody filled in on their phone: a playlist or an account, a metadata key, or both. */
@Serializable
data class SetupForm(
    val name: String = "",
    val url: String = "",
    val username: String = "",
    val password: String = "",
    val tmdbKey: String = "",
) {
    val hasSource: Boolean get() = url.isNotBlank()
    val isAccount: Boolean get() = username.isNotBlank() || password.isNotBlank()

    /**
     * Whether there is anything here to act on.
     *
     * The rule is the television form's own: an address alone is a playlist, and an account needs both of its
     * halves. A key by itself is enough too, for somebody who came back only for the posters.
     */
    val isComplete: Boolean
        get() = when {
            !hasSource -> !isAccount && tmdbKey.isNotBlank()
            isAccount -> username.isNotBlank() && password.isNotBlank()
            else -> true
        }

    /** Never the values. A form in a log line would be a password in a log line (AC-XT-04). */
    override fun toString(): String = "SetupForm(hasSource=$hasSource, isAccount=$isAccount)"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): SetupForm? = try {
            json.decodeFromString<SetupForm>(text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
