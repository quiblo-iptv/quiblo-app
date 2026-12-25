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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester

/**
 * The row something was opened from, for a paged list to land on when the viewer comes back (`BUG-097`).
 *
 * The shelves have had this since `027`. The two screens that are one long list, Live and a catalogue
 * with its categories merged, never asked [TvReturnSignal] anything: the remote came back to the tab
 * bar, and the signal they left unspent was read by the next tab the viewer walked to, which took the
 * remote off the bar.
 */
@Stable
internal class TvReturnCursor(private val openedId: MutableState<Long?>, private val focus: FocusRequester) {

    /** Remembers [id] as the row to come back to. Called as it is opened. */
    fun open(id: Long) {
        openedId.value = id
    }

    /** Puts the remote on that row, for something that was open over the list and has closed. */
    suspend fun land() = focus.insistOnFocus()

    /** For the one row a returning viewer should land on, and null for every other. */
    fun requesterFor(id: Long): FocusRequester? = focus.takeIf { id == openedId.value }
}

/**
 * A cursor that survives the list being taken away and built again.
 *
 * @param hasRows whether the list has anything in it. Asked for because the rows arrive after the
 *   screen does, and a row that has not been built cannot take the remote.
 */
@Composable
internal fun rememberReturnCursor(hasRows: Boolean): TvReturnCursor {
    // Saved for the same reason the shelves save theirs: the list is destroyed by exactly the
    // journey this is for. By id, because a refresh in the meantime moves every index.
    val openedId = rememberSaveable { mutableStateOf<Long?>(null) }
    val focus = remember { FocusRequester() }

    val returning = LocalTvReturn.current
    LaunchedEffect(hasRows) {
        if (!hasRows || openedId.value == null) return@LaunchedEffect
        if (returning.consume()) focus.insistOnFocus()
    }

    return remember { TvReturnCursor(openedId, focus) }
}
