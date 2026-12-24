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

package dev.quiblo.source.xtream

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.Base64

/**
 * This guide text decoded from base64, or as it is when it was not encoded.
 *
 * Panels usually base64-encode programme titles, but not all of them do, and some do it
 * inconsistently within one response, so each value is judged by itself.
 *
 * **Plain words are valid base64** (`BUG-084`). It is only letters and digits, so *News* decodes, to three
 * bytes that are no text at all, and *Kids* to `*'l`. What was decoded is believed only when it is
 * UTF-8 without a control character in it, and then only when the value was padded, which no plain
 * title is, or when it reads as text: two characters in three letters, digits or spaces.
 */
internal fun String.decodedGuideText(): String {
    val decoded = decodedAsText() ?: return this
    val ordinary = decoded.count { it.isLetterOrDigit() || it == ' ' }
    val believed = endsWith('=') ||
        length >= SHORTEST_ENCODING && ordinary * ORDINARY_OUT_OF >= decoded.length * ORDINARY
    return if (believed) decoded else this
}

/** The bytes this encodes as UTF-8 text, or null when it encodes none. */
@Suppress("SwallowedException") // Not being base64, or not being text, is the answer and not an error.
private fun String.decodedAsText(): String? = try {
    // A decoder of its own, because `String(bytes, UTF_8)` replaces what it cannot read with `�` and
    // calls that a success.
    val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Base64.getDecoder().decode(this))).toString()
    text.takeIf { it.none { char -> char.isISOControl() && char !in LINE_BREAKS } }
} catch (_: IllegalArgumentException) {
    null
} catch (_: CharacterCodingException) {
    null
}

private const val LINE_BREAKS = "\n\r\t"

/** Three bytes make four characters. Anything shorter has lost its padding, or never was one. */
private const val SHORTEST_ENCODING = 4
private const val ORDINARY = 2
private const val ORDINARY_OUT_OF = 3
