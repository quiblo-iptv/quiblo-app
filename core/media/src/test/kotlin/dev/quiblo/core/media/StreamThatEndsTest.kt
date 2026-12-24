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

package dev.quiblo.core.media

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** The newest Android Robolectric 4.16 ships an image for. */
private const val ROBOLECTRIC_SDK = 34

/** What happens when a stream says it is over: a channel is not, and a film is (`BUG-104`). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class StreamThatEndsTest {

    private val scope = TestScope(StandardTestDispatcher())
    private lateinit var fixture: EngineFixture
    private val state get() = fixture.controller.state.value

    @Before
    fun setUp() {
        fixture = EngineFixture(scope.backgroundScope)
    }

    @After
    fun tearDown() = fixture.close()

    @Test
    fun `a channel the server closes is opened again`() = scope.runTest {
        fixture.controller.prepare(channel())
        playsFor(Duration.ofMinutes(20))

        fixture.reports(Player.STATE_ENDED)

        assertEquals(PlaybackStatus.BUFFERING, state.status)
        assertEquals(1, state.retryAttempt)
        advanceTimeBy(RETRY_DONE_MILLIS)
        verify(exactly = 2) { fixture.engine.prepare() }
        verify { fixture.engine.seekToDefaultPosition() }
    }

    /** A provider that closes every stream after two seconds must not be asked for a new one all night. */
    @Test
    fun `a channel that keeps ending at once is given up on`() = scope.runTest {
        fixture.controller.prepare(channel())
        repeat(MAX_RETRIES) {
            playsFor(Duration.ofSeconds(2))
            fixture.reports(Player.STATE_ENDED)
            assertEquals(PlaybackStatus.BUFFERING, state.status)
            advanceTimeBy(RETRY_DONE_MILLIS)
        }
        playsFor(Duration.ofSeconds(2))
        fixture.reports(Player.STATE_ENDED)
        advanceTimeBy(RETRY_DONE_MILLIS)

        assertEquals(PlaybackStatus.ERROR, state.status)
        verify(exactly = 1 + MAX_RETRIES) { fixture.engine.prepare() }
        assertFalse(state.holdsScreenOn)
    }

    @Test
    fun `a channel closed every few minutes is always opened again`() = scope.runTest {
        fixture.controller.prepare(channel())
        repeat(MAX_RETRIES * 3) {
            playsFor(Duration.ofMinutes(5))
            fixture.reports(Player.STATE_ENDED)
            assertEquals(1, state.retryAttempt)
            advanceTimeBy(RETRY_DONE_MILLIS)
        }

        assertEquals(PlaybackStatus.BUFFERING, state.status)
    }

    @Test
    fun `a film that finishes stays finished, and Play starts it over`() = scope.runTest {
        fixture.controller.prepare(film())
        playsFor(Duration.ofMinutes(90))
        fixture.reports(Player.STATE_ENDED)
        every { fixture.engine.playbackState } returns Player.STATE_ENDED
        advanceTimeBy(RETRY_DONE_MILLIS)

        assertEquals(PlaybackStatus.ENDED, state.status)
        assertFalse(state.holdsScreenOn)
        verify(exactly = 1) { fixture.engine.prepare() }

        fixture.controller.play()

        verify { fixture.engine.seekTo(0L) }
        assertTrue(fixture.playWhenReady)
    }

    private fun playsFor(time: Duration) {
        fixture.reports(Player.STATE_READY)
        ShadowSystemClock.advanceBy(time)
    }

    private companion object {
        /** Past the longest of the backed-off waits. */
        const val RETRY_DONE_MILLIS = 5_000L
    }
}
