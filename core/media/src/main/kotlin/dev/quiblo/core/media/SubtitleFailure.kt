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

/**
 * Whether to answer [failure] by switching subtitles off and carrying on (`BUG-045`).
 *
 * Only when it is a subtitle that failed (`BUG-079`). Any failure used to do, so a connection that
 * dropped for a moment took the viewer's subtitles with it and blamed them for it. A fault inside
 * the engine that names no stream counts too: it may be the subtitle, and nothing else about it can
 * be mended here.
 */
internal fun dropsSubtitles(failure: EngineFailure, showing: Boolean, alreadyDropped: Boolean): Boolean =
    showing && !alreadyDropped &&
        (failure.fromSubtitle || failure.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK)

/**
 * Whether [error] is this failure, or somewhere in the chain behind it.
 *
 * The same object and not an equal one: the engine hands on the very exception a load ended with.
 */
internal fun Throwable.isCausedBy(error: Throwable?): Boolean =
    error != null && generateSequence(this) { it.cause }.take(MAX_CAUSE_DEPTH).any { it === error }

/** Far enough to reach any real cause, and a stop for a chain that loops back on itself. */
internal const val MAX_CAUSE_DEPTH = 16
