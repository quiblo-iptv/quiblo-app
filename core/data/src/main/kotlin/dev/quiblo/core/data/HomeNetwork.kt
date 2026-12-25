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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.quiblo.source.api.MediaSource
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException

/**
 * Waits for the viewer to let the app reach a server in their own home, where Android asks (`BUG-115`).
 *
 * Android 17 refuses every connection to the home network from an app built for it until the viewer has said
 * yes, and says nothing about it: a playlist on the computer in the next room was simply unreachable.
 *
 * Asked once for as long as the app is running, and only for a source that is at such an address. Whoever is on
 * the internet, which is nearly everybody, is never asked anything. With no screen up, as when the scheduled sync
 * runs, there is nobody to ask and nothing waits.
 *
 * @param isAllowed whether there is nothing to ask for: an older Android, or a viewer who has said yes.
 */
class HomeNetwork(
    private val isAllowed: () -> Boolean,
    private val addressesOf: (host: String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _isAsking = MutableStateFlow(false)

    /** True while a load waits for an answer. The screen that collects this is the one that asks. */
    val isAsking: StateFlow<Boolean> = _isAsking.asStateFlow()

    private val lock = Mutex()
    private var wasAsked = false

    /** [source], which now asks before it loads. Everything else it can do is reached without this. */
    fun around(source: MediaSource): MediaSource = object : MediaSource by source {
        override suspend fun load(request: SourceRequest): SourceResult {
            awaitAccess(request.location)
            return source.load(request)
        }
    }

    /** Comes back when [url] may be tried, whatever the viewer answered: a refusal is the connection's to report. */
    suspend fun awaitAccess(url: String) {
        if (isAllowed() || !isInTheHome(url)) return
        lock.withLock {
            if (wasAsked || isAllowed() || !hasSomebodyToAsk()) return
            wasAsked = true
            _isAsking.value = true
            withTimeoutOrNull(ANSWER_MILLIS) { _isAsking.first { !it } }
            _isAsking.value = false
        }
    }

    /** The launch asks its providers a moment before its first screen is there. */
    private suspend fun hasSomebodyToAsk(): Boolean =
        withTimeoutOrNull(SCREEN_MILLIS) { _isAsking.subscriptionCount.first { it > 0 } } != null

    fun onAnswer() {
        _isAsking.value = false
    }

    private suspend fun isInTheHome(url: String): Boolean = withContext(dispatcher) {
        val host = try {
            URI(url.trim()).host?.removeSurrounding("[", "]")
        } catch (_: URISyntaxException) {
            null
        }
        host != null && (host.endsWith(".local", ignoreCase = true) || resolved(host).any { it.isInTheHome() })
    }

    private fun resolved(host: String): List<InetAddress> = try {
        addressesOf(host)
    } catch (_: UnknownHostException) {
        emptyList()
    }

    private companion object {
        const val SCREEN_MILLIS = 2_000L

        /** Somebody who has put the remote down should not find the app still waiting an hour later. */
        const val ANSWER_MILLIS = 60_000L
    }
}

/** Whether an address in the home can be reached without asking anybody. */
fun Context.mayReachTheHome(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
    checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/** The ranges Android 17 counts as local, which are a little more than the three of a home router. */
private fun InetAddress.isInTheHome(): Boolean {
    val bytes = address
    val first = bytes[0].toInt() and BYTE
    val second = bytes[1].toInt() and BYTE
    val isOwn = if (this is Inet6Address) {
        first and UNIQUE_LOCAL_MASK == UNIQUE_LOCAL
    } else {
        // A carrier's own range, which home routers behind one also hand out.
        first == SHARED_FIRST && second in SHARED_SECOND
    }
    return isOwn || isSiteLocalAddress || isLinkLocalAddress
}

private const val BYTE = 0xFF
private const val UNIQUE_LOCAL = 0xFC
private const val UNIQUE_LOCAL_MASK = 0xFE
private const val SHARED_FIRST = 100
private val SHARED_SECOND = 64..127
