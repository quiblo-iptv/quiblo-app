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

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException

/**
 * The address a phone in the same home can reach this television at, or null when there is none.
 *
 * Only an address of a home network is ever given: the server must not be found from outside, and an address
 * that belongs to a VPN leads a phone nowhere. A cable is preferred to Wi-Fi when a television has both, only
 * because one has to be.
 */
internal fun homeAddress(connections: Map<String, List<InetAddress>> = connections()): InetAddress? = connections
    .mapValues { (_, addresses) -> addresses.firstOrNull { it is Inet4Address && it.isSiteLocalAddress } }
    .filterValues { it != null }
    .minByOrNull { (name, _) -> if (name.startsWith("eth")) 0 else 1 }
    ?.value

/** Every way this device is connected, by the system's name for it. */
private fun connections(): Map<String, List<InetAddress>> = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.isVirtual }
        .associate { it.name to it.inetAddresses.toList() }
} catch (_: SocketException) {
    emptyMap()
}
