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

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.quiblo.source.api.FetchResult
import dev.quiblo.source.api.SourceError
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

/** A playlist picked from the device, which has to be readable again tomorrow (`BUG-085`). */
class LocalFileContentFetcherTest {

    private val picked: Uri = mockk()
    private val resolver: ContentResolver = mockk(relaxed = true)
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val fetcher = LocalFileContentFetcher(context, Dispatchers.Unconfined)

    @BeforeEach
    fun pick() {
        mockkStatic(Uri::class)
        every { Uri.parse(PICKED) } returns picked
        every { picked.scheme } returns ContentResolver.SCHEME_CONTENT
        every { resolver.openInputStream(picked) } answers { ByteArrayInputStream("#EXTM3U".toByteArray()) }
    }

    @AfterEach
    fun close() = unmockkStatic(Uri::class)

    /**
     * What the picker gives lasts until the app's process ends.
     *
     * The playlist was read once, and every refresh after that found it closed.
     */
    @Test
    fun `reading a picked file asks to go on reading it`() = runTest {
        assertEquals(FetchResult.Success("#EXTM3U"), read())

        verify { resolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    @Test
    fun `a file whose app grants nothing lasting is still read`() = runTest {
        every { resolver.takePersistableUriPermission(any(), any()) } throws SecurityException("not offered")

        assertEquals(FetchResult.Success("#EXTM3U"), read())
    }

    @Test
    fun `a file that is no longer readable is reported as that`() = runTest {
        every { resolver.openInputStream(picked) } throws SecurityException("revoked")

        assertEquals(FetchResult.Failure(SourceError.FileUnreadable), read())
    }

    private suspend fun read(): FetchResult<String> = fetcher.fetch(PICKED) { it.reader().readText() }

    private companion object {
        const val PICKED = "content://documents.example.invalid/playlist.m3u"
    }
}
