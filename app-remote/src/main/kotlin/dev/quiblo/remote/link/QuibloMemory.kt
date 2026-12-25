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

import dev.quiblo.core.remote.KnownQuiblo
import dev.quiblo.core.remote.SharedKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.Base64

/** The Quiblos this phone may be the remote of, the last one used first, as they are written down. */
internal object QuibloMemory {

    fun encode(quiblos: List<KnownQuiblo>): String =
        Json.encodeToString(quiblos.map { Written(it.id.asText(), it.name, it.key.bytes.asText()) })

    /** None when [text] is none or makes no sense. */
    fun decode(text: String?): List<KnownQuiblo> = try {
        Json.decodeFromString<List<Written>>(text ?: "[]")
            .map { KnownQuiblo(it.id.asBytes(), it.name, SharedKey(it.key.asBytes())) }
    } catch (_: SerializationException) {
        emptyList()
    }

    @Serializable
    private class Written(val id: String, val name: String, val key: String)

    private fun String.asBytes() = Base64.getDecoder().decode(this)
}

internal fun ByteArray.asText(): String = Base64.getEncoder().encodeToString(this)
