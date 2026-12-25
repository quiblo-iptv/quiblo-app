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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * The smallest web server that can hand a phone one page and take one form back (`FREEZE.md` Amendment 14).
 *
 * It exists while a QR code is on the screen, answers on the home network only, and is gone the moment a form
 * has arrived or the viewer has left the page. Nothing is written down by it and nothing starts it again but
 * somebody asking for the code.
 *
 * Written here rather than taken from a library: it knows two requests, and every line of a general server
 * that this app would never use is a line somebody on the network could.
 */
internal class SetupServer(
    private val page: ByteArray,
    private val key: SetupKey,
    private val address: InetAddress,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Listens until one complete form has been received, and gives it back with the server closed.
     *
     * @param onListening told the link the QR code should carry, once there is something behind it.
     */
    suspend fun receive(onListening: (link: String) -> Unit): SetupForm = withContext(dispatcher) {
        val received = CompletableDeferred<SetupForm>()
        val open = ConcurrentHashMap.newKeySet<Socket>()
        try {
            ServerSocket(0, BACKLOG, address).use { server ->
                // Waiting is done in short pieces, because a blocked `accept` does not hear that nobody is
                // looking at the code any more.
                server.soTimeout = ACCEPT_MILLIS
                onListening("http://${address.hostAddress}:${server.localPort}/#${key.asText()}")
                while (!received.isCompleted) {
                    ensureActive()
                    server.acceptOrNull()?.let { socket -> serve(socket, open, received) }
                }
            }
        } finally {
            // A browser opens connections it may never use, and each would be waited for.
            open.forEach { it.closeQuietly() }
        }
        received.await()
    }

    private fun CoroutineScope.serve(
        socket: Socket,
        open: MutableSet<Socket>,
        received: CompletableDeferred<SetupForm>,
    ) {
        if (open.size >= MAX_CONNECTIONS) {
            socket.closeQuietly()
            return
        }
        open += socket
        launch {
            try {
                socket.soTimeout = READ_MILLIS
                // Completed after the answer is written, so the phone is told before the server goes.
                answer(socket.getInputStream(), socket.getOutputStream())?.let(received::complete)
            } catch (_: IOException) {
                // The phone went away, or the server did. Either way there is nobody to tell.
            } finally {
                open -= socket
                socket.closeQuietly()
            }
        }
    }

    private fun answer(input: InputStream, output: OutputStream): SetupForm? {
        val request = SetupRequest.read(BufferedInputStream(input)) ?: return null.also { output.send(BAD_REQUEST) }
        val form = if (request.method == "POST") key.open(request.body)?.let(SetupForm::parse) else null
        when {
            request.path != "/" -> output.send(NOT_FOUND)
            request.method == "GET" -> output.send(OK, page)
            request.method != "POST" -> output.send(NOT_FOUND)
            form == null -> output.send(FORBIDDEN)
            !form.isComplete -> output.send(INCOMPLETE)
            else -> {
                output.send(OK)
                return form
            }
        }
        return null
    }

    private fun OutputStream.send(status: String, body: ByteArray = ByteArray(0)) {
        write("HTTP/1.1 $status\r\n$HEADERS\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray())
        write(body)
        flush()
    }

    private companion object {
        const val BACKLOG = 8
        const val MAX_CONNECTIONS = 16
        const val ACCEPT_MILLIS = 250
        const val READ_MILLIS = 5_000

        const val OK = "200 OK"
        const val BAD_REQUEST = "400 Bad Request"
        const val FORBIDDEN = "403 Forbidden"
        const val NOT_FOUND = "404 Not Found"
        const val INCOMPLETE = "422 Unprocessable Content"

        /** The page may talk to this server and to nothing else, and nothing keeps a copy of it. */
        val HEADERS = listOf(
            "Content-Type: text/html; charset=utf-8",
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; " +
                "connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'",
            "Cache-Control: no-store",
            "Referrer-Policy: no-referrer",
            "X-Content-Type-Options: nosniff",
            "Connection: close",
        ).joinToString("\r\n")
    }
}

private fun ServerSocket.acceptOrNull(): Socket? = try {
    accept()
} catch (_: SocketTimeoutException) {
    null
}

private fun Socket.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
        // It is closed as far as this app is concerned.
    }
}
