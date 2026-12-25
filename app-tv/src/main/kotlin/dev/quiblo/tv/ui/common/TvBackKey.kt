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

package dev.quiblo.tv.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Back as a key, for the remotes that never make anything else of it (`BUG-032`).
 *
 * **Acts when the key comes up, never when it goes down** (`BUG-131`). From Android 16 a press goes both ways: down to
 * the view that has the focus, and up to the back dispatcher. Acting on the way down closed what was on top, and the
 * dispatcher then closed what was under it with the same press. Whoever uses this has a `BackHandler` that does the
 * same thing, and of the two only one ever sees the key come up.
 *
 * @param closes whether there is something here for Back to close. When there is not, the press is Android's.
 */
internal fun Modifier.onBackKey(closes: () -> Boolean = { true }, close: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.key != Key.Back || !closes()) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) close()
        true
    }
