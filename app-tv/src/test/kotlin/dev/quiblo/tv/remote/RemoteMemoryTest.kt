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
import dev.quiblo.core.remote.SharedKey
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** What the television still knows of its phones the next time it is on (FEAT-052). */
class RemoteMemoryTest {

    @Test
    fun `phones are there again, whatever they are called`() {
        val key = ByteArray(SharedKey.BYTES) { it.toByte() }
        val name = "تليفون \"A\"\n{}"
        val memory = RemoteMemory.decode(null).with(listOf(KnownPhone(name, SharedKey(key))))

        val again = RemoteMemory.decode(memory.encode())

        assertArrayEquals(memory.id, again.id)
        assertEquals(name, again.phones.single().name)
        assertArrayEquals(key, again.phones.single().key.bytes)
    }

    @Test
    fun `what makes no sense is a television nobody knows, and never the same one`() {
        val first = RemoteMemory.decode("{\"id\":")
        val second = RemoteMemory.decode("")

        assertEquals(emptyList<KnownPhone>(), first.phones + second.phones)
        assertFalse(first.id.contentEquals(second.id))
    }
}
