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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

/** A stream that stalls is still playing, as far as the button is concerned (`BUG-108`). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class StalledIsStillPlayingTest {

    private val scope = TestScope(StandardTestDispatcher())
    private lateinit var fixture: EngineFixture
    private val state get() = fixture.controller.state.value

    @Before
    fun setUp() {
        fixture = EngineFixture(scope.backgroundScope)
        fixture.controller.prepare(channel())
    }

    @After
    fun tearDown() = fixture.close()

    @Test
    fun `the button offers pause from the first press to a stall and after it`() = scope.runTest {
        assertTrue("while it opens", state.isPlayingOrStarting)
        assertFalse("the controls have nothing to give way to yet", state.isUnderWay)

        begins()
        assertTrue(state.isPlayingOrStarting && state.isUnderWay)

        fixture.reports(Player.STATE_BUFFERING)
        assertTrue("through a stall", state.isPlayingOrStarting && state.isUnderWay)
    }

    @Test
    fun `paused in the middle of a stall it offers play, and stays paused`() = scope.runTest {
        begins()
        fixture.reports(Player.STATE_BUFFERING)

        fixture.controller.pause()

        assertFalse(state.isPlayingOrStarting)
        fixture.reports(Player.STATE_READY)
        assertEquals(PlaybackStatus.PAUSED, state.status)
    }

    /** The engine stops after it has reported the failure, and that took the message away. */
    @Test
    fun `a dropped stream says it is reconnecting for as long as it waits`() = scope.runTest {
        begins()

        fixture.drops()

        assertEquals(PlaybackStatus.BUFFERING, state.status)
        assertEquals(1, state.retryAttempt)
        assertTrue(state.isPlayingOrStarting)
    }

    @Test
    fun `a channel let go of in the background is not waiting for anything`() = scope.runTest {
        fixture.reports(Player.STATE_BUFFERING)

        fixture.controller.stop()

        assertEquals(PlaybackStatus.IDLE, state.status)
    }

    private fun begins() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        fixture.reports(Player.STATE_READY)
    }
}
