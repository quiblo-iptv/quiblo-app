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

package dev.quiblo.core.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** What the splash screen is currently waiting on during launch. */
sealed interface StartupState {

    /** Opening the local database, applying any schema migration, and preparing profiles. */
    data object MigratingDatabase : StartupState

    /** Backfilling cleaned title identities and script masks on upgraded catalogues. */
    data class IndexingCatalogue(val done: Int, val total: Int) : StartupState

    /** Asking providers for updates or warming the SQLite page cache. */
    data class PreparingLibrary(val syncPhase: SourceSyncPhase? = null) : StartupState

    /** All startup steps finished. */
    data object Ready : StartupState

    /**
     * Whether local database migration and indexing have completed.
     *
     * The splash never dismisses before this is true, so profile selection and browse screens
     * never race against a locked migration or background indexing storm.
     */
    val isCriticalWorkDone: Boolean
        get() = this is PreparingLibrary || this is Ready

    val isReady: Boolean
        get() = this is Ready
}

/**
 * Orchestrates launch work in order — database migration and profile session first, then any
 * catalogue indexing, then provider sync and page-cache warmup — so the splash screen can both
 * hold for local upgrades and explain what it is doing.
 */
class AppStartup(
    private val profiles: ProfileRepository,
    private val backfill: CatalogueIdentityBackfill,
    private val launchSync: LaunchSync,
    private val warmup: CatalogueWarmup,
    private val sources: SourceRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val started = AtomicBoolean(false)
    private val _state = MutableStateFlow<StartupState>(StartupState.MigratingDatabase)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    /**
     * Starts the one-time process launch sequence (idempotent).
     *
     * Called from `Application.onCreate` so migration and indexing begin immediately while the
     * first activity and splash screen are being created.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            runLaunchPipeline()
        }
    }

    /**
     * Runs the launch sync + warmup pass when a cold activity splash starts after [start] already
     * finished earlier in a kept-alive process.
     */
    suspend fun ensureSplashReady() {
        if (!started.get()) {
            start()
            return
        }
        if (_state.value != StartupState.Ready) return
        _state.value = StartupState.PreparingLibrary(sources.syncPhase.value)
        runSyncAndWarmup()
        _state.value = StartupState.Ready
    }

    private suspend fun runLaunchPipeline() {
        _state.value = StartupState.MigratingDatabase
        profiles.beginSession()

        backfill.run { done, total ->
            _state.value = StartupState.IndexingCatalogue(done = done, total = total)
        }

        _state.value = StartupState.PreparingLibrary(sources.syncPhase.value)
        runSyncAndWarmup()
        _state.value = StartupState.Ready
    }

    private suspend fun runSyncAndWarmup() = coroutineScope {
        val phaseWatcher = launch {
            sources.syncPhase.collect { phase ->
                if (_state.value is StartupState.PreparingLibrary) {
                    _state.value = StartupState.PreparingLibrary(phase)
                }
            }
        }
        try {
            val syncJob = async { launchSync.check() }
            val warmJob = async { warmup.warm() }
            syncJob.await()
            warmJob.await()
        } finally {
            phaseWatcher.cancel()
        }
    }
}
