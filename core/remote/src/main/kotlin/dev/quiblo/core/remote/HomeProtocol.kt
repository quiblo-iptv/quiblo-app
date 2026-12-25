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

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress

/**
 * How the messages of [RemoteProtocol] get to a Quiblo whose television keeps Bluetooth to itself: over the network at
 * home (`FREEZE.md` Amendment 20). That is an LG for now. What they say, and how it is sealed, is the same.
 *
 * ```
 * phone                                    Quiblo
 * QUESTION, to everybody on the Wi-Fi ->
 *                                  <-      ANSWER, and the number of the port to call
 * a call to that port: every message with its length in the one byte before it
 * nothing, of length 0             ->
 *                                  <-      nothing, of length 0: it is still there
 * ```
 *
 * `web/webos/service/home.js` is Quiblo's end of this.
 */
object HomeProtocol {
    /** Where Quiblo hears the question. The port to call is another one each time. */
    const val PORT: Int = 41926

    /** How often the phone says that it is there. Quiblo gives it up after ten seconds without a word. */
    const val STILL_HERE_MILLIS: Long = 3_000
    const val SILENCE_MILLIS: Int = 8_000

    val QUESTION: ByteArray = "Quiblo Remote 1?".toByteArray()
    private val ANSWER = "Quiblo Remote 1!".toByteArray()

    /** The port to call, or null when [answer] is something else that happened to come here. */
    fun portIn(answer: ByteArray): Int? {
        val isAnswer = answer.size == ANSWER.size + 2 && answer.copyOf(ANSWER.size).contentEquals(ANSWER)
        if (!isAnswer) return null
        val (high, low) = answer.takeLast(2).map { it.toInt() and BYTE }
        return ((high shl Byte.SIZE_BITS) or low).takeIf { it > 0 }
    }

    /** [message] as it goes over the line. */
    fun framed(message: ByteArray): ByteArray = ByteArrayOutputStream(message.size + 1).run {
        write(message.size)
        write(message)
        toByteArray()
    }

    /** The next message, which has nothing in it when it only says that somebody is there. Waits for it. */
    @Throws(IOException::class)
    fun read(from: InputStream): ByteArray {
        val line = DataInputStream(from)
        return ByteArray(line.readUnsignedByte()).also(line::readFully)
    }

    /**
     * Whether [address] is one that no router carries any further. The phone calls no other, so what is typed on it has
     * no way out of the house even if something lies about being a Quiblo.
     */
    fun isAtHome(address: InetAddress): Boolean =
        address is Inet4Address && (address.isSiteLocalAddress || address.isLinkLocalAddress)

    private const val BYTE = 0xFF
}
