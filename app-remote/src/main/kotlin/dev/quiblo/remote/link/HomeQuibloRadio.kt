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

import dev.quiblo.core.remote.HomeProtocol
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * The network at home, towards a Quiblo that cannot be found over Bluetooth (`FREEZE.md` Amendment 20). The rules are
 * at [HomeProtocol].
 *
 * It calls nothing outside the house: only what answered there, at an address of the house.
 */
internal class HomeQuibloRadio(
    private val network: HomeNetwork,
    private val isAllowed: () -> Boolean,
    /** The main thread's. */
    private val scope: CoroutineScope,
    private val port: Int = HomeProtocol.PORT,
    private val isAtHome: (InetAddress) -> Boolean = HomeProtocol::isAtHome,
    private val waiting: CoroutineDispatcher = Dispatchers.IO,
) : QuibloRadio {

    private var listener: QuibloRadio.Listener? = null
    private var search: Search? = null
    private val lines = mutableMapOf<String, Line>()

    override fun start(listener: QuibloRadio.Listener): RadioState {
        this.listener = listener
        if (!isAllowed()) return RadioState.NOT_ALLOWED
        network.watch {
            // What was open went with the network it was on.
            lines.values.toList().forEach(::lose)
            look(false)
            listener.onChange(state())
        }
        return state()
    }

    private fun state() = if (network.current == null) RadioState.OFF else RadioState.ON

    override fun look(isLooking: Boolean) {
        if (isLooking) {
            search = search ?: network.current?.let(::Search)
        } else {
            search?.close()
            search = null
        }
    }

    override fun call(address: String) {
        val place = network.current
        if (place == null) listener?.onClosed(address) else lines[address] = Line(address, place)
    }

    override fun send(address: String, message: ByteArray) = lines[address]?.send(message) ?: Unit

    override fun isBehind(address: String): Boolean = lines[address]?.isBehind == true

    override fun hangUp(address: String) = lines.remove(address)?.close() ?: Unit

    override fun stop() {
        listener = null
        network.stop()
        look(false)
        lines.values.forEach { it.close() }
        lines.clear()
    }

    /** The line went dead, as opposed to being hung up on. */
    private fun lose(line: Line) {
        if (lines[line.address] !== line) return
        hangUp(line.address)
        listener?.onClosed(line.address)
    }

    /** Asks everybody on the network, again and again, and hears who answers. */
    private inner class Search(private val place: HomeNetwork.Place) {
        @Volatile
        private var isClosed = false

        @Volatile
        private var socket: DatagramSocket? = null
        private val job = scope.launch {
            while (true) {
                try {
                    withContext(waiting) { open() }.let { hear(it) }
                } catch (_: IOException) {
                    // The network is on its way out or in, and is asked again.
                }
                delay(QUESTION_MILLIS)
            }
        }

        private fun open(): DatagramSocket = DatagramSocket().also {
            it.broadcast = true
            place.hold(it)
            socket = it
            if (isClosed) it.close()
        }

        private suspend fun hear(socket: DatagramSocket) {
            val asking = scope.launch(waiting) {
                while (true) {
                    place.everybody.forEach { ask(socket, it) }
                    delay(QUESTION_MILLIS)
                }
            }
            try {
                while (true) {
                    val answer = DatagramPacket(ByteArray(ANSWER_ROOM), ANSWER_ROOM)
                    withContext(waiting) { socket.receive(answer) }
                    val called = HomeProtocol.portIn(answer.data.copyOf(answer.length)) ?: continue
                    if (isAtHome(answer.address)) listener?.onFound("${answer.address.hostAddress}:$called")
                }
            } finally {
                asking.cancel()
                socket.close()
            }
        }

        private fun ask(socket: DatagramSocket, whom: InetAddress) {
            val question = HomeProtocol.QUESTION
            try {
                socket.send(DatagramPacket(question, question.size, whom, port))
            } catch (_: IOException) {
                // One of the two ways to ask everybody is enough.
            }
        }

        fun close() {
            isClosed = true
            job.cancel()
            // Whoever waits for a word does not hear that it was cancelled.
            socket?.close()
        }
    }

    /** One call. */
    private inner class Line(val address: String, private val place: HomeNetwork.Place) {
        private val socket = Socket()
        private val outgoing = Channel<ByteArray>(Channel.UNLIMITED)
        private var unsent = 0
        val isBehind get() = unsent > 0

        private val job: Job = scope.launch {
            try {
                withContext(waiting) { connect() }
                listener?.onOpen(address)
                talk()
            } catch (_: IOException) {
                lose(this@Line)
            }
        }

        private fun connect() {
            place.hold(socket)
            socket.tcpNoDelay = true
            socket.soTimeout = HomeProtocol.SILENCE_MILLIS
            val (host, port) = address.split(':')
            socket.connect(InetSocketAddress(host, port.toInt()), CALL_MILLIS)
        }

        private suspend fun talk() {
            val said = scope.launch { sayAll() }
            val here = scope.launch {
                while (true) {
                    delay(HomeProtocol.STILL_HERE_MILLIS)
                    outgoing.send(ByteArray(0))
                }
            }
            try {
                val line = withContext(waiting) { socket.getInputStream() }
                while (true) {
                    val message = withContext(waiting) { HomeProtocol.read(line) }
                    if (message.isNotEmpty() && lines[address] === this) listener?.onMessage(address, message)
                }
            } finally {
                said.cancel()
                here.cancel()
            }
        }

        private suspend fun sayAll() {
            try {
                for (message in outgoing) {
                    withContext(waiting) { socket.getOutputStream().write(HomeProtocol.framed(message)) }
                    if (message.isNotEmpty()) unsent--
                }
            } catch (_: IOException) {
                lose(this)
            }
        }

        fun send(message: ByteArray) {
            unsent++
            outgoing.trySend(message)
        }

        fun close() {
            job.cancel()
            try {
                socket.close()
            } catch (_: IOException) {
                // It is gone either way.
            }
        }
    }

    private companion object {
        const val QUESTION_MILLIS = 1_000L
        const val CALL_MILLIS = 4_000

        /** More than an answer, so that something longer is not taken for one. */
        const val ANSWER_ROOM = 64
    }
}
