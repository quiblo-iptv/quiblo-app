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
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuibloMemoryTest {

    @Test
    fun `what is written is read in the same order`() {
        val quiblos = listOf(quiblo(1, "غرفة المعيشة"), quiblo(2, "Desk"))

        val read = QuibloMemory.decode(QuibloMemory.encode(quiblos))

        assertEquals(quiblos.map { it.name }, read.map { it.name })
        assertArrayEquals(quiblos[0].id, read[0].id)
        assertArrayEquals(quiblos[1].key.bytes, read[1].key.bytes)
    }

    @Test
    fun `nothing, or nonsense, is nobody`() {
        assertTrue(QuibloMemory.decode(null).isEmpty())
        assertTrue(QuibloMemory.decode("{not json").isEmpty())
    }

    private fun quiblo(number: Byte, name: String) =
        KnownQuiblo(byteArrayOf(number), name, SharedKey(ByteArray(SharedKey.BYTES) { number }))
}
