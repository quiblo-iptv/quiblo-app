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

import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceReport
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * What opening the app asks of a provider.
 *
 * The catalogue used to be as new as the last scheduled sync, which is every four days: an episode
 * published in the morning was not in the app that evening. The splash now asks on every launch,
 * and these are the properties that make that safe to do so often — it merges, it does not stop at
 * the first provider that is down, it cannot keep the app from opening, and a splash that stops
 * waiting does not stop the download.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchSyncTest {

    private val sources: SourceRepository = mockk(relaxed = true)

    @Test
    fun `every source is asked, and merged rather than replaced`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L, 2L)
        coEvery { sources.refresh(any(), any()) } returns RefreshOutcome.Success(1L, REPORT)

        launchSync().check()

        // A replace renumbers the catalogue and dates an M3U playlist's every title today. On every
        // launch that would make Recently Added the whole catalogue, permanently.
        coVerify(exactly = 1) { sources.refresh(1L, merge = true) }
        coVerify(exactly = 1) { sources.refresh(2L, merge = true) }
        coVerify(exactly = 0) { sources.refresh(any(), merge = false) }
    }

    @Test
    fun `a provider that is down does not cost the one after it`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L, 2L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Failure(SourceError.NoNetwork)
        coEvery { sources.refresh(2L, any()) } returns RefreshOutcome.Success(2L, REPORT)

        launchSync().check()

        coVerify { sources.refresh(2L, merge = true) }
    }

    /**
     * The splash awaits this, so anything it throws is thrown at the splash.
     *
     * A provider's answer this app cannot read must be that provider's sync failing — never the app
     * failing to open, which is what an exception escaping here would be.
     */
    @Test
    fun `a sync that throws neither stops the others nor reaches the splash`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L, 2L)
        coEvery { sources.refresh(1L, any()) } throws IllegalStateException("unreadable")
        coEvery { sources.refresh(2L, any()) } returns RefreshOutcome.Success(2L, REPORT)

        launchSync().check()

        coVerify { sources.refresh(2L, merge = true) }
    }

    @Test
    fun `with no sources there is nothing to ask and nothing to wait for`() = runTest {
        coEvery { sources.allSourceIds() } returns emptyList()

        launchSync().check()

        coVerify(exactly = 0) { sources.refresh(any(), any()) }
    }

    /** The splash and anything else that asks at launch share one download, not one each. */
    @Test
    fun `two callers at once are one sync`() = runTest {
        val answer = CompletableDeferred<RefreshOutcome>()
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } coAnswers { answer.await() }
        val sync = launchSync()

        val first = launch { sync.check() }
        val second = launch { sync.check() }
        advanceUntilIdle()
        answer.complete(RefreshOutcome.Success(1L, REPORT))
        advanceUntilIdle()

        assertTrue(first.isCompleted && second.isCompleted)
        coVerify(exactly = 1) { sources.refresh(1L, merge = true) }
    }

    /**
     * Every launch, not the first launch of the process.
     *
     * A television keeps the process alive between one evening and the next, so "once per process"
     * would quietly be "once a week" — the same complaint with a different number in it.
     */
    @Test
    fun `the next launch asks again`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Success(1L, REPORT)
        val sync = launchSync()

        sync.check()
        sync.check()

        coVerify(exactly = 2) { sources.refresh(1L, merge = true) }
    }

    /**
     * The splash has a ceiling and a large catalogue outlasts it.
     *
     * What gives up is the waiting. Were the download cancelled with it, an account too large to
     * sync inside the splash would never sync at launch at all.
     */
    @Test
    fun `a splash that stops waiting does not stop the sync`() = runTest {
        val answer = CompletableDeferred<RefreshOutcome>()
        var finished = false
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } coAnswers { answer.await().also { finished = true } }
        val sync = launchSync()

        val splash = launch { sync.check() }
        advanceUntilIdle()
        splash.cancel()
        advanceUntilIdle()
        assertFalse(finished)

        answer.complete(RefreshOutcome.Success(1L, REPORT))
        advanceUntilIdle()

        assertTrue(finished, "the sync was cancelled along with the splash that was waiting for it")
    }

    /**
     * A phone keeps the process for days; a television is left on the app overnight.
     *
     * Neither shows a splash when it is picked up again, so asking only at launch was asking once
     * a week for the people who use the app most.
     */
    @Test
    fun `coming back to an app left open asks again`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Success(1L, REPORT)
        val sync = launchSync()
        sync.check()

        clock += 3 * HOUR
        sync.checkOnReturn()

        coVerify(exactly = 2) { sources.refresh(1L, merge = true) }
    }

    /** A glance at a notification is not opening the app, and neither is a rotation. */
    @Test
    fun `coming back moments after the last answer asks nothing`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Success(1L, REPORT)
        val sync = launchSync()
        sync.check()

        clock += MINUTE
        sync.checkOnReturn()

        coVerify(exactly = 1) { sources.refresh(1L, merge = true) }
    }

    /** The floor is for returns. A launch a minute after the last one still asks. */
    @Test
    fun `a launch asks however recently the last one did`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Success(1L, REPORT)
        val sync = launchSync()
        sync.checkOnReturn()

        clock += MINUTE
        sync.check()

        coVerify(exactly = 2) { sources.refresh(1L, merge = true) }
    }

    /** A box whose clock was corrected backwards must not wait for the old time to come round. */
    @Test
    fun `a clock that went backwards counts as stale`() = runTest {
        coEvery { sources.allSourceIds() } returns listOf(1L)
        coEvery { sources.refresh(1L, any()) } returns RefreshOutcome.Success(1L, REPORT)
        val sync = launchSync()
        sync.check()

        clock -= 3 * HOUR
        sync.checkOnReturn()

        coVerify(exactly = 2) { sources.refresh(1L, merge = true) }
    }

    private var clock = 1_000_000_000_000L

    /** On the test's own clock, and on a scope that is not the caller's — which is the point. */
    private fun TestScope.launchSync() = LaunchSync(
        sourceRepository = sources,
        now = { clock },
        scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
    )

    private companion object {
        val REPORT = SourceReport(parsedEntries = 1, skippedEntries = 0)
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}
