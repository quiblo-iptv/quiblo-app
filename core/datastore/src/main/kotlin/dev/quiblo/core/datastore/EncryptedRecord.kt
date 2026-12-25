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

package dev.quiblo.core.datastore

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One text in an encrypted file of its own, for whoever has a secret and its own way of writing it down: the keys of
 * the phones that may be the remote, and in Quiblo Remote the keys of the televisions.
 *
 * One that can no longer be decrypted is no text (`BUG-087`).
 */
class EncryptedRecord(
    context: Context,
    name: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val file = EncryptedPreferencesFile(context, name)

    suspend fun read(): String? = withContext(ioDispatcher) { file.read(KEY) }

    suspend fun write(text: String) {
        withContext(ioDispatcher) { file.open()?.edit()?.putString(KEY, text)?.apply() }
    }

    private companion object {
        const val KEY = "record"
    }
}
