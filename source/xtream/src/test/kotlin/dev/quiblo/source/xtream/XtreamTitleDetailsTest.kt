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

import dev.quiblo.source.api.CredentialStore
import dev.quiblo.source.api.Credentials
import dev.quiblo.source.api.PanelBlockStore
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import dev.quiblo.source.api.VodDetailsResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * What a panel says about one title, asked the way the app asks it.
 *
 * In its own class rather than in `XtreamSourceTest`, for `XtreamCategoryFailureTest`'s reason.
 * Responses here are synthetic (AC-LEGAL-04).
 */
class XtreamTitleDetailsTest {

    private class FakeStore(private val value: Credentials?) : CredentialStore {
        override suspend fun credentials(sourceId: Long) = value
        override suspend fun put(sourceId: Long, credentials: Credentials) = Unit
        override suspend fun clear(sourceId: Long) = Unit
    }

    private class FakeBlockStore : PanelBlockStore {
        private var blockedUntil = 0L

        override suspend fun blockedUntil(): Long = blockedUntil

        override suspend fun setBlockedUntil(epochMillis: Long) {
            blockedUntil = epochMillis
        }
    }

    private fun sourceServing(bodies: Map<String?, String>) = createXtreamSource(
        HttpClient(
            MockEngine { request ->
                respond(
                    content = bodies[request.url.parameters["action"]] ?: "[]",
                    headers = headersOf("Content-Type", "application/json"),
                )
            },
        ),
        FakeStore(Credentials("user", "pass")),
        FakeBlockStore(),
    )

    private val request = SourceRequest(sourceId = 5L, location = "panel.example.invalid:8080")

    private val authOk = """{"user_info":{"username":"user","auth":1,"status":"Active","exp_date":"1900000000"}}"""

    /**
     * The id every film test in `XtreamSourceTest` passes in by hand.
     *
     * They all proved that details arrive for a film whose id is known. The catalogue never stored
     * it, so on a device the question was never asked.
     */
    @Test
    @DisplayName("BUG-072 — a film in the catalogue carries the id its details are asked for by")
    fun `a film can be asked about`() = runTest {
        val source = sourceServing(
            mapOf(
                null to authOk,
                "get_vod_streams" to """[{"stream_id":42,"name":"A Film"}]""",
                "get_vod_info" to """{"info":{"plot":"A plot."},"movie_data":{"name":"A Film"}}""",
            ),
        )

        val film = assertInstanceOf(SourceResult.Success::class.java, source.load(request)).channels.single()
        assertEquals("42", film.providerStreamId)

        val details = source.vodDetails(request, vodId = film.providerStreamId.orEmpty())
        assertEquals("A plot.", assertInstanceOf(VodDetailsResult.Success::class.java, details).details.overview)
    }
}
