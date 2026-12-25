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

package dev.quiblo.tv.setup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** FEAT-044: what the phone sealed is what the television opens, and nothing else is. */
class SetupKeyTest {

    /**
     * Sealed by the page's own script, run in Node with a fixed key and nonce, on 2026-12-24.
     *
     * The page writes the cipher out by hand, so the two halves are only known to agree by being shown to.
     */
    @Test
    fun `a form sealed by the page is opened`() {
        val form = KEY.open(SEALED_BY_THE_PAGE)?.let(SetupForm::parse)

        assertEquals("https://example.invalid", form?.url)
        assertEquals("someone", form?.username)
        assertEquals("كلمة سر", form?.password)
        assertTrue(form?.isComplete == true)
    }

    @Test
    fun `anything else is not`() {
        assertNull(SetupKey.random().open(SEALED_BY_THE_PAGE), "another key opened it")
        assertNull(KEY.open(SEALED_BY_THE_PAGE.replaceRange(40, 41, "0")), "a changed form was accepted")
        assertNull(KEY.open(""))
        assertNull(KEY.open("not base64 at all!"))
    }

    @Test
    fun `an address is a playlist, and an account needs both halves`() {
        assertTrue(SetupForm(url = ADDRESS).isComplete)
        assertTrue(SetupForm(url = ADDRESS, username = "a", password = "b").isComplete)
        assertTrue(SetupForm(tmdbKey = "k").isComplete, "a key by itself is enough")
        assertFalse(SetupForm(url = ADDRESS, username = "a").isComplete)
        assertFalse(SetupForm(username = "a", password = "b", tmdbKey = "k").isComplete)
        assertFalse(SetupForm().isComplete)
    }

    @Test
    fun `a form never prints what is in it`() {
        val text = SetupForm(url = ADDRESS, username = "someone", password = "secret", tmdbKey = "k").toString()

        assertFalse("secret" in text || "someone" in text || ADDRESS in text, text)
    }

    private companion object {
        const val ADDRESS = "https://example.invalid"
        val KEY = SetupKey(ByteArray(32) { it.toByte() })
        const val SEALED_BY_THE_PAGE =
            "ZGVmZ2hpamtsbW5vTzPVq_XAVGjZ_Dldh_u0sUrk-kDrIJiX6RCTyptfvJ-vl9uO2VsmGvvN5s-d0I26qrrieD1RFJox" +
                "0o75atNz3TA8VBfswg8aj2RWmQ1cyku4l0C8h6WG9BCpUcgZlGt18y1njcJTRmFEcFz0k42o0YK-lYm6KO4a"
    }
}
