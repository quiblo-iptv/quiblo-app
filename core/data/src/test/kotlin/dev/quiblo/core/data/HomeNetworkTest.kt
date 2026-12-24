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

package dev.quiblo.core.data

import app.cash.turbine.test
import dev.quiblo.source.api.MediaSource
import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.net.InetAddress
import java.net.UnknownHostException

/** When the viewer is asked about their home network, and when they are left alone (`BUG-115`). */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeNetworkTest {

    private var isAllowed = false

    private fun TestScope.homeNetwork() = HomeNetwork(
        isAllowed = { isAllowed },
        addressesOf = { host ->
            when (host) {
                "box.example.invalid" -> listOf(InetAddress.getByName("192.168.1.20"))
                "provider.example.invalid" -> listOf(InetAddress.getByName("203.0.113.7"))
                "gone.example.invalid" -> throw UnknownHostException(host)
                // An address is not looked up, so this is no request to anybody.
                else -> listOf(InetAddress.getByName(host))
            }
        },
        dispatcher = UnconfinedTestDispatcher(testScheduler),
    )

    @ParameterizedTest
    @CsvSource(
        "http://192.168.1.20:8080/list.m3u, true",
        "http://10.0.0.2, true",
        "http://172.16.4.4/a, true",
        "http://100.64.3.1/a, true",
        "http://169.254.10.1/a, true",
        "http://[fd00::1]:8080/a, true",
        "http://nas.local/list.m3u, true",
        "http://box.example.invalid/list.m3u, true",
        "http://provider.example.invalid:8080, false",
        "http://100.128.0.1/a, false",
        "http://[2001:db8::1]/a, false",
        "http://gone.example.invalid/a, false",
        "content://documents/list, false",
        "not an address, false",
    )
    fun `only an address in the home is asked about`(url: String, isAsked: Boolean) = runTest {
        val homeNetwork = homeNetwork()
        homeNetwork.isAsking.test {
            assertFalse(awaitItem())

            val load = launch { homeNetwork.awaitAccess(url) }
            runCurrent()

            assertEquals(isAsked, homeNetwork.isAsking.value)
            homeNetwork.onAnswer()
            runCurrent()
            assertTrue(load.isCompleted)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `whoever has said yes, or has an older Android, is not asked`() = runTest {
        isAllowed = true
        val homeNetwork = homeNetwork()
        homeNetwork.isAsking.test {
            homeNetwork.awaitAccess(HOME)

            assertFalse(awaitItem())
            expectNoEvents()
        }
    }

    @Test
    fun `a refusal is not argued with`() = runTest {
        val homeNetwork = homeNetwork()
        homeNetwork.isAsking.test {
            val first = launch { homeNetwork.awaitAccess(HOME) }
            runCurrent()
            homeNetwork.onAnswer()
            runCurrent()
            assertTrue(first.isCompleted)

            homeNetwork.awaitAccess(HOME)

            assertEquals(listOf(false, true, false), List(3) { awaitItem() })
            expectNoEvents()
        }
    }

    @Test
    fun `with no screen up nothing waits`() = runTest {
        val homeNetwork = homeNetwork()

        homeNetwork.awaitAccess(HOME)

        assertFalse(homeNetwork.isAsking.value)
    }

    @Test
    fun `a question nobody answers is given up`() = runTest {
        val homeNetwork = homeNetwork()
        homeNetwork.isAsking.test {
            homeNetwork.awaitAccess(HOME)

            assertFalse(homeNetwork.isAsking.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a playlist in the home loads once the question is answered and not before`() = runTest {
        val homeNetwork = homeNetwork()
        val source = mockk<MediaSource>()
        coEvery { source.load(any()) } returns SourceResult.Failure(SourceError.EmptyPlaylist)
        homeNetwork.isAsking.test {
            val load = launch { homeNetwork.around(source).load(SourceRequest(1L, HOME)) }
            runCurrent()
            coVerify(exactly = 0) { source.load(any()) }

            homeNetwork.onAnswer()
            runCurrent()

            assertTrue(load.isCompleted)
            coVerify(exactly = 1) { source.load(SourceRequest(1L, HOME)) }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private companion object {
        const val HOME = "http://192.168.1.20/list.m3u"
    }
}
