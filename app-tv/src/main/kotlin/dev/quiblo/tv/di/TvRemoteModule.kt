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

package dev.quiblo.tv.di

import android.content.Context
import android.os.Build
import android.provider.Settings
import dev.quiblo.core.datastore.EncryptedRecord
import dev.quiblo.tv.remote.BluetoothRemoteRadio
import dev.quiblo.tv.remote.TvReceiver
import kotlinx.coroutines.MainScope
import org.koin.core.module.Module
import org.koin.dsl.module

/** Quiblo Remote's way in: the phone app that is this television's remote and keyboard (FEAT-052). */
val tvRemoteModule: Module = module {
    single {
        val context = get<Context>()
        val record = EncryptedRecord(context, "quiblo_remote")
        TvReceiver(
            radio = BluetoothRemoteRadio(context),
            name = context::televisionName,
            read = record::read,
            write = record::write,
            scope = MainScope(),
        )
    }
}

/** What its owner calls it, or else its model. */
private fun Context.televisionName(): String =
    Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL
