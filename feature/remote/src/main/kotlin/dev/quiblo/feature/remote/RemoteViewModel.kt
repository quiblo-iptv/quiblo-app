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

package dev.quiblo.feature.remote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the remote's screen does with the set. The set is let go of when the screen is left (AC-REMOTE-06). */
class RemoteViewModel(private val link: TelevisionLink) : ViewModel() {

    val state: StateFlow<LinkState> = link.state

    private val _isUntypable = MutableStateFlow(false)

    /** The last text had a letter in it that a keyboard does not have, and was not sent. */
    val isUntypable: StateFlow<Boolean> = _isUntypable.asStateFlow()

    fun open() = link.open()

    fun connect(television: Television) = link.connect(television)

    fun press(key: RemoteKey) {
        viewModelScope.launch { link.press(key) }
    }

    /** [onSent] is called once the set has all of [text], so that a text that could not be sent stays to be mended. */
    fun type(text: String, onSent: () -> Unit) {
        viewModelScope.launch {
            val isSent = link.type(text)
            _isUntypable.value = !isSent
            if (isSent) onSent()
        }
    }

    fun close() = link.close()

    override fun onCleared() {
        link.close()
        super.onCleared()
    }
}
