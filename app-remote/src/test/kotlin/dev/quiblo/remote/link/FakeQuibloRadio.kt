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

import dev.quiblo.core.remote.KnownPhone
import dev.quiblo.core.remote.QuibloCard
import dev.quiblo.core.remote.QuibloReceiver
import dev.quiblo.core.remote.ReceiverState
import dev.quiblo.core.remote.RemoteButton

/** A Quiblo with its real end of the talk, and only the air between it and the phone made up. */
internal class FakeQuiblo(id: Byte, val name: String, var address: String) {
    val phones = mutableListOf<KnownPhone>()
    val done = mutableListOf<String>()
    var state = ReceiverState()
    val receiver = QuibloReceiver(
        card = QuibloCard(byteArrayOf(id, 0, 0, 0, 0, 0, 0, 0), name, RemoteButton.entries.toSet()),
        phones = { phones },
        onState = { state = it },
        onPress = { button, press -> done += "$button $press" },
        onText = { done += it },
    )

    val id = byteArrayOf(id, 0, 0, 0, 0, 0, 0, 0).asText()
}

internal class FakeQuibloRadio(vararg val quiblos: FakeQuiblo) : QuibloRadio {
    var state = RadioState.ON
    var isLooking = false
    val calls = mutableListOf<String>()

    /** Addresses that are heard but do not answer a call. */
    val deaf = mutableSetOf<String>()
    var isBehind = false
    private var listener: QuibloRadio.Listener? = null
    private var line: FakeQuiblo? = null

    override fun start(listener: QuibloRadio.Listener): RadioState {
        this.listener = listener
        return state
    }

    override fun look(isLooking: Boolean) {
        this.isLooking = isLooking
    }

    /** Every Quiblo is heard once more, as it is several times a second. */
    fun hear(vararg which: FakeQuiblo = quiblos.toList().toTypedArray()) {
        which.forEach { if (isLooking) listener?.onFound(it.address) }
    }

    override fun call(address: String) {
        calls += address
        if (address in deaf) return
        line = quiblos.first { it.address == address }
        listener?.onOpen(address)
    }

    override fun send(address: String, message: ByteArray) {
        val quiblo = line?.takeIf { it.address == address } ?: return
        val heard = quiblo.receiver.receive(LINK, message)
        heard.answer?.let { listener?.onMessage(address, it) }
        if (heard.isOver) goAway()
    }

    /** What the television sends without having been asked, as when somebody answers there. */
    fun tell(message: ByteArray) {
        line?.let { listener?.onMessage(it.address, message) }
    }

    /** The television is switched off, or carried out of the room. */
    fun goAway() {
        val quiblo = line ?: return
        line = null
        quiblo.receiver.gone(LINK)
        listener?.onClosed(quiblo.address)
    }

    fun change(state: RadioState) {
        this.state = state
        goAway()
        isLooking = false
        listener?.onChange(state)
    }

    override fun isBehind(address: String) = isBehind

    override fun hangUp(address: String) {
        line?.receiver?.gone(LINK)
        line = null
    }

    override fun stop() {
        hangUp("")
        isLooking = false
        listener = null
    }

    private companion object {
        const val LINK = "phone"
    }
}

/** Somebody at the television says that the number is the same. */
internal fun FakeQuibloRadio.accept(quiblo: FakeQuiblo) {
    val (outgoing, phone) = quiblo.receiver.accept() ?: error("nobody asked")
    quiblo.phones += phone
    tell(outgoing.message)
}
