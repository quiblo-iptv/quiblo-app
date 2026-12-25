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

import java.io.DataInputStream
import java.io.InputStream

/** One request, as much of it as [SetupServer] looks at. */
internal data class SetupRequest(val method: String, val path: String, val body: String) {

    companion object {
        /** Far more than a browser sends, and little enough that nobody can fill a television's memory with it. */
        private const val MAX_HEAD_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 32 * 1024
        private const val END_OF_HEAD = "\r\n\r\n"
        private const val REQUEST_LINE_PARTS = 3

        /** Null for anything that is not a small, well-formed request. */
        fun read(input: InputStream): SetupRequest? {
            val head = readHead(input) ?: return null
            val lines = head.split("\r\n")
            val requestLine = lines.first().split(' ')
            val length = lines.firstNotNullOfOrNull { it.contentLength() } ?: 0
            if (requestLine.size != REQUEST_LINE_PARTS || length !in 0..MAX_BODY_BYTES) return null

            // Throws when the sender stopped half way, which is an answer nobody is waiting for.
            val body = ByteArray(length).also { DataInputStream(input).readFully(it) }
            return SetupRequest(
                method = requestLine[0],
                path = requestLine[1].substringBefore('?'),
                body = body.toString(Charsets.UTF_8),
            )
        }

        private fun readHead(input: InputStream): String? {
            val head = StringBuilder()
            var next = input.read()
            while (next >= 0 && head.length < MAX_HEAD_BYTES) {
                head.append(next.toChar())
                if (next == '\n'.code && head.endsWith(END_OF_HEAD)) return head.removeSuffix(END_OF_HEAD).toString()
                next = input.read()
            }
            return null
        }

        private fun String.contentLength(): Int? {
            val (name, value) = split(':', limit = 2).takeIf { it.size == 2 } ?: return null
            // A length that is not a number is not nothing: it is refused rather than read as an empty body.
            return if (name.equals("Content-Length", ignoreCase = true)) value.trim().toIntOrNull() ?: -1 else null
        }
    }
}
