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

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Where a conversation gets what must not be guessed. A test has its own, so that one can be recorded. */
interface Chance {
    fun nonce(): ByteArray
    fun keyPair(): KeyPair

    companion object {
        val SYSTEM: Chance = object : Chance {
            private val random = SecureRandom()

            override fun nonce() = ByteArray(RemoteProtocol.NONCE_BYTES).also(random::nextBytes)

            override fun keyPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
                initialize(ECGenParameterSpec("secp256r1"), random)
                generateKeyPair()
            }
        }
    }
}

/** The one secret a phone and a Quiblo have together, made when they were paired and kept by both. */
class SharedKey(val bytes: ByteArray) {

    /** How the phone calls itself. It says nothing about the key to somebody who hears it. */
    val phoneId: ByteArray by lazy { derive(bytes, NOTHING, "id").copyOf(RemoteProtocol.ID_BYTES) }

    /** The two seals of one connection. Both nonces are in them, so what was sealed for another opens nothing here. */
    internal fun session(phoneNonce: ByteArray, quibloNonce: ByteArray): Session {
        val salt = phoneNonce + quibloNonce
        return Session(
            toQuiblo = Seal(derive(bytes, salt, "to Quiblo")),
            toPhone = Seal(derive(bytes, salt, "to phone")),
        )
    }

    companion object {
        const val BYTES: Int = 32

        private val NOTHING = ByteArray(BYTES)

        /** Fails when [theirs] is no point of the curve. */
        @Throws(GeneralSecurityException::class)
        internal fun agree(
            own: PrivateKey,
            theirs: ByteArray,
            phoneNonce: ByteArray,
            quibloNonce: ByteArray,
        ): SharedKey {
            val secret = KeyAgreement.getInstance("ECDH").run {
                init(own)
                doPhase(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(P256_HEAD + theirs)), true)
                generateSecret()
            }
            return fromSecret(secret, phoneNonce, quibloNonce)
        }

        internal fun fromSecret(secret: ByteArray, phoneNonce: ByteArray, quibloNonce: ByteArray) =
            SharedKey(derive(secret, phoneNonce + quibloNonce, "pair"))

        /** HKDF with SHA-256, of which one block is all that is ever needed. */
        private fun derive(secret: ByteArray, salt: ByteArray, purpose: String): ByteArray =
            hmac(hmac(salt, secret), "Quiblo Remote 1 $purpose".toByteArray() + 1)

        private fun hmac(key: ByteArray, message: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(key, "HmacSHA256"))
                doFinal(message)
            }
    }
}

internal class Session(val toQuiblo: Seal, val toPhone: Seal)

/**
 * Seals one direction of one connection, or opens it.
 *
 * Each message has the number of its place, and the number is not sent. So one that is lost, said twice, changed, or
 * out of its place does not open, and neither does anything after it.
 */
internal class Seal(private val key: ByteArray) {
    private var count = 0L

    fun close(message: ByteArray): ByteArray = cipher(Cipher.ENCRYPT_MODE).doFinal(message)

    @Throws(GeneralSecurityException::class)
    fun open(sealed: ByteArray): ByteArray = cipher(Cipher.DECRYPT_MODE).doFinal(sealed)

    private fun cipher(mode: Int): Cipher {
        val nonce = ByteBuffer.allocate(CIPHER_NONCE_BYTES).putInt(0).putLong(count++).array()
        return chaCha20Poly1305().apply { init(mode, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(nonce)) }
    }

    private companion object {
        const val CIPHER_NONCE_BYTES = 12

        /** One cipher under two names: Android's own, and the JDK's that the tests run on. */
        fun chaCha20Poly1305(): Cipher = try {
            Cipher.getInstance("ChaCha20/Poly1305/NoPadding")
        } catch (_: GeneralSecurityException) {
            Cipher.getInstance("ChaCha20-Poly1305")
        }
    }
}

/** What stands before a P-256 point when Java writes a public key down (RFC 5480). */
private val P256_HEAD = "3059301306072a8648ce3d020106082a8648ce3d030107034200"
    .chunked(2) { it.toString().toInt(HEX).toByte() }
    .toByteArray()
private const val HEX = 16

/** The bare point. */
internal fun KeyPair.publicBytes(): ByteArray = public.encoded.copyOfRange(P256_HEAD.size, public.encoded.size)

internal fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").run {
        parts.forEach(::update)
        digest()
    }

/** The six digits on both screens. They differ when somebody in the middle has given each side a key of their own. */
internal fun numberOf(
    phoneKey: ByteArray,
    quibloKey: ByteArray,
    phoneNonce: ByteArray,
    quibloNonce: ByteArray,
): String {
    val hash = sha256("Quiblo Remote 1 number".toByteArray(), phoneKey, quibloKey, phoneNonce, quibloNonce)
    val number = (ByteBuffer.wrap(hash).int.toLong() and UNSIGNED_INT) % NUMBERS
    return number.toString().padStart(DIGITS, '0')
}

private const val UNSIGNED_INT = 0xFFFFFFFFL
private const val NUMBERS = 1_000_000L
private const val DIGITS = 6
