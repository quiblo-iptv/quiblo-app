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

import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView
import io.mockk.every
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The line that was being said when a film was left stood over the next one (`BUG-132`).
 *
 * An engine that is released never says that its line has ended, and its listeners could not hear it.
 */
@OptIn(ExperimentalCoroutinesApi::class, UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class LastLineGoesWithTheFilmTest {

    private val scope: CoroutineScope = TestScope(StandardTestDispatcher()).backgroundScope
    private lateinit var fixture: EngineFixture

    /** What is written on the picture. */
    private var shown: List<Cue>? = null

    @Before
    fun setUp() {
        fixture = EngineFixture(scope)
        mockkConstructor(SubtitleView::class)
        every { anyConstructed<SubtitleView>().setCues(any()) } answers { shown = firstArg() }
        fixture.controller.prepare(film())
        fixture.controller.subtitleOutput(RuntimeEnvironment.getApplication())
        fixture.says(LINE)
        assertEquals(listOf(LINE), shown)
    }

    @After
    fun tearDown() {
        unmockkConstructor(SubtitleView::class)
        fixture.close()
    }

    @Test
    fun `leaving a film takes its line with it`() {
        fixture.controller.discardEngine()

        assertEquals(emptyList<Cue>(), shown)
    }

    @Test
    fun `and so does going from a film to a channel`() {
        fixture.controller.prepare(channel())

        assertEquals(emptyList<Cue>(), shown)
    }

    private companion object {
        val LINE: Cue = Cue.Builder().setText("Goodbye.").build()
    }
}
