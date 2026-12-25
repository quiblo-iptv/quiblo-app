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

/** A Quiblo this phone was paired with. */
class KnownQuiblo(val id: ByteArray, val name: String, val key: SharedKey)

sealed interface PhoneEvent {
    /** Quiblo is there and the two do not know each other. Whoever holds the phone may want to change that. */
    class Met(val quiblo: QuibloCard) : PhoneEvent

    /** [number] is on both screens, and both ask whether it is the same. The answer here is [PhoneSide.confirm]. */
    data class Compare(val number: String) : PhoneEvent

    /** To be remembered. */
    class Paired(val quiblo: KnownQuiblo) : PhoneEvent

    /** The name comes from somebody who has the key, unlike the one that comes with [Met]. */
    class Connected(val quiblo: QuibloCard) : PhoneEvent

    /** Somebody said no at the television. */
    data object Refused : PhoneEvent

    /** It does not know this phone, and nobody has opened the screen there that lets a new one in. */
    data object NotWaiting : PhoneEvent

    /** One of the two is older than the other can talk to. */
    data object OtherVersion : PhoneEvent
}

/** The phone's end of one connection. The rules are at [RemoteProtocol]. */
class PhoneSide(
    private val phoneName: String,
    private val known: (quibloId: ByteArray) -> KnownQuiblo?,
    /** Whether this Quiblo was chosen on the phone. One that only happens to be near is asked nothing but its name. */
    private val mayPair: Boolean = true,
    private val chance: Chance = Chance.SYSTEM,
) {
    private var quiblo: QuibloCard? = null
    private var pairing: Pairing? = null
    private var paired: KnownQuiblo? = null
    private var isConfirmedHere = false
    private var isConfirmedThere = false
    private var opening: Pair<SharedKey, ByteArray>? = null
    private var session: Session? = null

    /** What to say first. */
    fun start(): ByteArray = Message.of(Message.Kind.HELLO, byteArrayOf(RemoteProtocol.VERSION.toByte()))

    fun receive(bytes: ByteArray): Heard<PhoneEvent> = try {
        val message = Message.read(bytes)
        when (message.kind) {
            Message.Kind.QUIBLO -> meet(message)
            Message.Kind.ANSWER -> reveal(message)
            Message.Kind.YES -> {
                isConfirmedThere = true
                pairedByBoth()
            }
            Message.Kind.NO -> Heard(event = PhoneEvent.Refused, isOver = true)
            Message.Kind.OPENED -> opened(message)
            // Forgotten over there, so it is as the first time.
            Message.Kind.UNKNOWN -> pairOrLeave()
            Message.Kind.CLOSED -> Heard(event = PhoneEvent.NotWaiting, isOver = true)
            Message.Kind.BYE -> Heard(isOver = true)
            else -> throw NoSense()
        }
    } catch (_: GeneralSecurityException) {
        Heard(isOver = true)
    }

    /**
     * Somebody said on the phone that the numbers are the same.
     *
     * A yes from the television alone would not do: something else that was taken for one would say it at once.
     */
    fun confirm(): Heard<PhoneEvent> {
        isConfirmedHere = true
        return pairedByBoth()
    }

    private fun pairedByBoth(): Heard<PhoneEvent> {
        val quiblo = paired?.takeIf { isConfirmedHere && isConfirmedThere } ?: return Heard()
        paired = null
        return Heard(open(quiblo.key), PhoneEvent.Paired(quiblo))
    }

    /** What a press is on the way, or null before the television has shown that it has the key. */
    fun button(button: RemoteButton, state: ButtonState): ByteArray? = seal(Press.Button(button, state))

    /** A text on the way, in as many messages as it needs. */
    fun text(text: String): List<ByteArray> =
        text.pieces(RemoteProtocol.MAX_TEXT_BYTES).mapNotNull { seal(Press.Text(it)) }

    private fun seal(press: Press): ByteArray? =
        session?.let { Message.of(Message.Kind.SEALED, it.toQuiblo.close(press.toBytes())) }

    private fun meet(message: Message): Heard<PhoneEvent> {
        if (message.take(1)[0].toInt() != RemoteProtocol.VERSION) {
            return Heard(event = PhoneEvent.OtherVersion, isOver = true)
        }
        val id = message.take(RemoteProtocol.ID_BYTES)
        val (high, low) = message.take(2).map { it.toInt() and BYTE }
        val all = (high shl Byte.SIZE_BITS) or low
        val buttons = RemoteButton.entries.filter { all shr it.ordinal and 1 == 1 }.toSet()
        quiblo = QuibloCard(id, String(message.rest()), buttons)
        return known(id)?.let { Heard(open(it.key)) } ?: pairOrLeave()
    }

    private fun pairOrLeave(): Heard<PhoneEvent> =
        if (mayPair) Heard(pair()) else Heard(event = PhoneEvent.Met(quiblo ?: throw NoSense()), isOver = true)

    private fun pair(): ByteArray {
        val mine = Pairing(chance.keyPair(), chance.nonce())
        pairing = mine
        val name = phoneName.fitting(RemoteProtocol.MAX_NAME_BYTES).toByteArray()
        return Message.of(Message.Kind.PAIR, sha256(mine.keys.publicBytes(), mine.nonce), name)
    }

    private fun reveal(message: Message): Heard<PhoneEvent> {
        val mine = pairing ?: throw NoSense()
        val met = quiblo ?: throw NoSense()
        val quibloKey = message.take(RemoteProtocol.PUBLIC_KEY_BYTES)
        val quibloNonce = message.take(RemoteProtocol.NONCE_BYTES)
        val key = SharedKey.agree(mine.keys.private, quibloKey, mine.nonce, quibloNonce)
        pairing = null
        isConfirmedHere = false
        isConfirmedThere = false
        paired = KnownQuiblo(met.id, met.name, key)
        val phoneKey = mine.keys.publicBytes()
        return Heard(
            Message.of(Message.Kind.REVEAL, phoneKey, mine.nonce),
            PhoneEvent.Compare(numberOf(phoneKey, quibloKey, mine.nonce, quibloNonce)),
        )
    }

    private fun open(key: SharedKey): ByteArray {
        val nonce = chance.nonce()
        opening = key to nonce
        return Message.of(Message.Kind.OPEN, key.phoneId, nonce)
    }

    private fun opened(message: Message): Heard<PhoneEvent> {
        val (key, nonce) = opening ?: throw NoSense()
        val met = quiblo ?: throw NoSense()
        opening = null
        val both = key.session(nonce, message.take(RemoteProtocol.NONCE_BYTES))
        // Whoever took the television's place cannot make this, and hears not one press.
        val name = both.toPhone.open(message.rest())
        session = both
        return Heard(seal(Press.Here), PhoneEvent.Connected(QuibloCard(met.id, String(name), met.buttons)))
    }

    private class Pairing(val keys: KeyPair, val nonce: ByteArray)

    private companion object {
        const val BYTE = 0xFF
    }
}
