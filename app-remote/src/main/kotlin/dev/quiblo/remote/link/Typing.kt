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

/** What has to be erased at the end of a field over there, and then typed, to follow one here. */
internal data class Typing(val erase: Int, val text: String) {
    companion object {
        /** A letter goes whole, however many characters it is written down with. */
        fun between(before: String, after: String): Typing {
            val same = before.commonPrefixWith(after).length
            return Typing(before.codePointCount(same, before.length), after.substring(same))
        }
    }
}
