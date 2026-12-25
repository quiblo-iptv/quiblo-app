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

// The library under test is deprecated; [EncryptedCredentialStore] says why it is still here.
@file:Suppress("DEPRECATION")

package dev.quiblo.core.datastore

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException

/**
 * A Movie Database key this device can no longer decrypt (`BUG-087`).
 *
 * The key is read on the way into the app, so an exception here was the app closing on every start,
 * until its data was cleared.
 */
class TmdbKeyStoreTest {

    private val context: Context = mockk {
        every { applicationContext } returns this
        every { deleteSharedPreferences(any()) } returns true
    }
    private val editor: SharedPreferences.Editor = mockk {
        every { putString(any(), any()) } returns this
        every { apply() } just Runs
    }
    private val readable: SharedPreferences = mockk {
        every { getString(any(), any()) } returns "a-key"
        every { edit() } returns editor
    }
    private val store = TmdbKeyStore(context, Dispatchers.Unconfined)

    @BeforeEach
    fun keystore() {
        mockkConstructor(MasterKey.Builder::class)
        every { anyConstructed<MasterKey.Builder>().setKeyScheme(any()) } answers { self as MasterKey.Builder }
        every { anyConstructed<MasterKey.Builder>().build() } returns mockk()
        mockkStatic(EncryptedSharedPreferences::class)
    }

    @AfterEach
    fun close() = unmockkAll()

    @Test
    fun `a stored key is read`() = runTest {
        opening { readable }

        store.load()

        assertEquals("a-key", store.apiKey.value)
        verify(exactly = 0) { context.deleteSharedPreferences(any()) }
    }

    @Test
    fun `a file that will not open is replaced, and a new key can be stored`() = runTest {
        val empty: SharedPreferences = mockk {
            every { getString(any(), any()) } returns null
            every { edit() } returns editor
        }
        var attempts = 0
        opening { if (attempts++ == 0) throw GeneralSecurityException("key lost") else empty }

        store.load()
        assertNull(store.apiKey.value)
        verify { context.deleteSharedPreferences("quiblo_tmdb") }

        store.set("another-key")
        assertEquals("another-key", store.apiKey.value)
        verify { editor.putString(any(), "another-key") }
    }

    @Test
    fun `a keystore that gives nothing is a feature that is off`() = runTest {
        opening { throw GeneralSecurityException("no keystore") }

        store.load()

        assertNull(store.apiKey.value)
    }

    @Test
    fun `a value that will not decrypt is no key`() = runTest {
        every { readable.getString(any(), any()) } throws SecurityException("Could not decrypt value.")
        opening { readable }

        store.load()

        assertNull(store.apiKey.value)
    }

    private fun opening(answer: () -> SharedPreferences) {
        every {
            EncryptedSharedPreferences.create(any<Context>(), any(), any<MasterKey>(), any(), any())
        } answers { answer() }
    }
}
