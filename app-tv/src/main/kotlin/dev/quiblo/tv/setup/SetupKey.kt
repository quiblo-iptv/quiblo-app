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

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The key one QR code carries, and what it opens.
 *
 * The page a phone is given travels over plain HTTP, because a television has no certificate a browser would
 * accept for its address. So the form is sealed on the phone before it is sent. The key is in the part of the
 * link after `#`, which a browser never sends anywhere: it goes from the television's glass to the phone's
 * camera, and nobody else on the network has it.
 *
 * That answers both questions there are. A neighbour on the same Wi-Fi cannot read the password, and cannot
 * add a playlist of their own to somebody else's television. What it does not answer is somebody who controls
 * the network itself and changes the page on its way to the phone; only a certificate would.
 */
internal class SetupKey(private val bytes: ByteArray) {

    /** As it is written after the `#`. */
    fun asText(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /** What was sealed, or null when it was not sealed with this key. */
    fun open(sealed: String): String? = try {
        val message = Base64.getUrlDecoder().decode(sealed.trim())
        if (message.size <= NONCE_BYTES) {
            null
        } else {
            val cipher = chaCha20Poly1305()
            val nonce = IvParameterSpec(message, 0, NONCE_BYTES)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes, "ChaCha20"), nonce)
            cipher.doFinal(message, NONCE_BYTES, message.size - NONCE_BYTES).toString(Charsets.UTF_8)
        }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        // Not base64 at all.
        null
    }

    companion object {
        fun random(): SetupKey = SetupKey(ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes))

        private const val KEY_BYTES = 32
        private const val NONCE_BYTES = 12

        /** One cipher under two names: Android's own, and the JDK's that the tests run on. */
        private fun chaCha20Poly1305(): Cipher = try {
            Cipher.getInstance("ChaCha20/Poly1305/NoPadding")
        } catch (_: GeneralSecurityException) {
            Cipher.getInstance("ChaCha20-Poly1305")
        }
    }
}
