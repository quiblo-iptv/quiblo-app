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

package dev.quiblo.feature.remote

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** What goes over the air, against the usage tables of the USB HID specification. */
class HidReportsTest {

    @Test
    fun `an address is typed a key at a time, with shift where the key needs it`() {
        val presses = pressesFor("aZ:/1").orEmpty()

        assertArrayEquals(byteArrayOf(0, 0, 0x04, 0, 0, 0, 0, 0), presses[0].down)
        assertArrayEquals(byteArrayOf(2, 0, 0x1D, 0, 0, 0, 0, 0), presses[1].down)
        assertArrayEquals(byteArrayOf(2, 0, 0x33, 0, 0, 0, 0, 0), presses[2].down)
        assertArrayEquals(byteArrayOf(0, 0, 0x38, 0, 0, 0, 0, 0), presses[3].down)
        assertArrayEquals(byteArrayOf(0, 0, 0x1E, 0, 0, 0, 0, 0), presses[4].down)
    }

    @Test
    fun `every key comes up again`() {
        val released = ByteArray(8)

        pressesFor("Quiblo 2026!").orEmpty().forEach { assertArrayEquals(released, it.up) }
        assertArrayEquals(ByteArray(2), RemoteKey.BACK.press.up)
    }

    @Test
    fun `everything that can be printed in ASCII has a key`() {
        (' '..'~').forEach { letter -> assertNotNull(pressesFor(letter.toString()), "no key for '$letter'") }
    }

    @Test
    fun `no two characters are the same key`() {
        val reports = (' '..'~').map { pressesFor(it.toString()).orEmpty().single().down.toList() }

        assertEquals(reports.size, reports.toSet().size)
    }

    @Test
    fun `text with a letter no keyboard has is refused whole`() {
        assertNull(pressesFor("abc قناة"))
        assertNull(pressesFor("é"))
    }

    @Test
    fun `back is the media key and not a letter`() {
        assertEquals(CONSUMER_REPORT, RemoteKey.BACK.press.id)
        assertArrayEquals(byteArrayOf(0x24, 0x02), RemoteKey.BACK.press.down)
    }

    /** The sizes the descriptor promises are the sizes that are sent: a set drops a report of any other. */
    @Test
    fun `the reports are as long as the descriptor says`() {
        val bits = reportSizes(HID_DESCRIPTOR)

        assertEquals(bits[KEYBOARD_REPORT], RemoteKey.OK.press.down.size * 8)
        assertEquals(bits[CONSUMER_REPORT], RemoteKey.HOME.press.down.size * 8)
    }

    /** Adds up report size times report count at each input item, which is how a set works it out. */
    private fun reportSizes(descriptor: ByteArray): Map<Int, Int> {
        val sizes = mutableMapOf<Int, Int>()
        var id = 0
        var size = 0
        var count = 0
        var at = 0
        while (at < descriptor.size) {
            val prefix = descriptor[at].toInt() and 0xFF
            val length = (prefix and 0x03).let { if (it == 3) 4 else it }
            val value = (0 until length).sumOf { (descriptor[at + 1 + it].toInt() and 0xFF) shl (8 * it) }
            when (prefix and 0xFC) {
                0x84 -> id = value
                0x74 -> size = value
                0x94 -> count = value
                0x80 -> sizes[id] = (sizes[id] ?: 0) + size * count
            }
            at += 1 + length
        }
        assertEquals(descriptor.size, at)
        return sizes
    }
}
