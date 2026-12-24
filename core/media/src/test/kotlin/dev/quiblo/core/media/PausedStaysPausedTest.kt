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
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. */
private const val ROBOLECTRIC_SDK = 34

/** A film that was paused stays paused, whatever its connection does meanwhile (`BUG-101`). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class PausedStaysPausedTest {

    private val scope = TestScope(StandardTestDispatcher())
    private lateinit var fixture: EngineFixture

    @Before
    fun setUp() {
        fixture = EngineFixture(scope.backgroundScope)
    }

    @After
    fun tearDown() = fixture.close()

    @Test
    fun `mending a dropped connection does not start a paused film`() = scope.runTest {
        fixture.controller.prepare(film())
        fixture.reports(Player.STATE_READY)
        fixture.controller.pause()

        fixture.drops()
        advanceTimeBy(RETRIES_DONE_MILLIS)

        verify(atLeast = 2) { fixture.engine.prepare() }
        assertFalse(fixture.playWhenReady)
    }

    @Test
    fun `a film that takes too long to open does not start once the viewer has gone`() = scope.runTest {
        fixture.controller.prepare(film())
        fixture.controller.pause()

        fixture.drops()
        advanceTimeBy(RETRIES_DONE_MILLIS)

        assertFalse(fixture.playWhenReady)
    }

    @Test
    fun `a film that was playing carries on after its connection is mended`() = scope.runTest {
        fixture.controller.prepare(film())
        fixture.reports(Player.STATE_READY)

        fixture.drops()
        advanceTimeBy(RETRIES_DONE_MILLIS)

        verify(atLeast = 2) { fixture.engine.prepare() }
        assertTrue(fixture.playWhenReady)
    }

    /** The engine pauses by itself when headphones are pulled out, but only one that was built to (`BUG-111`). */
    @Test
    fun `the engine is built to pause when headphones are pulled out`() {
        verify { anyConstructed<ExoPlayer.Builder>().setHandleAudioBecomingNoisy(true) }
    }

    @Test
    fun `Try again plays`() = scope.runTest {
        fixture.controller.prepare(film())
        fixture.controller.pause()

        fixture.controller.retry()

        assertTrue(fixture.playWhenReady)
    }

    private companion object {
        /** Past the first of the backed-off attempts, which is where the film used to start. */
        const val RETRIES_DONE_MILLIS = 5_000L
    }
}
