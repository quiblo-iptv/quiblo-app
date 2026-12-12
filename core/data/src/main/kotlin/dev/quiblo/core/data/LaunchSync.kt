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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Asks every provider what it has, each time the app is opened.
 *
 * **A catalogue was only as new as the last scheduled sync**, which runs every four days. A series
 * that gained an episode this morning, or a film published an hour ago, was not in the app that
 * evening or the three after it, and nothing a viewer could see said why — short of finding the
 * refresh button in Sources, which is not where anybody looks for a missing episode. The splash was
 * on screen the whole time, warming a database that was already out of date.
 *
 * So the splash asks. The answer is folded in with [SourceRepository.refresh]'s merge, which keeps
 * every id and arrival date and — since this — writes only the rows that differ, so a provider
 * with nothing new costs the requests and not one write.
 *
 * **Every launch, with no interval of its own.** An interval is how "regularly" became "every four
 * days" in the first place, and the person who published an episode a minute ago is exactly the
 * one who opens the app to look for it. What stops this from flooding a panel is what stops every
 * other request to one: the source's own rate limiter, and its refusal gate, which this goes
 * through like any refresh.
 *
 * **Nothing here is reported.** A provider that is down, a television with no network, an account
 * that has lapsed: the catalogue already stored is left exactly as it was (`AC-DATA-05`), and the
 * screens that have a reason to say so say so when they are asked to play something.
 *
 * The scheduled sync stays. It covers the app that is never closed — a television left on the same
 * activity for a week does not launch anything.
 */
class LaunchSync(
    private val sourceRepository: SourceRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val lock = Mutex()
    private var running: Deferred<Unit>? = null

    /**
     * Brings every source up to date, and returns when that is done.
     *
     * The work belongs to this class's scope rather than the caller's: a splash that gives up
     * waiting — it has a ceiling, and a large catalogue on a slow line outlasts it — cancels its
     * wait and not the download. The merge lands behind whatever screen is showing by then, and
     * every catalogue screen is a database flow, so the new titles simply arrive.
     *
     * Concurrent callers join the run already in flight rather than starting a second one.
     */
    suspend fun check() {
        val work = lock.withLock {
            running?.takeIf { it.isActive } ?: scope.async { run() }.also { running = it }
        }
        work.await()
    }

    private suspend fun run() {
        // One at a time, and every one attempted: two accounts where the first is down should
        // still leave the second up to date, which is the rule the scheduled sync keeps too.
        for (sourceId in sourceRepository.allSourceIds()) {
            try {
                sourceRepository.refresh(sourceId, merge = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ignored: Exception) {
                // A provider's answer this app cannot read is that provider's sync failing, not a
                // reason for the app behind the splash not to open. What is stored stays.
            }
        }
    }
}
