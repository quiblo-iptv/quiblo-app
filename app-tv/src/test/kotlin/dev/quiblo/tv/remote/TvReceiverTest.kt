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

package dev.quiblo.tv.remote

import dev.quiblo.core.remote.ButtonState
import dev.quiblo.core.remote.Heard
import dev.quiblo.core.remote.KnownQuiblo
import dev.quiblo.core.remote.Outgoing
import dev.quiblo.core.remote.PhoneEvent
import dev.quiblo.core.remote.PhoneSide
import dev.quiblo.core.remote.RemoteButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** When the television can be found, and what becomes of what a phone says (FEAT-052). */
class TvReceiverTest {

    private var written: String? = null
    private val radio = FakeRadio()
    private val hands = FakeHands()
    private var receiver = opened()

    /** As when the app is started again, with what was written the last time. */
    private fun opened() = TvReceiver(
        radio = radio,
        name = { "Living room" },
        read = { written },
        write = { written = it },
        scope = CoroutineScope(Dispatchers.Unconfined),
    )

    private val state get() = receiver.state.value

    @Test
    fun `no radio is on for somebody who has no such phone, but while the page is there`() {
        receiver.onForeground(hands)
        assertEquals(false, radio.isOn)

        receiver.invite(true)
        assertEquals(true, radio.isOn)

        receiver.invite(false)
        assertEquals(false, radio.isOn)
    }

    @Test
    fun `a phone is paired, remembered, and connects by itself the next time`() {
        receiver.onForeground(hands)
        receiver.invite(true)
        val phone = Phone().apply { come() }
        assertEquals("Pixel", state.near.question?.phone)

        phone.pair()
        assertNull(state.near.question)
        assertEquals(listOf("Pixel"), state.near.connected)
        assertEquals("Living room", (phone.events.last() as PhoneEvent.Connected).quiblo.name)

        receiver.invite(false)
        assertEquals(true, radio.isOn)
        receiver.onBackground()
        assertEquals(false, radio.isOn)

        receiver = opened()
        receiver.onForeground(hands)
        phone.come()
        assertEquals(listOf("Pixel"), state.near.connected)
    }

    @Test
    fun `presses and letters arrive, and what is held is let go of when the app is left`() {
        val phone = paired()

        phone.press(RemoteButton.LEFT, ButtonState.DOWN)
        phone.press(RemoteButton.LEFT, ButtonState.UP)
        phone.type("قناة")
        phone.press(RemoteButton.OK, ButtonState.DOWN)
        receiver.onBackground()

        assertEquals(listOf("LEFT DOWN", "LEFT UP", "قناة", "OK DOWN", "OK UP"), hands.done)
    }

    @Test
    fun `a no is told to the phone and remembers nobody`() {
        receiver.onForeground(hands)
        receiver.invite(true)
        val phone = Phone().apply { come() }

        receiver.answer(isYes = false)

        assertEquals(PhoneEvent.Refused, phone.events.last())
        assertNull(state.near.question)
        assertNull(written)
    }

    @Test
    fun `a phone that is forgotten has to ask again`() {
        val phone = paired()

        receiver.forget(state.phones.single())
        assertEquals(emptyList<String>(), state.near.connected)
        phone.come()

        assertEquals("Pixel", state.near.question?.phone)
        assertEquals(emptyList<Any>(), RemoteMemory.decode(written).phones)
    }

    @Test
    fun `Bluetooth that is turned on is used at once`() {
        radio.answer = RadioState.OFF
        receiver.onForeground(hands)
        receiver.invite(true)
        assertEquals(RadioState.OFF, state.radio)

        radio.answer = RadioState.ON
        radio.listener?.onChange(isRefused = false)
        assertEquals(RadioState.ON, state.radio)

        radio.listener?.onChange(isRefused = true)
        assertEquals(RadioState.NONE, state.radio)
    }

    private fun paired(): Phone {
        receiver.onForeground(hands)
        receiver.invite(true)
        return Phone().apply {
            come()
            pair()
        }
    }

    private inner class Phone {
        private var known: KnownQuiblo? = null
        private var side = PhoneSide("Pixel", { known })
        val events = mutableListOf<PhoneEvent>()

        fun come() {
            side = PhoneSide("Pixel", { known })
            radio.phone = { hear(side.receive(it)) }
            say(side.start())
        }

        fun pair() {
            hear(side.confirm())
            receiver.answer(isYes = true)
        }

        fun press(button: RemoteButton, how: ButtonState) = say(side.button(button, how)!!)

        fun type(text: String) = side.text(text).forEach(::say)

        private fun hear(heard: Heard<PhoneEvent>) {
            heard.event?.let(events::add)
            (heard.event as? PhoneEvent.Paired)?.let { known = it.quiblo }
            heard.answer?.let(::say)
        }

        private fun say(message: ByteArray) = radio.listener!!.onMessage("link", message)
    }

    private class FakeRadio : RemoteRadio {
        var answer = RadioState.ON
        var listener: RemoteRadio.Listener? = null
        var phone: (ByteArray) -> Unit = {}
        val isOn get() = listener != null

        override fun start(listener: RemoteRadio.Listener): RadioState {
            this.listener = listener
            return answer
        }

        override fun send(outgoing: Outgoing) = phone(outgoing.message)

        override fun stop() {
            listener = null
        }
    }

    private class FakeHands : RemoteHands {
        val done = mutableListOf<String>()
        override val buttons = setOf(RemoteButton.LEFT, RemoteButton.OK)

        override fun press(button: RemoteButton, state: ButtonState) {
            done += "$button $state"
        }

        override fun type(text: String) {
            done += text
        }
    }
}
