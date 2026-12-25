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
import java.security.GeneralSecurityException
import java.util.UUID

/**
 * What Quiblo Remote and Quiblo say to each other over Bluetooth Low Energy (`FREEZE.md` Amendment 19). An LG has it
 * over the network at home instead, which is [HomeProtocol].
 *
 * Quiblo is the one that is found: it offers [SERVICE], the phone writes to [TO_QUIBLO] and hears from [TO_PHONE].
 * One write or one notification is one message, and its first byte says which. None is longer than
 * [MAX_MESSAGE_BYTES], so nothing is ever cut in two.
 *
 * ```
 * phone                                    Quiblo
 * HELLO version                    ->
 *                                  <-      QUIBLO version, id, buttons, name
 *
 * the first time:
 * PAIR hash of (public key, nonce), name ->
 *                                  <-      ANSWER public key, nonce
 * REVEAL public key, nonce         ->
 *            both show the same six digits, and somebody says yes to them on both
 *                                  <-      YES
 *
 * every time:
 * OPEN phone id, nonce             ->
 *                                  <-      OPENED nonce, sealed name
 * SEALED here, a button or a text  ->
 * ```
 *
 * The phone's promise in PAIR is what makes six digits enough: whoever stands in the middle has to choose a key before
 * hearing the other's, and has one guess in a million rather than as many as a computer can make.
 *
 * `web/desktop/src-tauri/bridge/src/remote.rs` is Quiblo's end of this on a computer.
 */
object RemoteProtocol {
    val SERVICE: UUID = UUID.fromString("4b22a69e-4cba-4656-91e0-b00fc16bb61c")
    val TO_QUIBLO: UUID = UUID.fromString("dee0a4a9-13ae-4127-8529-2313daf4b6d2")
    val TO_PHONE: UUID = UUID.fromString("59682d52-d00b-49da-b86b-1f02ec84e075")

    const val VERSION: Int = 1

    /** What a link has to carry at once. Bluetooth takes three bytes of it for itself. */
    const val NEEDED_MTU: Int = 160
    const val MAX_MESSAGE_BYTES: Int = NEEDED_MTU - 3

    /** A name is for somebody to read, so what does not fit is left out. */
    const val MAX_NAME_BYTES: Int = 48
    const val ID_BYTES: Int = 8

    internal const val NONCE_BYTES = 16
    internal const val HASH_BYTES = 32

    /** An uncompressed point of P-256. */
    internal const val PUBLIC_KEY_BYTES = 65

    /** Of a longer text there are several, each whole letters. */
    internal const val MAX_TEXT_BYTES = 120
}

/** What a phone can press. A button's number is its place here, so a new one goes last. */
enum class RemoteButton {
    UP, DOWN, LEFT, RIGHT, OK, BACK, PLAY_PAUSE, REWIND, FORWARD, CHANNEL_UP, CHANNEL_DOWN, ERASE, VOLUME_UP,
    VOLUME_DOWN, MUTE,
}

/** [REPEAT] is still down. The numbers are their places here. */
enum class ButtonState { DOWN, REPEAT, UP }

/** One message as it was written, before anybody has believed it. */
internal class Message(val kind: Kind, private val body: ByteArray) {

    enum class Kind(val number: Byte) {
        HELLO(1),
        PAIR(2),
        REVEAL(3),
        OPEN(4),
        SEALED(5),
        QUIBLO(17),
        ANSWER(18),
        YES(19),
        NO(20),
        OPENED(21),

        /** The phone was forgotten, or never known. */
        UNKNOWN(22),

        /** Nobody is waiting for a new phone. */
        CLOSED(23),

        /** Quiblo hangs up. Not every radio can do that by itself, so the phone is told to. */
        BYE(24),
    }

    private var at = 0

    fun take(count: Int): ByteArray {
        if (body.size - at < count) throw NoSense()
        return body.copyOfRange(at, at + count).also { at += count }
    }

    fun rest(): ByteArray = body.copyOfRange(at, body.size).also { at = body.size }

    companion object {
        fun of(kind: Kind, vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().run {
            write(kind.number.toInt())
            parts.forEach { write(it) }
            toByteArray()
        }

        fun read(bytes: ByteArray): Message {
            if (bytes.size > RemoteProtocol.MAX_MESSAGE_BYTES) throw NoSense()
            val kind = Kind.entries.firstOrNull { it.number == bytes.firstOrNull() } ?: throw NoSense()
            return Message(kind, bytes.copyOfRange(1, bytes.size))
        }
    }
}

/** What came is no message, or not one for now. Whoever sent it is hung up on. */
internal class NoSense : GeneralSecurityException()

/** What is inside a sealed message from the phone. */
internal sealed interface Press {
    /** Says that the phone is there and has the key, and presses nothing. */
    data object Here : Press

    data class Button(val button: RemoteButton, val state: ButtonState) : Press

    class Text(val text: String) : Press

    fun toBytes(): ByteArray = when (this) {
        Here -> byteArrayOf(HERE)
        is Button -> byteArrayOf(BUTTON, button.ordinal.toByte(), state.ordinal.toByte())
        is Text -> byteArrayOf(TEXT) + text.toByteArray()
    }

    companion object {
        private const val HERE: Byte = 0
        private const val BUTTON: Byte = 1
        private const val TEXT: Byte = 2

        /** Null for what a newer phone may say and this does not know: it is left out, and is no reason to hang up. */
        fun read(bytes: ByteArray): Press? = when (bytes.firstOrNull()) {
            HERE -> Here
            BUTTON -> {
                val button = bytes.getOrNull(1)?.let { RemoteButton.entries.getOrNull(it.toInt()) }
                val state = bytes.getOrNull(2)?.let { ButtonState.entries.getOrNull(it.toInt()) }
                if (button != null && state != null) Button(button, state) else null
            }
            TEXT -> Text(String(bytes, 1, bytes.size - 1))
            else -> null
        }
    }
}

/** [this] in as many bytes as fit, without half a letter at the end. */
internal fun String.fitting(bytes: Int): String = pieces(bytes).firstOrNull().orEmpty()

/** [this] in pieces of at most [bytes] each, cut between letters. */
internal fun String.pieces(bytes: Int): List<String> {
    val pieces = mutableListOf<String>()
    var from = 0
    var size = 0
    var at = 0
    while (at < length) {
        val letter = Character.charCount(codePointAt(at))
        val cost = substring(at, at + letter).toByteArray().size
        if (size + cost > bytes) {
            pieces += substring(from, at)
            from = at
            size = 0
        }
        size += cost
        at += letter
    }
    if (from < length) pieces += substring(from)
    return pieces
}
