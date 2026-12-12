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
 * **And every return to an app that was left open** — [checkOnReturn] — because that is what most
 * opens are, and none of them shows a splash.
 *
 * The scheduled sync stays, for the app that is neither opened nor come back to: a television left
 * on the same screen for a week.
 */
class LaunchSync(
    private val sourceRepository: SourceRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val lock = Mutex()
    private var running: Deferred<Unit>? = null

    /** When the last run ended, whatever it found. Null until one has. */
    @Volatile
    private var finishedAtEpochMillis: Long? = null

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

    /**
     * The same, for an app that was already open and has come back to the front.
     *
     * **Most opens are this one.** A phone keeps the process for days and a television is left on
     * the app overnight, so "every launch" alone would have been once a week for exactly the
     * people who never close it — nothing shows a splash, and nothing asked.
     *
     * Unlike a launch, this has a floor: a quarter of an hour since the last answer. Coming back
     * is also what happens after a glance at a notification, a permission dialog or a rotation,
     * and a catalogue downloaded for each of those is an account spending its panel's patience on
     * nothing. A launch is a decision to open the app; this is not always one.
     *
     * A clock that has gone backwards counts as stale: the cheap boxes this runs on have no
     * battery behind their clocks, and "never again until the old time comes round" is the wrong
     * way to fail.
     */
    suspend fun checkOnReturn() {
        val sinceLast = finishedAtEpochMillis?.let { now() - it }
        if (sinceLast != null && sinceLast in 0 until RETURN_FLOOR_MILLIS) return
        check()
    }

    private suspend fun run() {
        try {
            refreshEverySource()
        } finally {
            finishedAtEpochMillis = now()
        }
    }

    private suspend fun refreshEverySource() {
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

    private companion object {
        /** Fifteen minutes. See [checkOnReturn]. */
        const val RETURN_FLOOR_MILLIS = 15L * 60 * 1000
    }
}
