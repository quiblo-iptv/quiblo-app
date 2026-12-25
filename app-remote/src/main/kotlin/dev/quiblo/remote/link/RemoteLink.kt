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

import dev.quiblo.core.remote.ButtonState
import dev.quiblo.core.remote.Heard
import dev.quiblo.core.remote.KnownQuiblo
import dev.quiblo.core.remote.PhoneEvent
import dev.quiblo.core.remote.PhoneSide
import dev.quiblo.core.remote.QuibloCard
import dev.quiblo.core.remote.RemoteButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Finds the Quiblos that are near and is the remote of one of them (FEAT-052).
 *
 * The last one used is connected to by itself. Any other is only asked its name, for the list, and nothing more until
 * it is tapped. There is one connection at a time, and none while the app is not on the screen.
 *
 * All of it on the main thread.
 */
internal class RemoteLink(
    private val radios: Map<Way, QuibloRadio>,
    private val phoneName: () -> String,
    private val read: suspend () -> String?,
    private val write: suspend (String) -> Unit,
    private val scope: CoroutineScope,
    private val now: () -> Long,
) {
    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    private var known: List<KnownQuiblo>? = null

    /** By id: every Quiblo that has said its name since the app was opened. */
    private val met = linkedMapOf<String, Met>()

    /** Which Quiblo an address belongs to. */
    private val owners = mutableMapOf<String, String>()

    /** Addresses that did not answer, and when they may be asked again. */
    private val silent = mutableMapOf<String, Silence>()

    /** The one to connect to as soon as it is found. */
    private var awaited: String? = null
    private var call: Call? = null
    private var patience: Job? = null
    private var session: Job? = null

    fun open() {
        if (session != null) return
        session = scope.launch {
            val quiblos = known ?: QuibloMemory.decode(read()).also { known = it }
            awaited = quiblos.firstOrNull()?.id?.asText()
            val states = radios.mapValues { (way, radio) -> radio.start(Listener(way, radio)) }
            show { it.copy(radios = states) }
            lookFor(true)
            while (true) {
                delay(LIST_MILLIS)
                if (call == null) show { it }
            }
        }
    }

    fun close() {
        session?.cancel()
        session = null
        patience?.cancel()
        call = null
        radios.values.forEach { it.stop() }
        met.clear()
        owners.clear()
        silent.clear()
        _state.value = RemoteState()
    }

    /** Looks at everything again, as when a permission was given. */
    fun restart() {
        if (session == null) return
        close()
        open()
    }

    /** Somebody tapped a Quiblo: connect to it, and pair with it first if that has not been done. */
    fun choose(id: String) {
        call?.let(::drop)
        val there = met[id]?.takeIf(::isNear)
        awaited = id
        if (there == null) {
            show { it.copy(step = Step.Looking()) }
        } else {
            call(there.radio, there.address, Chosen(there.name))
        }
    }

    /** The numbers are the same, says whoever holds the phone. */
    fun confirm() {
        val call = call ?: return
        show { if (it.step is Step.Comparing) it.copy(step = it.step.copy(isConfirmed = true)) else it }
        follow(call, call.side.confirm())
    }

    /** Back to the list, and nothing connects by itself until the app is opened again. */
    fun leave() {
        awaited = null
        call?.let(::drop)
        lookAgain()
    }

    fun forget(id: String) {
        if (awaited == id) awaited = null
        remember(known.orEmpty().filterNot { it.id.asText() == id })
        show { it }
    }

    fun press(button: RemoteButton, state: ButtonState) {
        val call = call ?: return
        // A press that is held catches up by leaving out, not by going on after it was let go of.
        if (state == ButtonState.REPEAT && call.radio.isBehind(call.address)) return
        call.side.button(button, state)?.let(call::send)
    }

    fun type(text: String) {
        val call = call ?: return
        call.side.text(text).forEach(call::send)
    }

    private fun call(radio: QuibloRadio, address: String, chosen: Chosen? = null) {
        val side = PhoneSide(
            phoneName = phoneName(),
            known = { id -> quiblo(id.asText()).takeIf { chosen != null || id.asText() == awaited } },
            mayPair = chosen != null,
        )
        val next = Call(radio, address, side, chosen)
        call = next
        chosen?.let { show { state -> state.copy(step = Step.Connecting(it.name)) } }
        patience = scope.launch {
            delay(PATIENCE_MILLIS)
            lost(next)
        }
        radio.call(address)
    }

    private fun follow(call: Call, heard: Heard<PhoneEvent>) {
        heard.answer?.let(call::send)
        when (val event = heard.event) {
            is PhoneEvent.Met -> meet(call, event.quiblo)
            is PhoneEvent.Compare -> {
                patience?.cancel()
                show { it.copy(step = Step.Comparing(call.name, event.number)) }
            }
            is PhoneEvent.Paired -> use(event.quiblo)
            is PhoneEvent.Connected -> connected(call, event.quiblo)
            PhoneEvent.Refused -> end(call, Notice.Reason.REFUSED)
            PhoneEvent.NotWaiting -> end(call, Notice.Reason.NOT_WAITING)
            PhoneEvent.OtherVersion -> end(call, Notice.Reason.OTHER_VERSION)
            null -> if (heard.isOver) lost(call)
        }
    }

    /** Its name is all that was wanted of it. */
    private fun meet(call: Call, quiblo: QuibloCard) {
        val id = quiblo.id.asText()
        met[id] = Met(call.radio, call.address, quiblo.name, heardAt = now())
        owners[call.address] = id
        silent -= call.address
        // It has forgotten this phone, and would say so again and again.
        if (awaited == id) awaited = null
        drop(call)
        look(state.value.notice)
    }

    private fun connected(call: Call, quiblo: QuibloCard) {
        val id = quiblo.id.asText()
        val name = quiblo.name
        patience?.cancel()
        lookFor(false)
        silent -= call.address
        met[id] = Met(call.radio, call.address, name, heardAt = now())
        owners[call.address] = id
        awaited = id
        call.isConnected = true
        quiblo(id)?.let { use(KnownQuiblo(it.id, name, it.key)) }
        show { it.copy(step = Step.Connected(name, quiblo.buttons)) }
    }

    /** It said nothing, or nothing more. */
    private fun lost(call: Call) {
        if (this.call !== call) return
        val chosen = call.chosen
        when {
            // It is looked for again, and comes back by itself.
            call.isConnected -> {
                drop(call)
                lookAgain()
            }
            chosen == null -> {
                silent[call.address] = silent[call.address].next(now())
                drop(call)
            }
            // Bluetooth now and then loses the first try.
            chosen.isFirstTry && state.value.step is Step.Connecting -> {
                drop(call)
                call(call.radio, call.address, Chosen(chosen.name, isFirstTry = false))
            }
            else -> end(call, Notice.Reason.LOST)
        }
    }

    private fun end(call: Call, reason: Notice.Reason) {
        drop(call)
        if (call.chosen == null) {
            // Nobody asked for it, so nobody is told. It is not asked again soon.
            silent[call.address] = Silence(tries = MAX_TRIES).next(now())
            return
        }
        awaited = null
        look(Notice(reason, call.name))
    }

    private fun drop(call: Call) {
        patience?.cancel()
        this.call = null
        call.radio.hangUp(call.address)
    }

    private fun lookFor(isLooking: Boolean) = radios.forEach { (way, radio) ->
        if (!isLooking || state.value.radios[way] == RadioState.ON) radio.look(isLooking)
    }

    private fun look(notice: Notice?) {
        lookFor(true)
        show { it.copy(step = Step.Looking(notice)) }
    }

    /** Nobody was listened for while there was a connection, and that is not the same as nobody being there. */
    private fun lookAgain() {
        met.values.forEach { it.heardAt = now() }
        look(null)
    }

    private fun quiblo(id: String): KnownQuiblo? = known?.firstOrNull { it.id.asText() == id }

    /** The one that was used last is the first. */
    private fun use(quiblo: KnownQuiblo) =
        remember(listOf(quiblo) + known.orEmpty().filterNot { it.id.contentEquals(quiblo.id) })

    private fun remember(quiblos: List<KnownQuiblo>) {
        known = quiblos
        scope.launch { write(QuibloMemory.encode(quiblos)) }
    }

    private fun isNear(quiblo: Met) = now() - quiblo.heardAt < NEAR_MILLIS

    private fun show(change: (RemoteState) -> RemoteState) = _state.update { change(it).copy(quiblos = list()) }

    private fun list(): List<ListedQuiblo> {
        val mine = known.orEmpty().map {
            val id = it.id.asText()
            ListedQuiblo(id, it.name, isKnown = true, met[id]?.let(::isNear) == true, isAwaited = id == awaited)
        }
        val others = met
            .filter { (id, quiblo) -> isNear(quiblo) && mine.none { it.id == id } }
            .map { (id, quiblo) -> ListedQuiblo(id, quiblo.name, isKnown = false, isNear = true) }
        return mine + others.sortedBy { it.name.lowercase() }
    }

    private inner class Listener(private val way: Way, private val radio: QuibloRadio) : QuibloRadio.Listener {
        override fun onFound(address: String) {
            val id = owners[address]
            met[id]?.let {
                it.radio = radio
                it.address = address
                it.heardAt = now()
            }
            val isWorthACall = id == null || id == awaited
            val mayAsk = silent[address]?.let { now() >= it.until } ?: true
            if (call == null && isWorthACall && mayAsk) call(radio, address)
        }

        override fun onOpen(address: String) {
            call?.takeIf { it.address == address }?.let { it.send(it.side.start()) }
        }

        override fun onMessage(address: String, message: ByteArray) {
            call?.takeIf { it.address == address }?.let { follow(it, it.side.receive(message)) }
        }

        override fun onClosed(address: String) {
            call?.takeIf { it.address == address }?.let(::lost)
        }

        override fun onChange(state: RadioState) {
            show { it.copy(radios = it.radios + (way to state)) }
            if (state == RadioState.ON && call?.isConnected != true) radio.look(true)
        }
    }

    private val RemoteState.notice get() = (step as? Step.Looking)?.notice

    private class Met(var radio: QuibloRadio, var address: String, val name: String, var heardAt: Long)

    /** Somebody tapped it, under [name]. */
    private class Chosen(val name: String, val isFirstTry: Boolean = true)

    private class Call(val radio: QuibloRadio, val address: String, val side: PhoneSide, val chosen: Chosen?) {
        val name = chosen?.name.orEmpty()
        var isConnected = false

        fun send(message: ByteArray) = radio.send(address, message)
    }

    /** Asked [tries] times for nothing. */
    private class Silence(val tries: Int = 0, val until: Long = 0)

    private fun Silence?.next(now: Long): Silence {
        val tries = minOf((this?.tries ?: 0) + 1, MAX_TRIES)
        return Silence(tries, now + (FIRST_WAIT_MILLIS shl tries))
    }

    private companion object {
        /** How long a Quiblo that says nothing stays in the list. */
        const val NEAR_MILLIS = 10_000L
        const val LIST_MILLIS = 1_000L

        /** From the call to the number, or to being connected. */
        const val PATIENCE_MILLIS = 12_000L
        const val FIRST_WAIT_MILLIS = 500L
        const val MAX_TRIES = 6
    }
}
