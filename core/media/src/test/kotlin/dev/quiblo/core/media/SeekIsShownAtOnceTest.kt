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
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. */
private const val ROBOLECTRIC_SDK = 34

/** A seek is where the film is from the moment it is asked for (`BUG-102`). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class SeekIsShownAtOnceTest {

    private val scope = TestScope(StandardTestDispatcher())
    private lateinit var fixture: EngineFixture

    @Before
    fun setUp() {
        fixture = EngineFixture(scope.backgroundScope)
        every { fixture.engine.isCurrentMediaItemSeekable } returns true
        every { fixture.engine.duration } returns DURATION
        fixture.controller.prepare(film())
        fixture.reports(Player.STATE_READY)
    }

    @After
    fun tearDown() = fixture.close()

    /** No time passes between them, so nothing has looked at the engine again in the meantime. */
    @Test
    fun `three quick skips are three skips`() = scope.runTest {
        repeat(3) { fixture.controller.seekTo(position() + TEN_SECONDS) }

        verifyOrder {
            fixture.engine.seekTo(TEN_SECONDS)
            fixture.engine.seekTo(TEN_SECONDS * 2)
            fixture.engine.seekTo(TEN_SECONDS * 3)
        }
        assertEquals(TEN_SECONDS * 3, position())
    }

    @Test
    fun `a skip past the end is shown at the end`() = scope.runTest {
        fixture.controller.seekTo(DURATION + TEN_SECONDS)

        assertEquals(DURATION, position())
    }

    private fun position() = fixture.controller.state.value.positionMillis

    private companion object {
        const val TEN_SECONDS = 10_000L
        const val DURATION = 3_600_000L
    }
}
