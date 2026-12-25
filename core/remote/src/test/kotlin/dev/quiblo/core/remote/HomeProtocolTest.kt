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

package dev.quiblo.core.remote

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.EOFException
import java.net.InetAddress

/** `web/test/platform/webos-service.test.ts` has the same words for the other end. */
class HomeProtocolTest {

    @Test
    fun `the answer has the port to call, and nothing else is an answer`() {
        val port = byteArrayOf(0x9F.toByte(), 0xA0.toByte())
        assertEquals(40_864, HomeProtocol.portIn("Quiblo Remote 1!".toByteArray() + port))
        assertNull(HomeProtocol.portIn("Quiblo Remote 2!".toByteArray() + byteArrayOf(1, 1)))
        assertNull(HomeProtocol.portIn("Quiblo Remote 1!".toByteArray() + byteArrayOf(0, 0)))
        assertNull(HomeProtocol.portIn(HomeProtocol.QUESTION))
        assertNull(HomeProtocol.portIn(ByteArray(0)))
    }

    @Test
    fun `messages come off the line as they went on, and an empty one is one too`() {
        val longest = ByteArray(RemoteProtocol.MAX_MESSAGE_BYTES) { it.toByte() }
        val sent = listOf(byteArrayOf(1, 2, 3), ByteArray(0), longest)

        val line = sent.map(HomeProtocol::framed).reduce(ByteArray::plus).inputStream()

        sent.forEach { assertArrayEquals(it, HomeProtocol.read(line)) }
        assertThrows(EOFException::class.java) { HomeProtocol.read(line) }
        assertThrows(EOFException::class.java) { HomeProtocol.read(byteArrayOf(4, 1).inputStream()) }
    }

    @Test
    fun `only an address of the house is one to call`() {
        listOf("192.168.1.14", "10.0.0.2", "172.16.4.4", "169.254.1.1")
            .forEach { assertTrue(HomeProtocol.isAtHome(InetAddress.getByName(it)), it) }
        listOf("8.8.8.8", "172.32.0.1", "127.0.0.1", "2001:db8::1")
            .forEach { assertFalse(HomeProtocol.isAtHome(InetAddress.getByName(it)), it) }
    }
}
