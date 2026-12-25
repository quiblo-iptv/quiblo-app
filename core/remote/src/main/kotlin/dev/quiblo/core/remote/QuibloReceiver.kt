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

/** What there is to show of the phones that are near. */
data class ReceiverState(val question: Question? = null, val connected: List<String> = emptyList()) {
    /** A new phone, and the number that has to be on it too. */
    data class Question(val phone: String, val number: String)
}

/** What to send, and to whom. */
class Outgoing(val link: String, val message: ByteArray)

/**
 * Every phone that is near this Quiblo, each a [QuibloSide] of its own under the name the radio has for its link.
 *
 * All of it on one thread, whichever the radio's owner chooses.
 */
class QuibloReceiver(
    private val card: QuibloCard,
    private val phones: () -> List<KnownPhone>,
    private val onState: (ReceiverState) -> Unit,
    private val onPress: (RemoteButton, ButtonState) -> Unit,
    private val onText: (String) -> Unit,
) {
    /** While somebody looks at the screen that asks for a new phone. */
    var isWaitingForNew: Boolean = false

    private val links = linkedMapOf<String, Link>()

    /** The link the question is about. There is one at a time: a second phone would change the number under a thumb. */
    private var asking: String? = null
    private var state = ReceiverState()

    /** One message from [link]. The answer goes back, and then it is hung up on if it [Heard.isOver]. */
    fun receive(link: String, message: ByteArray): Heard<Nothing> {
        val from = links.getOrPut(link) {
            Link(QuibloSide(card, phones, isWaitingForNew = { isWaitingForNew && (asking == null || asking == link) }))
        }
        val heard = from.side.receive(message)
        when (val event = heard.event) {
            is QuibloEvent.Asked -> {
                asking = link
                show(state.copy(question = ReceiverState.Question(event.phone, event.number)))
            }
            is QuibloEvent.Connected -> {
                from.phone = event.phone
                showConnected()
            }
            is QuibloEvent.Pressed -> from.press(event)
            is QuibloEvent.Typed -> onText(event.text)
            null -> Unit
        }
        if (heard.isOver) gone(link)
        return Heard(heard.answer, isOver = heard.isOver)
    }

    /** Yes: the phone is to be remembered before what goes out is sent. */
    fun accept(): Pair<Outgoing, KnownPhone>? {
        val link = asking ?: return null
        val (message, phone) = links[link]?.side?.accept() ?: return null
        ask(null)
        return Outgoing(link, message) to phone
    }

    fun refuse(): Outgoing? {
        val link = asking ?: return null
        ask(null)
        return links[link]?.let { Outgoing(link, it.side.refuse()) }
    }

    /** The phone went away, and lets go of whatever it was holding down. */
    fun gone(link: String) {
        val former = links.remove(link) ?: return
        former.held.toList().forEach { onPress(it, ButtonState.UP) }
        if (asking == link) ask(null)
        if (former.phone != null) showConnected()
    }

    /** The phone may no longer be the remote, and whatever link it has is told so. */
    fun forget(phone: KnownPhone): List<Outgoing> {
        val its = links.filterValues { it.phone?.key?.phoneId.contentEquals(phone.key.phoneId) }
        return its.map { (link, it) -> Outgoing(link, it.side.goodbye()) }.onEach { gone(it.link) }
    }

    /** Nobody is to press anything any more, and whatever is held down is let go of. */
    fun close() = links.keys.toList().forEach(::gone)

    private fun ask(link: String?) {
        asking = link
        if (link == null) show(state.copy(question = null))
    }

    private fun showConnected() = show(state.copy(connected = links.values.mapNotNull { it.phone?.name }.distinct()))

    private fun show(next: ReceiverState) {
        if (next == state) return
        state = next
        onState(next)
    }

    private fun Link.press(event: QuibloEvent.Pressed) {
        val isNews = when (event.state) {
            ButtonState.DOWN -> held.add(event.button)
            ButtonState.REPEAT -> event.button in held
            ButtonState.UP -> held.remove(event.button)
        }
        if (isNews) onPress(event.button, event.state)
    }

    private class Link(val side: QuibloSide) {
        var phone: KnownPhone? = null
        val held = linkedSetOf<RemoteButton>()
    }
}
