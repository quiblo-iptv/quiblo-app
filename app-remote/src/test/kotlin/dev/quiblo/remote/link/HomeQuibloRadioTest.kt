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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.RepeatedTest
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Over this computer's own network, with the other end as short as it can be: `web/webos/service/home.js`. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeQuibloRadioTest {

    /** The one thread that is the main one here. The radio is spoken to from there alone, as in the app. */
    private val main = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(main)
    private val here = InetAddress.getLoopbackAddress()
    private val questions = DatagramSocket(0, here).apply { soTimeout = SOON }
    private val calls = ServerSocket(0, 1, here).apply { soTimeout = SOON }
    private val told = LinkedBlockingQueue<String>()
    private val network = FakeHomeNetwork(here)

    @Volatile
    private var isAtHome = true
    private val radio = HomeQuibloRadio(
        network = network,
        isAllowed = { true },
        scope = scope,
        port = questions.localPort,
        isAtHome = { isAtHome },
    )

    private val listener = object : QuibloRadio.Listener {
        override fun onFound(address: String) = tell("found $address")
        override fun onOpen(address: String) = tell("open")
        override fun onMessage(address: String, message: ByteArray) = tell("said ${String(message)}")
        override fun onClosed(address: String) = tell("closed")
        override fun onChange(state: RadioState) = tell("$state")

        private fun tell(what: String) {
            told += what
        }
    }

    private fun <T> onMain(work: () -> T): T = runBlocking(main) { work() }

    @AfterEach
    fun close() {
        onMain { radio.stop() }
        scope.cancel()
        questions.close()
        calls.close()
    }

    /** The television hears the question, and answers with [answer] and where it can be called. */
    private fun answerOnce(answer: String = "Quiblo Remote 1!") {
        val question = DatagramPacket(ByteArray(64), 64)
        questions.receive(question)
        assertArrayEquals(HomeProtocol.QUESTION, question.data.copyOf(question.length))
        val port = calls.localPort
        val words = answer.toByteArray() + byteArrayOf((port shr 8).toByte(), port.toByte())
        questions.send(DatagramPacket(words, words.size, question.address, question.port))
    }

    /** What comes next, whatever is found again and again in between. */
    private fun next(): String? {
        var what: String?
        do what = told.poll(SOON.toLong(), TimeUnit.MILLISECONDS) while (what?.startsWith("found") == true)
        return what
    }

    private fun connected(): Socket {
        assertEquals(RadioState.ON, onMain { radio.start(listener) })
        onMain { radio.call("${here.hostAddress}:${calls.localPort}") }
        return calls.accept().also { assertEquals("open", next()) }
    }

    @Test
    fun `it finds what answers the question, and stops asking when it is told to`() {
        onMain { radio.start(listener) }
        assertNull(told.poll())
        onMain { radio.look(true) }
        answerOnce()
        assertEquals("found 127.0.0.1:${calls.localPort}", told.poll(SOON.toLong(), TimeUnit.MILLISECONDS))

        onMain { radio.look(false) }
        questions.soTimeout = 1_300
        val more = runCatching { repeat(3) { answerOnce() } }
        assertEquals(true, more.isFailure, "it goes on asking")
    }

    @Test
    fun `it does not find what is not Quiblo, or is not in the house`() {
        onMain { radio.start(listener) }
        onMain { radio.look(true) }
        answerOnce("Something other!")
        isAtHome = false
        answerOnce()

        assertNull(told.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `messages go both ways in the order they were sent`() {
        val television = connected()
        val address = "${here.hostAddress}:${calls.localPort}"

        listOf("one", "two", "three").forEach { onMain { radio.send(address, it.toByteArray()) } }
        val heard = List(3) { String(HomeProtocol.read(television.getInputStream())) }
        assertEquals(listOf("one", "two", "three"), heard)

        // In two pieces, with a sign of life before it that is nobody's message.
        val framed = byteArrayOf(0) + HomeProtocol.framed("قناة".toByteArray())
        television.getOutputStream().run {
            write(framed, 0, 4)
            flush()
            write(framed, 4, framed.size - 4)
        }
        assertEquals("said قناة", next())
    }

    @Test
    fun `it says so when the television hangs up, and nothing when it did so itself`() {
        connected().close()
        assertEquals("closed", next())

        connected()
        onMain { radio.hangUp("${here.hostAddress}:${calls.localPort}") }
        assertNull(told.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test
    fun `a call that nobody takes is over`() {
        onMain { radio.start(listener) }
        val nobody = ServerSocket(0, 1, here).use { it.localPort }
        onMain { radio.call("${here.hostAddress}:$nobody") }

        assertEquals("closed", next())
    }

    @RepeatedTest(REPEATS)
    fun `a call that fails at once is over too`() {
        network.isRefusing = true
        onMain { radio.start(listener) }
        onMain { radio.call("${here.hostAddress}:1") }

        assertEquals("closed", next())
    }

    @Test
    fun `it goes with the network, and a call without one is over at once`() {
        connected()
        onMain { network.become(isThere = false) }
        assertEquals(listOf("closed", "OFF"), listOf(next(), next()))
        onMain { radio.call("${here.hostAddress}:${calls.localPort}") }
        assertEquals("closed", next())

        onMain { network.become(isThere = true) }
        assertEquals("ON", next())
    }

    @Test
    fun `without the permission it does not even look`() {
        val radio = HomeQuibloRadio(network, isAllowed = { false }, scope, port = questions.localPort)

        assertEquals(RadioState.NOT_ALLOWED, onMain { radio.start(listener) })
        assertNull(network.onChange)
    }

    private class FakeHomeNetwork(private val here: InetAddress) : HomeNetwork {
        private val place = object : HomeNetwork.Place {
            override val everybody get() = listOf(here)
            override fun hold(socket: DatagramSocket) = Unit
            override fun hold(socket: Socket) {
                if (isRefusing) throw IOException("refused")
            }
        }

        @Volatile
        var isRefusing = false

        var onChange: (() -> Unit)? = null
        override var current: HomeNetwork.Place? = place

        override fun watch(onChange: () -> Unit) {
            this.onChange = onChange
        }

        override fun stop() {
            onChange = null
        }

        fun become(isThere: Boolean) {
            current = place.takeIf { isThere }
            onChange?.invoke()
        }
    }

    private companion object {
        /** Long enough for a computer that is busy with everything else. */
        const val SOON = 5_000

        /** Enough to meet the other thread at a bad moment, if there is one. */
        const val REPEATS = 50
    }
}
