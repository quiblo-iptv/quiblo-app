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

import java.security.GeneralSecurityException
import java.security.KeyPair

/** A phone that may be the remote. */
class KnownPhone(val name: String, val key: SharedKey)

/** What Quiblo is to a phone. */
class QuibloCard(val id: ByteArray, val name: String, val buttons: Set<RemoteButton>)

/** What came of one message. */
class Heard<out E>(
    /** To be sent back. */
    val answer: ByteArray? = null,
    val event: E? = null,
    /** The other side broke the rules or has nothing more to say: hang up, once [answer] is out. */
    val isOver: Boolean = false,
)

sealed interface QuibloEvent {
    /** [number] is to be shown with a question. The answer is [QuibloSide.accept] or [QuibloSide.refuse]. */
    data class Asked(val phone: String, val number: String) : QuibloEvent

    /** A phone that Quiblo knows is the remote now, and has shown that it has the key. */
    data class Connected(val phone: KnownPhone) : QuibloEvent

    data class Pressed(val button: RemoteButton, val state: ButtonState) : QuibloEvent

    /** For the field that has the focus. Kept out of `toString`, because it may be a password. */
    class Typed(val text: String) : QuibloEvent
}

/**
 * Quiblo's end of one connection: bytes in, bytes out. It knows nothing of the radio, and one is made for each phone
 * that comes near. The rules are at [RemoteProtocol].
 */
class QuibloSide(
    private val card: QuibloCard,
    private val phones: () -> List<KnownPhone>,
    /** Whether somebody is looking at the screen that asks for a new phone. */
    private val isWaitingForNew: () -> Boolean,
    private val chance: Chance = Chance.SYSTEM,
) {
    private var pairing: Pairing? = null
    private var asked: KnownPhone? = null
    private var open: Pair<KnownPhone, Session>? = null
    private var isConnected = false

    fun receive(bytes: ByteArray): Heard<QuibloEvent> = try {
        val message = Message.read(bytes)
        when (message.kind) {
            Message.Kind.HELLO -> Heard(introduce())
            Message.Kind.PAIR -> pair(message)
            Message.Kind.REVEAL -> reveal(message)
            Message.Kind.OPEN -> open(message)
            Message.Kind.SEALED -> press(message)
            else -> throw NoSense()
        }
    } catch (_: GeneralSecurityException) {
        Heard(goodbye(), isOver = true)
    }

    fun goodbye(): ByteArray = Message.of(Message.Kind.BYE)

    /** Somebody said yes at the television. Gives what to send, and the phone to remember. */
    fun accept(): Pair<ByteArray, KnownPhone>? = asked?.let {
        asked = null
        Message.of(Message.Kind.YES) to it
    }

    fun refuse(): ByteArray {
        asked = null
        return Message.of(Message.Kind.NO)
    }

    private fun introduce(): ByteArray {
        val buttons = card.buttons.fold(0) { all, button -> all or (1 shl button.ordinal) }
        return Message.of(
            Message.Kind.QUIBLO,
            byteArrayOf(RemoteProtocol.VERSION.toByte()),
            card.id,
            byteArrayOf((buttons shr Byte.SIZE_BITS).toByte(), buttons.toByte()),
            card.name.fitting(RemoteProtocol.MAX_NAME_BYTES).toByteArray(),
        )
    }

    private fun pair(message: Message): Heard<QuibloEvent> {
        val promise = message.take(RemoteProtocol.HASH_BYTES)
        if (!isWaitingForNew()) return Heard(Message.of(Message.Kind.CLOSED), isOver = true)
        val mine = Pairing(promise, String(message.rest()).trim(), chance.keyPair(), chance.nonce())
        pairing = mine
        asked = null
        return Heard(Message.of(Message.Kind.ANSWER, mine.keys.publicBytes(), mine.nonce))
    }

    private fun reveal(message: Message): Heard<QuibloEvent> {
        val mine = pairing ?: throw NoSense()
        pairing = null
        val phoneKey = message.take(RemoteProtocol.PUBLIC_KEY_BYTES)
        val phoneNonce = message.take(RemoteProtocol.NONCE_BYTES)
        if (!sha256(phoneKey, phoneNonce).contentEquals(mine.promise)) throw NoSense()
        asked = KnownPhone(mine.phone, SharedKey.agree(mine.keys.private, phoneKey, phoneNonce, mine.nonce))
        val number = numberOf(phoneKey, mine.keys.publicBytes(), phoneNonce, mine.nonce)
        return Heard(event = QuibloEvent.Asked(mine.phone, number))
    }

    private fun open(message: Message): Heard<QuibloEvent> {
        val id = message.take(RemoteProtocol.ID_BYTES)
        val phoneNonce = message.take(RemoteProtocol.NONCE_BYTES)
        isConnected = false
        val phone = phones().firstOrNull { it.key.phoneId.contentEquals(id) }
            ?: return Heard(Message.of(Message.Kind.UNKNOWN))
        val nonce = chance.nonce()
        val session = phone.key.session(phoneNonce, nonce)
        open = phone to session
        val name = session.toPhone.close(card.name.fitting(RemoteProtocol.MAX_NAME_BYTES).toByteArray())
        return Heard(Message.of(Message.Kind.OPENED, nonce, name))
    }

    private fun press(message: Message): Heard<QuibloEvent> {
        val (phone, session) = open ?: throw NoSense()
        val press = Press.read(session.toQuiblo.open(message.rest()))
        val event = when {
            !isConnected -> QuibloEvent.Connected(phone)
            press is Press.Button -> QuibloEvent.Pressed(press.button, press.state)
            press is Press.Text -> QuibloEvent.Typed(press.text)
            else -> null
        }
        isConnected = true
        return Heard(event = event)
    }

    private class Pairing(val promise: ByteArray, val phone: String, val keys: KeyPair, val nonce: ByteArray)
}
