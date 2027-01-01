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

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppStartupTest {

    @Test
    fun `start runs migration, indexing with progress, and sync plus warmup before becoming Ready`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val syncPhase = MutableStateFlow<SourceSyncPhase?>(null)
        val observed = mutableListOf<StartupState>()

        val profiles: ProfileRepository = mockk(relaxed = true)
        val backfill: CatalogueIdentityBackfill = mockk()
        val launchSync: LaunchSync = mockk()
        val warmup: CatalogueWarmup = mockk()
        val sources: SourceRepository = mockk { every { this@mockk.syncPhase } returns syncPhase }

        val startup = AppStartup(
            profiles = profiles,
            backfill = backfill,
            launchSync = launchSync,
            warmup = warmup,
            sources = sources,
            scope = TestScope(dispatcher),
        )

        coEvery { profiles.beginSession() } answers {
            observed += startup.state.value
        }
        coEvery { backfill.run(any()) } answers {
            val onProgress = firstArg<(Int, Int) -> Unit>()
            onProgress(0, 1000)
            observed += startup.state.value
            onProgress(500, 1000)
            observed += startup.state.value
            onProgress(1000, 1000)
            observed += startup.state.value
        }
        coEvery { launchSync.check() } answers {
            observed += startup.state.value
        }
        coEvery { warmup.warm() } returns Unit

        assertEquals(StartupState.MigratingDatabase, startup.state.value)
        assertFalse(startup.state.value.isCriticalWorkDone)
        assertFalse(startup.state.value.isReady)

        startup.start()
        startup.start() // Idempotent
        advanceUntilIdle()

        assertEquals(StartupState.Ready, startup.state.value)
        assertTrue(startup.state.value.isCriticalWorkDone)
        assertTrue(startup.state.value.isReady)
        assertEquals(
            listOf(
                StartupState.MigratingDatabase,
                StartupState.IndexingCatalogue(0, 1000),
                StartupState.IndexingCatalogue(500, 1000),
                StartupState.IndexingCatalogue(1000, 1000),
                StartupState.PreparingLibrary(null),
            ),
            observed,
        )
        coVerify(exactly = 1) { profiles.beginSession() }
        coVerify(exactly = 1) { launchSync.check() }
        coVerify(exactly = 1) { warmup.warm() }
    }

    @Test
    fun `ensureSplashReady re-runs sync and warmup once already Ready`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val syncPhase = MutableStateFlow<SourceSyncPhase?>(null)
        val profiles: ProfileRepository = mockk(relaxed = true)
        val backfill: CatalogueIdentityBackfill = mockk { coEvery { run(any()) } returns Unit }
        val launchSync: LaunchSync = mockk { coEvery { check() } returns Unit }
        val warmup: CatalogueWarmup = mockk { coEvery { warm() } returns Unit }
        val sources: SourceRepository = mockk { every { this@mockk.syncPhase } returns syncPhase }

        val startup = AppStartup(
            profiles = profiles,
            backfill = backfill,
            launchSync = launchSync,
            warmup = warmup,
            sources = sources,
            scope = TestScope(dispatcher),
        )

        startup.start()
        advanceUntilIdle()
        assertEquals(StartupState.Ready, startup.state.value)

        startup.ensureSplashReady()
        assertEquals(StartupState.Ready, startup.state.value)
        coVerify(exactly = 2) { launchSync.check() }
        coVerify(exactly = 2) { warmup.warm() }
    }
}
