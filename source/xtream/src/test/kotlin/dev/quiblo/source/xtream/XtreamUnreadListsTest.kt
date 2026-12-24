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

package dev.quiblo.source.xtream

import dev.quiblo.core.model.MediaKind
import dev.quiblo.source.api.CredentialStore
import dev.quiblo.source.api.Credentials
import dev.quiblo.source.api.PanelBlockStore
import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * What a film or series list that did not arrive is taken to mean — `BUG-071`.
 *
 * It used to mean "this account has none", and a sync that believes that deletes every film there
 * is. These assert on what the load *says it did not read*, which is what the merge goes by.
 *
 * In its own class rather than in `XtreamSourceTest`, for `XtreamCategoryFailureTest`'s reason.
 * Responses here are synthetic (AC-LEGAL-04).
 */
class XtreamUnreadListsTest {

    private class FakeStore(private val value: Credentials?) : CredentialStore {
        override suspend fun credentials(sourceId: Long) = value
        override suspend fun put(sourceId: Long, credentials: Credentials) = Unit
        override suspend fun clear(sourceId: Long) = Unit
    }

    private class FakeBlockStore : PanelBlockStore {
        private var blockedUntil = 0L

        override suspend fun blockedUntil(panel: String): Long = blockedUntil

        override suspend fun setBlockedUntil(panel: String, epochMillis: Long) {
            blockedUntil = epochMillis
        }
    }

    /** A panel carrying [bodies], whose [action] answers with [status] and [body] instead. */
    private fun sourceStumblingOn(
        action: String,
        status: HttpStatusCode,
        body: String = "",
        bodies: Map<String?, String> = everything,
    ) = createXtreamSource(
        HttpClient(
            MockEngine { request ->
                val asked = request.url.parameters["action"]
                respond(
                    content = if (asked == action) body else bodies[asked] ?: "[]",
                    status = if (asked == action) status else HttpStatusCode.OK,
                    headers = headersOf("Content-Type", "application/json"),
                )
            },
        ),
        FakeStore(Credentials("user", "pass")),
        FakeBlockStore(),
    )

    private val request = SourceRequest(sourceId = 5L, location = "panel.example.invalid:8080")

    private val authOk = """{"user_info":{"username":"user","auth":1,"status":"Active","exp_date":"1900000000"}}"""

    private val everything = mapOf(
        null to authOk,
        "get_live_streams" to """[{"stream_id":101,"name":"Alpha"}]""",
        "get_vod_streams" to """[{"stream_id":7,"name":"A Movie"}]""",
        "get_series" to """[{"series_id":9,"name":"A Series"}]""",
    )

    @Test
    @DisplayName("BUG-071 — a film list that failed is unread, not empty")
    fun `a panel that stumbles over its films has not said it has none`() = runTest {
        val slow = sourceStumblingOn("get_vod_streams", HttpStatusCode.GatewayTimeout).load(request)
        val cutOff = sourceStumblingOn("get_vod_streams", HttpStatusCode.OK, """[{"stream_id":7,"na""").load(request)

        listOf(slow, cutOff).forEach { result ->
            val success = assertInstanceOf(SourceResult.Success::class.java, result)
            assertEquals(setOf(MediaKind.VOD), success.unread)
            assertEquals(setOf(MediaKind.LIVE, MediaKind.SERIES), success.channels.map { it.kind }.toSet())
        }
    }

    @Test
    fun `the same goes for series`() = runTest {
        val result = sourceStumblingOn("get_series", HttpStatusCode.BadGateway).load(request)

        assertEquals(setOf(MediaKind.SERIES), assertInstanceOf(SourceResult.Success::class.java, result).unread)
    }

    @Test
    fun `a panel that has no film list at all is an answer`() = runTest {
        val result = sourceStumblingOn("get_vod_streams", HttpStatusCode.NotFound).load(request)

        assertEquals(emptySet<MediaKind>(), assertInstanceOf(SourceResult.Success::class.java, result).unread)
    }

    @Test
    fun `an account of films alone that fails to send them reports the failure, not an empty account`() = runTest {
        val source = sourceStumblingOn(
            "get_vod_streams",
            HttpStatusCode.BadGateway,
            bodies = mapOf(null to authOk),
        )

        val failure = assertInstanceOf(SourceResult.Failure::class.java, source.load(request))
        assertEquals(SourceError.HttpStatus(502), failure.error)
    }
}
