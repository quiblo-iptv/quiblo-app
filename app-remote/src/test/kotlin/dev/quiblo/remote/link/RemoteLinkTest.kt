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
import dev.quiblo.core.remote.RemoteButton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What the phone finds, whom it connects to, and what it sends (FEAT-052). */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteLinkTest {

    private val wall = FakeQuiblo(1, "On the wall", "A1")
    private val desk = FakeQuiblo(2, "On the desk", "B2")
    private val radio = FakeQuibloRadio(wall, desk)
    private val lg = FakeQuiblo(3, "LG", "192.168.1.9:40000")
    private val home = FakeQuibloRadio(lg)
    private var written: String? = null

    /** As when the app is started, with what was written the last time. */
    private fun TestScope.link() = RemoteLink(
        radios = mapOf(Way.BLUETOOTH to radio, Way.HOME_NETWORK to home),
        phoneName = { "Pixel" },
        read = { written },
        write = { written = it },
        scope = backgroundScope,
        now = { testScheduler.currentTime },
    )

    private fun test(body: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = body)

    /** What stays true with somebody at each end who does as they are asked. */
    private fun pair(link: RemoteLink, quiblo: FakeQuiblo, over: FakeQuibloRadio = radio) {
        over.hear()
        quiblo.receiver.isWaitingForNew = true
        link.choose(quiblo.id)
        link.confirm()
        over.accept(quiblo)
        quiblo.receiver.isWaitingForNew = false
    }

    @Test
    fun `what is near is listed by its name, and nothing is asked over there`() = test {
        val link = link().apply { open() }

        radio.hear()
        radio.hear()

        val list = link.state.value.quiblos
        assertEquals(listOf("On the desk", "On the wall"), list.map { it.name })
        assertTrue(list.all { it.isNear && !it.isKnown })
        assertEquals(listOf("A1", "B2"), radio.calls, "each is asked once")
        assertNull(wall.state.question)
    }

    @Test
    fun `one that is not heard any more leaves the list`() = test {
        val link = link().apply { open() }
        radio.hear()

        repeat(12) {
            advanceTimeBy(1_000)
            radio.hear(wall)
        }

        assertEquals(listOf("On the wall"), link.state.value.quiblos.map { it.name })
    }

    @Test
    fun `pairing shows the same number at both ends, and waits for a yes from each`() = test {
        val link = link().apply { open() }
        radio.hear()
        wall.receiver.isWaitingForNew = true

        link.choose(wall.id)

        val asked = link.state.value.step as Step.Comparing
        assertEquals("On the wall", asked.name)
        assertEquals(wall.state.question?.number, asked.number)
        assertEquals("Pixel", wall.state.question?.phone)

        link.confirm()
        assertTrue((link.state.value.step as Step.Comparing).isConfirmed)
        assertNull(written)

        radio.accept(wall)
        assertEquals("On the wall", (link.state.value.step as Step.Connected).name)
        assertEquals(listOf("Pixel"), wall.state.connected)
        assertNotNull(written)
        assertFalse(radio.isLooking, "it goes on looking behind the remote")
    }

    @Test
    fun `the last one used connects by itself, and any other waits to be tapped`() = test {
        link().apply { open() }.also {
            pair(it, wall)
            it.leave()
            pair(it, desk)
            it.close()
        }
        val link = link().apply { open() }

        radio.hear(wall)
        assertEquals(Step.Looking(), link.state.value.step)
        val list = link.state.value.quiblos
        assertEquals(listOf("On the desk", "On the wall"), list.map { it.name })
        assertEquals(listOf(true, false), list.map { it.isAwaited })
        assertEquals(listOf(false, true), list.map { it.isNear })

        radio.hear(desk)
        assertEquals("On the desk", (link.state.value.step as Step.Connected).name)

        link.leave()
        radio.hear()
        assertEquals(Step.Looking(), link.state.value.step, "it came back after it was left")
        link.choose(wall.id)
        assertEquals("On the wall", (link.state.value.step as Step.Connected).name)
    }

    @Test
    fun `one that goes away is found again, under another address too`() = test {
        val link = link().apply { open() }
        pair(link, wall)

        radio.goAway()
        assertEquals(Step.Looking(), link.state.value.step)
        assertTrue(link.state.value.quiblos.single { it.isKnown }.isAwaited)
        wall.address = "A9"
        radio.hear()

        assertEquals("On the wall", (link.state.value.step as Step.Connected).name)
    }

    @Test
    fun `presses and letters arrive, and a slow line loses repeats and nothing else`() = test {
        val link = link().apply { open() }
        pair(link, wall)

        link.press(RemoteButton.LEFT, ButtonState.DOWN)
        link.press(RemoteButton.LEFT, ButtonState.REPEAT)
        radio.isBehind = true
        link.press(RemoteButton.LEFT, ButtonState.REPEAT)
        link.press(RemoteButton.LEFT, ButtonState.UP)
        link.type("قناة")

        assertEquals(listOf("LEFT DOWN", "LEFT REPEAT", "LEFT UP", "قناة"), wall.done)
    }

    @Test
    fun `a no at either end pairs nobody`() = test {
        val link = link().apply { open() }
        radio.hear()
        wall.receiver.isWaitingForNew = true

        link.choose(wall.id)
        radio.tell(wall.receiver.refuse()!!.message)
        assertEquals(Step.Looking(Notice(Notice.Reason.REFUSED, "On the wall")), link.state.value.step)

        link.choose(wall.id)
        link.leave()
        assertEquals(Step.Looking(), link.state.value.step)
        assertNull(wall.state.question, "the television still asks about a phone that went away")
        assertNull(written)
    }

    @Test
    fun `it is told when the page that lets it in is not open`() = test {
        val link = link().apply { open() }
        radio.hear()

        link.choose(wall.id)

        assertEquals(Step.Looking(Notice(Notice.Reason.NOT_WAITING, "On the wall")), link.state.value.step)
    }

    @Test
    fun `a television that has forgotten this phone is not called again and again`() = test {
        val link = link().apply { open() }
        pair(link, wall)
        wall.phones.clear()
        radio.goAway()
        radio.calls.clear()

        repeat(5) { radio.hear(wall) }

        assertEquals(1, radio.calls.size)
        assertFalse(link.state.value.quiblos.first().isAwaited)

        // Tapping it is how the two meet again.
        wall.receiver.isWaitingForNew = true
        link.choose(wall.id)
        assertTrue(link.state.value.step is Step.Comparing)
    }

    @Test
    fun `one that does not answer is tried twice when it was tapped, and then said so`() = test {
        val link = link().apply { open() }
        radio.hear()
        radio.calls.clear()
        radio.deaf += "A1"

        link.choose(wall.id)
        assertEquals(Step.Connecting("On the wall"), link.state.value.step)
        advanceTimeBy(30_000)

        assertEquals(listOf("A1", "A1"), radio.calls)
        assertEquals(Step.Looking(Notice(Notice.Reason.LOST, "On the wall")), link.state.value.step)
    }

    @Test
    fun `one that never answered is asked less and less often`() = test {
        link().apply { open() }
        radio.deaf += "A1"

        repeat(120) {
            radio.hear(wall)
            advanceTimeBy(1_000)
        }

        assertTrue(radio.calls.size in 3..7, "${radio.calls.size} calls in two minutes")
    }

    @Test
    fun `forgetting one leaves it as somebody new`() = test {
        val link = link().apply { open() }
        pair(link, wall)
        link.leave()

        link.forget(wall.id)

        assertFalse(link.state.value.quiblos.single { it.name == "On the wall" }.isKnown)
        assertEquals("[]", written)
    }

    @Test
    fun `nothing is on while the app is away, and turning Bluetooth on is noticed`() = test {
        radio.state = RadioState.OFF
        val link = link().apply { open() }
        assertEquals(RadioState.OFF, link.state.value.radios[Way.BLUETOOTH])
        assertFalse(radio.isLooking)

        radio.change(RadioState.ON)
        assertEquals(RadioState.ON, link.state.value.radios[Way.BLUETOOTH])
        assertTrue(radio.isLooking)

        link.close()
        assertFalse(radio.isLooking)
        assertFalse(home.isLooking)
        assertEquals(RemoteState(), link.state.value)
    }

    @Test
    fun `a television at home is found and driven beside the ones over Bluetooth`() = test {
        val link = link().apply { open() }
        radio.hear()
        home.hear()
        assertEquals(listOf("LG", "On the desk", "On the wall"), link.state.value.quiblos.map { it.name })

        pair(link, lg, over = home)
        link.press(RemoteButton.OK, ButtonState.DOWN)

        assertEquals("LG", (link.state.value.step as Step.Connected).name)
        assertEquals(listOf("OK DOWN"), lg.done)
        assertFalse(radio.isLooking, "nothing else is wanted now")

        link.leave()
        assertTrue(radio.isLooking && home.isLooking)
        link.choose(wall.id)
        assertEquals(listOf("192.168.1.9:40000", "192.168.1.9:40000"), home.calls)
        assertEquals("A1", radio.calls.last())
    }

    @Test
    fun `Bluetooth going off does not touch the television at home`() = test {
        val link = link().apply { open() }
        pair(link, lg, over = home)

        radio.change(RadioState.OFF)
        radio.change(RadioState.ON)
        link.press(RemoteButton.UP, ButtonState.DOWN)

        assertEquals(listOf("UP DOWN"), lg.done)
        assertFalse(radio.isLooking)
    }

    @Test
    fun `a television at home comes back when the Wi-Fi does`() = test {
        val link = link().apply { open() }
        pair(link, lg, over = home)

        home.change(RadioState.OFF)
        assertEquals(Step.Looking(), link.state.value.step)
        assertTrue(radio.isLooking)
        assertFalse(home.isLooking)
        lg.address = "192.168.1.9:41111"
        home.change(RadioState.ON)
        home.hear()

        assertEquals("LG", (link.state.value.step as Step.Connected).name)
    }
}
