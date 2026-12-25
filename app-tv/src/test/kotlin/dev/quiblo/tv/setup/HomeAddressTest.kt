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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.net.InetAddress

/** FEAT-044: the code leads to this television from inside the home, or there is no code. */
class HomeAddressTest {

    @Test
    fun `a home address is found, a cable before Wi-Fi`() {
        val wifi = "wlan0" to listOf(address("fe80::1"), address("192.168.1.20"))
        val cable = "eth0" to listOf(address("10.0.0.7"))

        assertEquals("192.168.1.20", homeAddress(mapOf(wifi))?.hostAddress)
        assertEquals("10.0.0.7", homeAddress(mapOf(wifi, cable))?.hostAddress)
    }

    @Test
    fun `an address anybody could reach is never given`() {
        assertNull(homeAddress(mapOf("wlan0" to listOf(address("203.0.113.5"), address("2001:db8::1")))))
        assertNull(homeAddress(emptyMap()))
    }

    private fun address(text: String): InetAddress = InetAddress.getByName(text)
}
