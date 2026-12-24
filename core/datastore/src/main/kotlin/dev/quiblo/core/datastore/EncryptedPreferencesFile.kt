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

// The suppression is file-level because the deprecation is reported on the imports as
// well as the uses. See [EncryptedCredentialStore] for why this library is still here.
@file:Suppress("DEPRECATION")

package dev.quiblo.core.datastore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * One encrypted file, and the way back from one that can no longer be read.
 *
 * Out of [EncryptedCredentialStore] so that [TmdbKeyStore] has it too. The two files are encrypted under
 * the same master key and are lost together, and only one of them had a way to go on (`BUG-087`).
 */
internal class EncryptedPreferencesFile(context: Context, private val name: String) {

    private val appContext = context.applicationContext

    @Volatile
    private var cached: SharedPreferences? = null

    /**
     * The store, opening it if this is the first call, and recovering once if it will not open.
     *
     * **Opening can fail, and it used to fail all the way out of here.** The master key lives in
     * the Android Keystore, and a keystore entry can be invalidated by things that have nothing
     * to do with this app: a device restored from backup onto different hardware, a lock screen
     * added or removed, a vendor upgrade that rotates the keystore. When that happens
     * `EncryptedSharedPreferences.create` throws, the exception came out of
     * [EncryptedCredentialStore.credentials], and the source failed in a way indistinguishable from
     * the provider rejecting the account — so the user was told their password was wrong when the
     * truth was that we could no longer read it.
     *
     * The recovery is to delete the file and start again. That does lose what was stored, but it was
     * already unreadable; what it buys is that the app asks for it instead of insisting the provider
     * is refusing. This is the deprecated library's failure mode, and the note on
     * [EncryptedCredentialStore] is why the library is still here — which makes having a way out of
     * it more important, not less, since no upstream fix is coming.
     *
     * @return the store, or null when even a fresh one cannot be opened.
     */
    @Suppress("TooGenericExceptionCaught")
    fun open(): SharedPreferences? {
        cached?.let { return it }

        return synchronized(this) {
            cached ?: run {
                val opened = try {
                    create()
                } catch (_: Exception) {
                    discard()
                    try {
                        create()
                    } catch (_: Exception) {
                        null
                    }
                }
                opened?.also { cached = it }
            }
        }
    }

    /**
     * What is stored under [key], or null when there is nothing or it cannot be decrypted.
     *
     * A file can open and still hold a value that does not: the library throws then, too.
     */
    @Suppress("SwallowedException")
    fun read(key: String): String? = try {
        open()?.getString(key, null)
    } catch (_: SecurityException) {
        null
    }

    private fun create(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            appContext,
            name,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /** Removes the unreadable file so the next open starts from nothing rather than from rubble. */
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private fun discard() {
        try {
            appContext.deleteSharedPreferences(name)
        } catch (_: Exception) {
            // Nothing further to try, and the caller's fallback is already "nothing stored".
        }
    }
}
