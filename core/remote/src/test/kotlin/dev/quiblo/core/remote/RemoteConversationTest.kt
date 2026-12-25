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

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The two ends against each other, with what is between them in the test's hands. */
class RemoteConversationTest {

    private val phones = mutableListOf<KnownPhone>()
    private var quiblos = listOf<KnownQuiblo>()
    private var isWaitingForNew = true

    private fun quiblo(id: Byte = 1, name: String = "Quiblo on the wall") = QuibloSide(
        card = QuibloCard(ByteArray(RemoteProtocol.ID_BYTES) { id }, name, setOf(RemoteButton.UP, RemoteButton.MUTE)),
        phones = { phones },
        isWaitingForNew = { isWaitingForNew },
    )

    private fun phone(name: String = "A phone", mayPair: Boolean = true) =
        PhoneSide(name, known = { id -> quiblos.firstOrNull { it.id.contentEquals(id) } }, mayPair = mayPair)

    /** Carries what each side answers to the other until one of them has nothing to say. */
    private fun carry(
        first: ByteArray,
        quiblo: QuibloSide,
        phone: PhoneSide,
    ): Pair<List<QuibloEvent>, List<PhoneEvent>> {
        val atQuiblo = mutableListOf<QuibloEvent>()
        val atPhone = mutableListOf<PhoneEvent>()
        var toQuiblo: ByteArray? = first
        while (toQuiblo != null) {
            assertTrue(toQuiblo.size <= RemoteProtocol.MAX_MESSAGE_BYTES)
            val there = quiblo.receive(toQuiblo)
            there.event?.let(atQuiblo::add)
            val back = there.answer ?: break
            assertTrue(back.size <= RemoteProtocol.MAX_MESSAGE_BYTES)
            val here = phone.receive(back)
            here.event?.let(atPhone::add)
            toQuiblo = here.answer
        }
        return atQuiblo to atPhone
    }

    private fun pair(quiblo: QuibloSide, phone: PhoneSide) {
        carry(phone.start(), quiblo, phone)
        phone.confirm()
        val (yes, known) = quiblo.accept()!!
        phones += known
        val here = phone.receive(yes)
        quiblos = quiblos + assertInstanceOf(PhoneEvent.Paired::class.java, here.event).quiblo
        carry(here.answer!!, quiblo, phone)
    }

    @Test
    fun `a new phone is let in once both have said that the number is the same`() {
        val quiblo = quiblo()
        val phone = phone("  Somebody's phone ")

        val (there, here) = carry(phone.start(), quiblo, phone)

        val asked = assertInstanceOf(QuibloEvent.Asked::class.java, there.single())
        assertEquals("Somebody's phone", asked.phone)
        assertEquals(PhoneEvent.Compare(asked.number), here.single())
        assertTrue(asked.number.matches(Regex("\\d{6}")))

        val (yes, known) = quiblo.accept()!!
        phones += known
        val waiting = phone.receive(yes)
        assertNull(waiting.answer, "the phone went on before anybody had looked at it")
        assertNull(waiting.event)
        val confirmed = phone.confirm()
        val paired = assertInstanceOf(PhoneEvent.Paired::class.java, confirmed.event).quiblo
        assertArrayEquals(known.key.bytes, paired.key.bytes)

        val (connectedThere, connectedHere) = carry(confirmed.answer!!, quiblo, phone)
        assertEquals(QuibloEvent.Connected(known), connectedThere.single())
        val card = (connectedHere.single() as PhoneEvent.Connected).quiblo
        assertEquals("Quiblo on the wall", card.name)
        assertEquals(setOf(RemoteButton.UP, RemoteButton.MUTE), card.buttons)
    }

    @Test
    fun `a Quiblo that only happens to be near is asked nothing but its name`() {
        val near = quiblo()
        val (there, here) = phone(mayPair = false).let { carry(it.start(), near, it) }
        assertTrue(there.isEmpty())
        assertEquals("Quiblo on the wall", (here.single() as PhoneEvent.Met).quiblo.name)

        // And one that has forgotten this phone is only near again.
        pair(quiblo(), phone())
        phones.clear()
        val (_, again) = phone(mayPair = false).let { carry(it.start(), near, it) }
        assertInstanceOf(PhoneEvent.Met::class.java, again.single())
    }

    @Test
    fun `a phone it knows is let in without a question, also when nobody waits for a new one`() {
        pair(quiblo(), phone())
        isWaitingForNew = false
        val quiblo = quiblo()
        val phone = phone()

        val (there, here) = carry(phone.start(), quiblo, phone)

        assertEquals(QuibloEvent.Connected(phones.single()), there.single())
        assertInstanceOf(PhoneEvent.Connected::class.java, here.single())
    }

    @Test
    fun `buttons and any letters arrive as they were pressed`() {
        val quiblo = quiblo()
        val phone = phone()
        pair(quiblo, phone)

        val pressed = quiblo.receive(phone.button(RemoteButton.UP, ButtonState.REPEAT)!!).event
        assertEquals(QuibloEvent.Pressed(RemoteButton.UP, ButtonState.REPEAT), pressed)

        val text = "مسلسل 🎬 ".repeat(40)
        val messages = phone.text(text)
        assertTrue(messages.size > 1 && messages.all { it.size <= RemoteProtocol.MAX_MESSAGE_BYTES })
        val typed = messages.map { assertInstanceOf(QuibloEvent.Typed::class.java, quiblo.receive(it).event) }
        assertEquals(text, typed.joinToString("") { it.text })
        assertFalse(typed.toString().contains("مسلسل"), "what is typed may be a password, and this would write it down")
    }

