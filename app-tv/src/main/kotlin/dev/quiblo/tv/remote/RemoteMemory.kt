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

import dev.quiblo.core.remote.KnownPhone
import dev.quiblo.core.remote.RemoteProtocol
import dev.quiblo.core.remote.SharedKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64

/** What Quiblo Remote knows this television by, and the phones that may be its remote. */
internal class RemoteMemory(val id: ByteArray, val phones: List<KnownPhone>) {

    fun with(phones: List<KnownPhone>) = RemoteMemory(id, phones)

    fun encode(): String {
        val written = phones.map { Phone(it.name, it.key.bytes.asText()) }
        return Json.encodeToString(Written(id.asText(), written))
    }

    @Serializable
    private class Written(val id: String, val phones: List<Phone>)

    @Serializable
    private class Phone(val name: String, val key: String)

    companion object {
        /** Starts again from nothing when [text] is none or makes no sense. */
        fun decode(text: String?): RemoteMemory = try {
            val written = Json.decodeFromString<Written>(text.orEmpty())
            RemoteMemory(written.id.asBytes(), written.phones.map { KnownPhone(it.name, SharedKey(it.key.asBytes())) })
        } catch (_: SerializationException) {
            RemoteMemory(ByteArray(RemoteProtocol.ID_BYTES).also(SecureRandom()::nextBytes), emptyList())
        }

        private fun ByteArray.asText() = Base64.getEncoder().encodeToString(this)
        private fun String.asBytes() = Base64.getDecoder().decode(this)
    }
}
