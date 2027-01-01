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

package dev.quiblo.tv

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dev.quiblo.core.data.AppStartup
import dev.quiblo.feature.sync.SyncScheduler
import dev.quiblo.tv.di.tvModules
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import org.koin.mp.KoinPlatform.getKoin

/**
 * Starts Koin and nothing else.
 *
 * The same posture as the phone application: no analytics, no crash reporter, no update
 * check. Anything added here that opens a socket is a design regression
 * (docs/FREEZE.md §4.5, AC-NFR-03).
 */
class QuibloTvApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    /**
     * WorkManager's configuration, resolved from the graph.
     *
     * Read on demand rather than by `androidx.startup`, which runs from a ContentProvider before
     * `onCreate` — before Koin exists. The manifest removes that initializer for exactly this
     * reason, so the first `WorkManager.getInstance` is what initialises it, from inside
     * [beginSession].
     */
    override val workManagerConfiguration: Configuration
        get() = getKoin().get()

    override fun newImageLoader(context: Context): ImageLoader {
        val imageClient = getKoin().get<OkHttpClient>()
            .newBuilder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = IMAGE_MAX_REQUESTS
                    maxRequestsPerHost = IMAGE_MAX_PER_HOST
                },
            )
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageClient })) }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, IMAGE_MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve(IMAGE_CACHE_DIR))
                    .maxSizeBytes(IMAGE_DISK_CACHE_BYTES)
                    .build()
            }
            .crossfade(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.ERROR else Level.NONE)
            androidContext(this@QuibloTvApplication)
            modules(tvModules)
        }

        beginSession()
    }

    /**
     * Clears last time's session before anything is drawn: no leftover guest, and nobody
     * chosen.
     *
     * A guest session is promised not to outlive itself, and the only moment that promise can
     * be kept for certain is startup: a process the system killed never got to tidy up, and a
     * television is switched off at the wall rather than exited. Deleting the row takes its
     * favourites and resume points with it by foreign key.
     *
     * Clearing the chosen id is the other half, and it is #016: a television is the device a
     * household shares, so it has to ask who is watching every time it opens rather than once
     * when it was installed.
     */
    private fun beginSession() {
        // Registered on every launch and kept on every launch. `ExistingPeriodicWorkPolicy.KEEP`
        // is what makes that safe: `UPDATE` would restart the interval each time the app opened,
        // so a household that opens Quiblo every evening would never reach four days and the sync
        // would silently never run — for exactly the viewers who use the app most.
        getKoin().get<SyncScheduler>().schedule()
        getKoin().get<AppStartup>().start()
    }

    private companion object {
        const val IMAGE_MAX_REQUESTS = 64
        const val IMAGE_MAX_PER_HOST = 12
        const val IMAGE_MEMORY_CACHE_PERCENT = 0.25
        const val IMAGE_DISK_CACHE_BYTES = 150L * 1024L * 1024L
        const val IMAGE_CACHE_DIR = "image_cache"
    }
}