    @Test
    fun `nothing is pressed before the key was shown`() {
        val phone = phone()
        assertNull(phone.button(RemoteButton.OK, ButtonState.DOWN))
        assertTrue(phone.text("a").isEmpty())
    }

    @Test
    fun `a press that is said again, changed or left out ends the connection`() {
        val quiblo = quiblo()
        val phone = phone()
        pair(quiblo, phone)
        val first = phone.button(RemoteButton.UP, ButtonState.DOWN)!!
        quiblo.receive(first)
        assertTrue(quiblo.receive(first).isOver)

        val other = quiblo()
        val again = phone()
        carry(again.start(), other, again)
        val changed = again.button(RemoteButton.UP, ButtonState.DOWN)!!
        changed[changed.size - 1] = (changed.last() + 1).toByte()
        assertTrue(other.receive(changed).isOver)

        val third = quiblo()
        val last = phone()
        carry(last.start(), third, last)
        last.button(RemoteButton.UP, ButtonState.DOWN)
        assertTrue(third.receive(last.button(RemoteButton.UP, ButtonState.UP)!!).isOver)
    }

    @Test
    fun `somebody in the middle makes the numbers differ`() {
        val quiblo = quiblo()
        val phone = phone()
        // One end for each of the two.
        val falseQuiblo = quiblo()
        val falsePhone = phone()

        val (_, shownOnPhone) = carry(phone.start(), falseQuiblo, phone)
        val (shownOnTelevision, _) = carry(falsePhone.start(), quiblo, falsePhone)

        assertNotEquals(
            (shownOnPhone.single() as PhoneEvent.Compare).number,
            (shownOnTelevision.single() as QuibloEvent.Asked).number,
        )
    }

    @Test
    fun `a key that was not the one promised is refused`() {
        val quiblo = quiblo()
        val honest = phone()
        val hello = quiblo.receive(honest.start()).answer!!
        val answer = quiblo.receive(honest.receive(hello).answer!!).answer!!
        val other = phone()
        other.receive(hello)

        assertTrue(quiblo.receive(other.receive(answer).answer!!).isOver)
        assertNull(quiblo.accept())
    }

    @Test
    fun `whoever takes the television's place without the key hears nothing`() {
        pair(quiblo(), phone())
        phones.clear()
        phones += KnownPhone("A phone", SharedKey(quiblos.single().key.bytes))
        val phone = phone()
        val opening = phone.receive(quiblo().receive(phone.start()).answer!!).answer!!
        val made = Message.of(Message.Kind.OPENED, ByteArray(RemoteProtocol.NONCE_BYTES), ByteArray(30))

        assertEquals(Message.Kind.OPEN.number, opening[0])
        assertTrue(phone.receive(made).isOver)
        assertNull(phone.button(RemoteButton.OK, ButtonState.DOWN))
    }

    @Test
    fun `a phone that was forgotten asks again, and only while somebody waits for one`() {
        pair(quiblo(), phone())
        phones.clear()

        val phone = phone()
        val (there, here) = carry(phone.start(), quiblo(), phone)
        assertInstanceOf(QuibloEvent.Asked::class.java, there.single())
        assertInstanceOf(PhoneEvent.Compare::class.java, here.single())

        isWaitingForNew = false
        val late = phone()
        val (nothing, told) = carry(late.start(), quiblo(), late)
        assertTrue(nothing.isEmpty())
        assertEquals(PhoneEvent.NotWaiting, told.single())
    }

    @Test
    fun `no is no`() {
        val quiblo = quiblo()
        val phone = phone()
        carry(phone.start(), quiblo, phone)
        phone.confirm()

        val told = phone.receive(quiblo.refuse())

        assertEquals(PhoneEvent.Refused, told.event)
        assertTrue(told.isOver)
        assertNull(quiblo.accept())
    }

    @Test
    fun `another version is told apart from a fault`() {
        val card = Message.of(Message.Kind.QUIBLO, byteArrayOf(2), ByteArray(RemoteProtocol.ID_BYTES), ByteArray(2))
        assertEquals(PhoneEvent.OtherVersion, phone().receive(card).event)
    }

    @Test
    fun `what makes no sense ends the connection and nothing else`() {
        val kinds = (0..255).map { byteArrayOf(it.toByte()) } + listOf(byteArrayOf(), ByteArray(500) { 1 })
        kinds.filter { it.firstOrNull() != Message.Kind.HELLO.number || it.size > 1 }.forEach {
            assertTrue(quiblo().receive(it).isOver, "${it.firstOrNull()}")
        }
        // Not a point of the curve.
        val quiblo = quiblo()
        val nonce = ByteArray(RemoteProtocol.NONCE_BYTES)
        val point = ByteArray(RemoteProtocol.PUBLIC_KEY_BYTES) { 4 }
        quiblo.receive(Message.of(Message.Kind.PAIR, sha256(point, nonce)))
        assertTrue(quiblo.receive(Message.of(Message.Kind.REVEAL, point, nonce)).isOver)
    }

    @Test
    fun `what a newer phone may send is left out`() {
        assertNull(Press.read(byteArrayOf(9, 9)))
        assertNull(Press.read(byteArrayOf(1, 99, 0)))
        assertNull(Press.read(byteArrayOf(1)))
        assertNull(Press.read(byteArrayOf()))
    }

    @Test
    fun `a name is cut between letters`() {
        assertEquals("a🎬", "a🎬b".fitting(5))
        assertEquals("a", "a🎬b".fitting(4))
        assertEquals(listOf("ab", "c"), "abc".pieces(2))
        assertEquals("", "".fitting(4))
    }
}
