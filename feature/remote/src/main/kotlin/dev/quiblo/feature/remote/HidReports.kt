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

/**
 * A press of one key, in the words a Bluetooth keyboard uses.
 *
 * [id] is one of the two reports that [HID_DESCRIPTOR] promises, and [down] and [up] are what is sent when the key
 * goes down and when it comes up again.
 */
internal class HidPress(val id: Int, val down: ByteArray, val up: ByteArray)

/**
 * What the phone says it is: a keyboard, and the media and navigation keys that keyboards have beside the letters.
 *
 * Nothing in it is ours. It is the arrangement of the USB HID specification, appendix B.1, followed by one 16-bit
 * key of the *Consumer* page. **No mouse, on purpose**: a set that is told there is one draws a pointer and stops
 * moving its focus with the arrows.
 */
internal val HID_DESCRIPTOR: ByteArray = intArrayOf(
    // Usage page (Generic Desktop), usage (Keyboard), collection (Application), report 1.
    0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, KEYBOARD_REPORT,
    // Eight modifiers, a bit each.
    0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
    // One byte nobody uses.
    0x75, 0x08, 0x95, 0x01, 0x81, 0x01,
    // Six keys at once.
    0x19, 0x00, 0x29, 0x65, 0x15, 0x00, 0x25, 0x65, 0x75, 0x08, 0x95, 0x06, 0x81, 0x00, 0xC0,
    // Usage page (Consumer), usage (Consumer Control), collection (Application), report 2, one key of 16 bits.
    0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, CONSUMER_REPORT,
    0x19, 0x00, 0x2A, 0xFF, 0x03, 0x15, 0x00, 0x26, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00, 0xC0,
).toBytes()

internal const val KEYBOARD_REPORT = 1
internal const val CONSUMER_REPORT = 2

/** The keys of the pad. */
enum class RemoteKey(internal val press: HidPress) {
    UP(key(0x52)),
    DOWN(key(0x51)),
    LEFT(key(0x50)),
    RIGHT(key(0x4F)),
    OK(key(0x28)),
    ERASE(key(0x2A)),

    /** *AC Back*, which Linux, and so Android TV, webOS and Tizen, calls `KEY_BACK`. */
    BACK(consumer(0x224)),
    HOME(consumer(0x223)),

    /** For a set that takes the key above for nothing. */
    ESCAPE(key(0x29)),
    PLAY_PAUSE(consumer(0xCD)),
    REWIND(consumer(0xB4)),
    FORWARD(consumer(0xB3)),
    VOLUME_UP(consumer(0xE9)),
    VOLUME_DOWN(consumer(0xEA)),
    MUTE(consumer(0xE2)),
}

/**
 * The presses that write [text], or null when there is a letter in it that a keyboard does not have.
 *
 * **A keyboard sends keys and not letters**, and it is the set that decides which letter a key is. These are the keys
 * of the American arrangement, which a television takes a keyboard to have until it is told something else, and
 * which has everything an address, a username or a password is made of. Arabic is not on it: there is no key to
 * send, so the caller is told so instead of the set being sent something else.
 */
internal fun pressesFor(text: String): List<HidPress>? {
    val presses = text.map { letter -> pressFor(letter) }
    return presses.filterNotNull().takeIf { it.size == presses.size }
}

private fun pressFor(letter: Char): HidPress? = when (letter) {
    in 'a'..'z' -> key(LETTER_A + (letter - 'a'))
    in 'A'..'Z' -> key(LETTER_A + (letter - 'A'), SHIFT)
    in '1'..'9' -> key(DIGIT_ONE + (letter - '1'))
    else -> PLAIN.indexOf(letter).takeIf { it >= 0 }?.let { key(SIGNS[it]) }
        ?: SHIFTED.indexOf(letter).takeIf { it >= 0 }?.let { key(SHIFTED_SIGNS[it], SHIFT) }
}

private fun key(usage: Int, modifiers: Int = 0) =
    HidPress(KEYBOARD_REPORT, keyboardReport(modifiers, usage), keyboardReport(0, 0))

private fun keyboardReport(modifiers: Int, usage: Int): ByteArray =
    intArrayOf(modifiers, 0, usage, 0, 0, 0, 0, 0).toBytes()

private fun consumer(usage: Int) =
    HidPress(CONSUMER_REPORT, intArrayOf(usage and BYTE, usage shr BYTE_BITS).toBytes(), ByteArray(2))

private fun IntArray.toBytes(): ByteArray = ByteArray(size) { this[it].toByte() }

private const val LETTER_A = 0x04
private const val DIGIT_ONE = 0x1E
private const val SHIFT = 0x02
private const val BYTE = 0xFF
private const val BYTE_BITS = 8

/** Each sign, and in the same place below it the key it is on. */
private const val PLAIN = "0 -=[]\\;'`,./"
private val SIGNS = intArrayOf(0x27, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
private const val SHIFTED = "!@#$%^&*()_+{}|:\"~<>?"
private val SHIFTED_SIGNS = intArrayOf(
    0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27,
    0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38,
)
