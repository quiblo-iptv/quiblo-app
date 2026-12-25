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
import dev.quiblo.core.remote.KnownPhone
import dev.quiblo.core.remote.Outgoing
import dev.quiblo.core.remote.QuibloCard
import dev.quiblo.core.remote.QuibloReceiver
import dev.quiblo.core.remote.ReceiverState
import dev.quiblo.core.remote.RemoteButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What there is to show of Quiblo Remote. */
internal data class TvReceiverState(
    val radio: RadioState = RadioState.STARTING,
    val phones: List<KnownPhone> = emptyList(),
    val near: ReceiverState = ReceiverState(),
)

/** What a phone's presses and letters do here. */
internal interface RemoteHands {
    /** What there is to press. */
    val buttons: Set<RemoteButton>

    fun press(button: RemoteButton, state: ButtonState)

    fun type(text: String)
}

/**
 * Lets phones with Quiblo Remote find this television (FEAT-052).
 *
 * Only while Quiblo is what is on the screen, and then once a phone is known, or while the screen that asks for one is
 * open. Nobody who has no such phone has a radio turned on for it.
 *
 * All of it on the main thread.
 */
internal class TvReceiver(
    private val radio: RemoteRadio,
    private val name: () -> String,
    private val read: suspend () -> String?,
    private val write: suspend (String) -> Unit,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(TvReceiverState())
    val state: StateFlow<TvReceiverState> = _state.asStateFlow()

    private var memory: RemoteMemory? = null
    private var hands: RemoteHands? = null
    private var isInviting = false

    /** While the radio is started, whether or not it is on. */
    private var receiver: QuibloReceiver? = null

    fun onForeground(hands: RemoteHands) {
        this.hands = hands
        scope.launch {
            if (memory == null) remember(RemoteMemory.decode(read()))
            settle()
        }
    }

    fun onBackground() {
        stop()
        hands = null
    }

    /** Whether a phone that is not known may ask. */
    fun invite(isInviting: Boolean) {
        this.isInviting = isInviting
        settle()
    }

    /** Looks at everything again, as when a permission was given. */
    fun restart() {
        stop()
        settle()
    }

    fun answer(isYes: Boolean) {
        if (isYes) {
            val (outgoing, phone) = receiver?.accept() ?: return
            change { it + phone }
            radio.send(outgoing)
        } else {
            receiver?.refuse()?.let(radio::send)
        }
    }

    fun forget(phone: KnownPhone) {
        change { it - phone }
        receiver?.forget(phone)?.forEach(radio::send)
        settle()
    }

    private fun change(next: (List<KnownPhone>) -> List<KnownPhone>) {
        val changed = memory?.let { it.with(next(it.phones)) } ?: return
        remember(changed)
        scope.launch { write(changed.encode()) }
    }

    private fun remember(memory: RemoteMemory) {
        this.memory = memory
        _state.update { it.copy(phones = memory.phones) }
    }

    private fun settle() {
        val memory = memory ?: return
        val hands = hands ?: return
        val isWanted = isInviting || memory.phones.isNotEmpty()
        if (isWanted && receiver == null) start(memory, hands) else if (!isWanted) stop()
        receiver?.isWaitingForNew = isInviting
    }

    private fun start(memory: RemoteMemory, hands: RemoteHands) {
        receiver = QuibloReceiver(
            card = QuibloCard(memory.id, name(), hands.buttons),
            phones = { this.memory?.phones.orEmpty() },
            onState = { near -> _state.update { it.copy(near = near) } },
            onPress = hands::press,
            onText = hands::type,
        )
        val started = radio.start(listener)
        _state.update { it.copy(radio = started) }
    }

    private fun stop() {
        // First, so that nothing stays held down.
        receiver?.close()
        receiver = null
        radio.stop()
        _state.update { it.copy(radio = RadioState.STARTING) }
    }

    private val listener = object : RemoteRadio.Listener {
        override fun onMessage(link: String, message: ByteArray) {
            // Nobody hangs up here: the phone does, on the answer that ends it.
            receiver?.receive(link, message)?.answer?.let { radio.send(Outgoing(link, it)) }
        }

        override fun onGone(link: String) {
            receiver?.gone(link)
        }

        override fun onChange(isRefused: Boolean) {
            if (isRefused) _state.update { it.copy(radio = RadioState.NONE) } else restart()
        }
    }
}
