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

package dev.quiblo.feature.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.quiblo.core.data.RefreshOutcome
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.core.model.LiveFormat
import dev.quiblo.core.model.Source
import dev.quiblo.core.model.SourceKind
import dev.quiblo.source.api.Credentials
import dev.quiblo.source.api.SourceError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the add-source form is currently doing. */
sealed interface AddSourceState {

    data object Idle : AddSourceState

    data object Working : AddSourceState

    /**
     * @param skippedEntries entries the parser could not use. Surfaced to the user rather
     *   than swallowed (AC-PL-04).
     */
    data class Added(val channelCount: Int, val skippedEntries: Int) : AddSourceState

    data class Failed(val error: SourceError) : AddSourceState
}

class SourcesViewModel(
    private val repository: SourceRepository,
) : ViewModel() {

    val sources: StateFlow<List<Source>> = repository.observeSources()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    private val _addState = MutableStateFlow<AddSourceState>(AddSourceState.Idle)
    val addState: StateFlow<AddSourceState> = _addState.asStateFlow()

    /**
     * Adds an M3U playlist by URL or by picked document.
     *
     * @param name the user's label. Falls back to a derived name when left blank, because
     *   forcing a name before the user knows what the playlist contains is friction.
     */
    /**
     * @return false when the input was rejected without anything being attempted.
     *
     * A caller needs to know, because "nothing happened" and "something is happening" look
     * identical on screen otherwise. The television form used to close on a rejected save,
     * leaving no source, no message, and no way to tell that from never having pressed the
     * button at all.
     */
    fun addM3uSource(name: String, location: String): Boolean {
        if (location.isBlank()) return false

        _addState.value = AddSourceState.Working
        viewModelScope.launch {
            val label = name.ifBlank { nameFromAddress(location) }
            when (val outcome = repository.addSource(label, location, SourceKind.M3U)) {
                is RefreshOutcome.Failure -> _addState.value = AddSourceState.Failed(outcome.error)

                is RefreshOutcome.Success -> _addState.value = AddSourceState.Added(
                    channelCount = outcome.report.parsedEntries,
                    skippedEntries = outcome.report.skippedEntries,
                )
            }
        }
        return true
    }

    /**
     * Adds an Xtream account.
     *
     * The password is passed straight through to the encrypted store and is never held
     * in this ViewModel's state, so it cannot survive in a saved-state bundle or reach a
     * crash trace (AC-XT-04).
     */
    fun addXtreamSource(
        name: String,
        baseUrl: String,
        username: String,
        password: String,
    ): Boolean {
        if (baseUrl.isBlank() || username.isBlank() || password.isBlank()) return false

        _addState.value = AddSourceState.Working
        viewModelScope.launch {
            val label = name.ifBlank { nameFromAddress(baseUrl) }
            val outcome = repository.addSource(
                name = label,
                url = baseUrl,
                kind = SourceKind.XTREAM,
                credentials = Credentials(username.trim(), password),
            )
            _addState.value = when (outcome) {
                is RefreshOutcome.Failure -> AddSourceState.Failed(outcome.error)
                is RefreshOutcome.Success -> AddSourceState.Added(
                    channelCount = outcome.report.parsedEntries,
                    skippedEntries = outcome.report.skippedEntries,
                )
            }
        }
        return true
    }

    /**
     * Adds what a form holds, whichever of the two it turns out to be.
     *
     * Neither credential given means a playlist; either one given means an account, and an account needs both.
     */
    fun addSource(name: String, url: String, username: String, password: String): Boolean =
        if (username.isBlank() && password.isBlank()) {
            addM3uSource(name, url)
        } else {
            addXtreamSource(name, url, username, password)
        }

    /**
     * Changes a source's name, address or account and reloads it, keeping its favourites and
     * history (`BUG-042`).
     *
     * For an Xtream source an empty [password] keeps the stored one, so the form never needs to
     * hold or show it. If the panel refuses the change, the source is left exactly as it was and
     * the refusal is reported like a failed add.
     *
     * @return false when the input was rejected without anything being attempted.
     */
    // One parameter per field of the edit form, and that is the whole of the count.
    @Suppress("LongParameterList")
    fun editSource(
        source: Source,
        name: String,
        url: String,
        username: String = "",
        password: String = "",
        /** Which container live channels are asked for (`BUG-043`); null keeps the current choice. */
        liveFormat: LiveFormat? = null,
    ): Boolean {
        if (url.isBlank()) return false
        if (source.kind == SourceKind.XTREAM && username.isBlank()) return false

        _addState.value = AddSourceState.Working
        viewModelScope.launch {
            val outcome = repository.editSource(
                sourceId = source.id,
                name = name,
                url = url,
                username = username.takeIf { source.kind == SourceKind.XTREAM },
                password = password.takeIf { source.kind == SourceKind.XTREAM },
                liveFormat = liveFormat.takeIf { source.kind == SourceKind.XTREAM },
            )
            _addState.value = when (outcome) {
                is RefreshOutcome.Failure -> AddSourceState.Failed(outcome.error)
                is RefreshOutcome.Success -> AddSourceState.Added(
                    channelCount = outcome.report.parsedEntries,
                    skippedEntries = outcome.report.skippedEntries,
                )
            }
        }
        return true
    }

    /** The stored account name, to start an edit form with. Never the password. */
    suspend fun usernameOf(sourceId: Long): String = repository.username(sourceId).orEmpty()

    fun refresh(sourceId: Long) {
        _addState.value = AddSourceState.Working
        viewModelScope.launch {
            when (val outcome = repository.refresh(sourceId)) {
                is RefreshOutcome.Failure -> _addState.value = AddSourceState.Failed(outcome.error)
                is RefreshOutcome.Success -> _addState.value = AddSourceState.Added(
                    channelCount = outcome.report.parsedEntries,
                    skippedEntries = outcome.report.skippedEntries,
                )
            }
        }
    }

    fun delete(sourceId: Long) {
        viewModelScope.launch { repository.deleteSource(sourceId) }
    }

    fun dismissResult() {
        _addState.value = AddSourceState.Idle
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * A readable label from the last meaningful path segment, never the full URL.
 *
 * What is after the `?` goes first: a `/` in it would make the last segment a part of a password (`BUG-120`).
 */
internal fun nameFromAddress(location: String): String =
    location.substringBefore('?')
        .substringAfterLast('/')
        .removeSuffix(".m3u")
        .removeSuffix(".m3u8")
        .ifBlank { "Playlist" }
