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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuibloReceiverTest {

    private val phones = mutableListOf<KnownPhone>()
    private var state = ReceiverState()
    private val pressed = mutableListOf<String>()
    private val typed = mutableListOf<String>()

    private val receiver = QuibloReceiver(
        card = QuibloCard(ByteArray(RemoteProtocol.ID_BYTES), "Quiblo", RemoteButton.entries.toSet()),
        phones = { phones },
        onState = { state = it },
        onPress = { button, how -> pressed += "$button $how" },
        onText = { typed += it },
    ).apply { isWaitingForNew = true }

    private inner class Phone(val link: String, name: String = link) {
        private var known: KnownQuiblo? = null
        private var side = PhoneSide(name, { known })
        val events = mutableListOf<PhoneEvent>()

        fun come() {
            side = PhoneSide(link, { known })
            say(side.start())
        }

        fun hear(message: ByteArray) = hear(side.receive(message))

        fun confirm() = hear(side.confirm())

        fun press(button: RemoteButton, how: ButtonState) = say(side.button(button, how)!!)

        fun type(text: String) = side.text(text).forEach(::say)

        private fun hear(heard: Heard<PhoneEvent>) {
            heard.event?.let(events::add)
            (heard.event as? PhoneEvent.Paired)?.let { known = it.quiblo }
            heard.answer?.let(::say)
        }

        private fun say(message: ByteArray) {
            receiver.receive(link, message).answer?.let(::hear)
        }
    }

    private fun Phone.pair() {
        come()
        confirm()
        val (yes, known) = receiver.accept()!!
        phones += known
        assertEquals(link, yes.link)
        hear(yes.message)
    }

    @Test
    fun `the question is there until it is answered, and then the phone is the remote`() {
        val phone = Phone("a phone")
        phone.come()
        assertEquals("a phone", state.question?.phone)
        assertEquals((phone.events.single() as PhoneEvent.Compare).number, state.question?.number)

        phone.confirm()
        val (yes, known) = receiver.accept()!!
        phones += known
        assertNull(state.question)
        phone.hear(yes.message)

        assertEquals(listOf("a phone"), state.connected)
        phone.type("شبكة")
        assertEquals(listOf("شبكة"), typed)
        receiver.gone("a phone")
        assertTrue(state.connected.isEmpty())
    }

    @Test
    fun `a second phone does not take the question away from the first`() {
        val first = Phone("first").apply { come() }
        val number = state.question?.number

        val second = Phone("second").apply { come() }

        assertEquals(number, state.question?.number)
        assertEquals(PhoneEvent.NotWaiting, second.events.single())
        first.hear(receiver.refuse()!!.message)
        assertEquals(PhoneEvent.Refused, first.events.last())
        assertNull(state.question)
        assertNull(receiver.accept())
    }

    @Test
    fun `the question goes with the phone it was about`() {
        Phone("a").come()
        receiver.gone("a")
        assertNull(state.question)
        assertNull(receiver.refuse())
    }

    @Test
    fun `a phone that goes away lets go of what it held`() {
        val phone = Phone("a").apply { pair() }
        phone.press(RemoteButton.OK, ButtonState.REPEAT)
        phone.press(RemoteButton.OK, ButtonState.DOWN)
        phone.press(RemoteButton.OK, ButtonState.REPEAT)
        phone.press(RemoteButton.UP, ButtonState.UP)
        receiver.gone("a")

        assertEquals(listOf("OK DOWN", "OK REPEAT", "OK UP"), pressed)
    }

    @Test
    fun `a phone that is forgotten is told so, and has to ask again`() {
        Phone("a").pair()
        val second = Phone("b").apply { pair() }
        assertEquals(listOf("a", "b"), state.connected)

        val told = receiver.forget(phones.removeAt(1)).single()
        second.hear(told.message)

        assertEquals("b", told.link)
        assertEquals(listOf("a"), state.connected)
        second.come()
        assertEquals("b", state.question?.phone)
    }
}
