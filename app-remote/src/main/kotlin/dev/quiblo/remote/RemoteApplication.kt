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

package dev.quiblo.remote

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import dev.quiblo.core.datastore.EncryptedRecord
import dev.quiblo.feature.remote.di.remoteModule
import dev.quiblo.remote.link.AndroidHomeNetwork
import dev.quiblo.remote.link.BluetoothQuibloRadio
import dev.quiblo.remote.link.HomeQuibloRadio
import dev.quiblo.remote.link.RemoteLink
import dev.quiblo.remote.link.Way
import dev.quiblo.remote.link.mayUseHomeNetwork
import kotlinx.coroutines.MainScope
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module

/** Quiblo Remote: a phone as the remote and the keyboard of a Quiblo in the same home, and it calls nothing else. */
class RemoteApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@RemoteApplication)
            modules(remoteModule, linkModule)
        }
    }
}

internal val linkModule: Module = module {
    single {
        val context = get<Context>()
        val record = EncryptedRecord(context, "quiblo_televisions")
        val scope = MainScope()
        RemoteLink(
            radios = mapOf(
                Way.BLUETOOTH to BluetoothQuibloRadio(context),
                Way.HOME_NETWORK to HomeQuibloRadio(AndroidHomeNetwork(context), context::mayUseHomeNetwork, scope),
            ),
            phoneName = context::phoneName,
            read = record::read,
            write = record::write,
            scope = scope,
            now = SystemClock::elapsedRealtime,
        )
    }
}

/** What its owner calls it, or else its model. It is on the television's screen when it asks. */
private fun Context.phoneName(): String =
    Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL
