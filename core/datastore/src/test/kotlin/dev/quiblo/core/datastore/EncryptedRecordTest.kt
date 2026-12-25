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

/** Where the keys of Quiblo Remote are kept, on both ends (FEAT-052). */
class EncryptedRecordTest {

    private val context: Context = mockk {
        every { applicationContext } returns this
        every { deleteSharedPreferences(any()) } returns true
    }
    private var kept: String? = null
    private val editor: SharedPreferences.Editor = mockk {
        every { putString(any(), any()) } answers {
            kept = secondArg()
            this@mockk
        }
        every { apply() } just Runs
    }
    private val file: SharedPreferences = mockk {
        every { getString(any(), any()) } answers { kept }
        every { edit() } returns editor
    }
    private val record = EncryptedRecord(context, "a_record", Dispatchers.Unconfined)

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
    fun `what was written is read, from a file of its own`() = runTest {
        opening { file }
        assertNull(record.read())

        record.write("keys")

        assertEquals("keys", record.read())
        verify {
            EncryptedSharedPreferences.create(any<Context>(), "a_record", any<MasterKey>(), any(), any())
        }
    }

    @Test
    fun `one that cannot be decrypted is no text, and can be written again`() = runTest {
        var attempts = 0
        opening { if (attempts++ == 0) throw GeneralSecurityException("key lost") else file }

        assertNull(record.read())
        record.write("new keys")

        assertEquals("new keys", record.read())
    }

    @Test
    fun `a keystore that gives nothing loses the text and nothing else`() = runTest {
        opening { throw GeneralSecurityException("no keystore") }

        record.write("keys")

        assertNull(record.read())
    }

    private fun opening(answer: () -> SharedPreferences) {
        every {
            EncryptedSharedPreferences.create(any<Context>(), any(), any<MasterKey>(), any(), any())
        } answers { answer() }
    }
}
