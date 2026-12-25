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

import androidx.media3.common.PlaybackException
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * What takes a viewer's subtitles away (`BUG-079`).
 *
 * A connection that dropped for a moment used to, for the rest of the film.
 */
class SubtitleFailureTest {

    private val deadSubtitle =
        EngineFailure(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpStatus = 404, fromSubtitle = true)

    @Test
    fun `a subtitle that will not load does, once, while it is showing`() {
        assertTrue(dropsSubtitles(deadSubtitle, showing = true, alreadyDropped = false))
        assertFalse(dropsSubtitles(deadSubtitle, showing = true, alreadyDropped = true))
        assertFalse(dropsSubtitles(deadSubtitle, showing = false, alreadyDropped = false))
    }

    @Test
    fun `the stream's own failures do not`() {
        listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
        ).forEach { code ->
            assertFalse(dropsSubtitles(EngineFailure(code), showing = true, alreadyDropped = false), "code $code")
        }
    }

    @Test
    fun `a fault that names no stream is given the benefit of the doubt`() {
        val fault = EngineFailure(PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK)

        assertTrue(dropsSubtitles(fault, showing = true, alreadyDropped = false))
    }

    @Test
    fun `a failure is a subtitle's when it carries that subtitle's error`() {
        val subtitles = IOException("refused")
        val reported = IllegalStateException(IllegalStateException(subtitles))

        assertTrue(reported.isCausedBy(subtitles))
        assertFalse(reported.isCausedBy(IOException("refused")), "a different load, failing the same way")
        assertFalse(reported.isCausedBy(null))
    }
}
