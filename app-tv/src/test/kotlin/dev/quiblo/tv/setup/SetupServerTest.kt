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

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** FEAT-044: the server gives one page, takes one form, and is then gone. Over real sockets. */
class SetupServerTest {

    @Test
    fun `a phone is given the page, and its form ends the server`() = served { link, form ->
        val (address, key) = link.split("#")
        assertEquals("the page", get(address))
        assertEquals(200, post(address, seal(key, """{"url":"https://example.invalid"}""")))

        assertEquals("https://example.invalid", form.await().url)
        // Closed, not only finished with: nothing is left for anybody on the network to talk to.
        assertThrows(IOException::class.java) { get(address) }
    }

    @Test
    fun `a wrong key, half an account and nonsense are refused, and the page goes on working`() =
        served { link, form ->
            val (address, key) = link.split("#")

            assertEquals(403, post(address, seal(OTHER_KEY, """{"url":"https://example.invalid"}""")))
            assertEquals(403, post(address, """{"url":"https://example.invalid"}"""))
            assertEquals(422, post(address, seal(key, """{"url":"https://example.invalid","username":"a"}""")))
            assertEquals(400, post(address, "x".repeat(64 * 1024)))
            assertEquals(404, post(address + "elsewhere", seal(key, "{}")))
            assertTrue(form.isActive, "the server gave up on somebody else's mistake")

            assertEquals(200, post(address, seal(key, """{"tmdbKey":"k"}""")))
            assertEquals("k", form.await().tmdbKey)
        }

    /** A browser opens connections ahead of needing them, and one that says nothing must not hold up the rest. */
    @Test
    fun `a silent connection delays nobody`() = served { link, form ->
        val address = link.substringBefore('#')
        val port = URI(address).port
        Socket(InetAddress.getLoopbackAddress(), port).use {
            val started = System.nanoTime()
            assertEquals(200, post(address, seal(link.substringAfter('#'), """{"tmdbKey":"k"}""")))
            form.await()
            assertTrue(System.nanoTime() - started < 3_000_000_000L, "waited for a connection that said nothing")
        }
    }

    @Test
    fun `leaving the page closes the server`() = served { link, form ->
        form.cancelAndJoin()

        assertThrows(IOException::class.java) { get(link.substringBefore('#')) }
    }

    private fun served(test: suspend CoroutineScope.(link: String, form: Deferred<SetupForm>) -> Unit) = runBlocking {
        withTimeout(20_000) {
            val link = CompletableDeferred<String>()
            val server = SetupServer("the page".toByteArray(), SetupKey.random(), InetAddress.getLoopbackAddress())
            val form = async(Dispatchers.IO) { server.receive(link::complete) }
            test(link.await(), form)
            form.cancelAndJoin()
        }
    }

    private fun get(address: String): String = connection(address).inputStream.use { it.readBytes().decodeToString() }

    private fun post(address: String, body: String): Int = connection(address).run {
        requestMethod = "POST"
        doOutput = true
        // The server may refuse a body it has not finished reading, which is not an error of the phone's.
        runCatching { outputStream.use { it.write(body.toByteArray()) } }
        responseCode
    }

    private fun connection(address: String) = (URI(address).toURL().openConnection() as HttpURLConnection).apply {
        connectTimeout = 2_000
        readTimeout = 5_000
    }

    /** What the page's script does, with the JDK's own cipher. */
    private fun seal(key: String, text: String): String {
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("ChaCha20-Poly1305")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(Base64.getUrlDecoder().decode(key), "ChaCha20"),
            IvParameterSpec(nonce),
        )
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + cipher.doFinal(text.toByteArray()))
    }

    private companion object {
        val OTHER_KEY: String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32))
    }
}
