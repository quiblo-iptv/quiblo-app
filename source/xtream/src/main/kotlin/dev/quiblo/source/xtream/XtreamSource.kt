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

import dev.quiblo.core.common.SubtitleFormat
import dev.quiblo.core.common.languageCodeOf
import dev.quiblo.core.common.subtitleFormatOfName
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.Episode
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Programme
import dev.quiblo.core.model.Season
import dev.quiblo.core.model.SeriesDetails
import dev.quiblo.core.model.SourceKind
import dev.quiblo.core.model.SubtitleFile
import dev.quiblo.core.model.SubtitleOrigin
import dev.quiblo.core.model.VodDetails
import dev.quiblo.core.model.releaseYearIn
import dev.quiblo.source.api.AccountHealth
import dev.quiblo.source.api.CredentialStore
import dev.quiblo.source.api.Credentials
import dev.quiblo.source.api.GuideResult
import dev.quiblo.source.api.GuideSource
import dev.quiblo.source.api.MediaSource
import dev.quiblo.source.api.PanelBlockStore
import dev.quiblo.source.api.SeriesDetailsResult
import dev.quiblo.source.api.SeriesSource
import dev.quiblo.source.api.SourceError
import dev.quiblo.source.api.SourceReport
import dev.quiblo.source.api.SourceRequest
import dev.quiblo.source.api.SourceResult
import dev.quiblo.source.api.VodDetailsResult
import dev.quiblo.source.api.VodSource
import dev.quiblo.source.xtream.dto.AuthResponse
import dev.quiblo.source.xtream.dto.CategoryDto
import dev.quiblo.source.xtream.dto.EpgListingDto
import dev.quiblo.source.xtream.dto.SeriesInfoResponse
import dev.quiblo.source.xtream.dto.XtreamSubtitle
import io.ktor.client.HttpClient
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds an Xtream [MediaSource].
 *
 * The HTTP plumbing stays internal to this module so consumers depend on the
 * `MediaSource` contract and nothing else.
 */
fun createXtreamSource(
    httpClient: HttpClient,
    credentialStore: CredentialStore,
    blockStore: PanelBlockStore,
): XtreamSource = XtreamSource(XtreamClient(httpClient), credentialStore, blockStore)

/**
 * The Xtream Codes implementation of [MediaSource].
 *
 * Adding this required no change to any `:feature:*` module — the whole point of the
 * abstraction in docs/FREEZE.md §4.2.
 */
class XtreamSource internal constructor(
    private val client: XtreamClient,
    private val credentialStore: CredentialStore,
    private val blockStore: PanelBlockStore,
    private val now: () -> Long = System::currentTimeMillis,
) : MediaSource, GuideSource, SeriesSource, VodSource {

    override val kind: SourceKind = SourceKind.XTREAM

    override val checksAccount: Boolean = true

    /**
     * When the panel last refused us, plus a cooling-off period.
     *
     * A panel that has tripped its anti-flood rule answers everything with a block, and
     * every further request while blocked is another strike — so continuing to ask is how
     * a short block becomes a long one. This gate lives here, on the one class that talks
     * to the panel, so it covers the catalogue refresh, the guide, series details and film
     * details alike. It used to exist only around the guide, which left the other three
     * free to keep knocking.
     *
     * **One for each panel, by its base URL** (`BUG-078`). This class serves every Xtream source, and
     * with a single deadline between them one provider's refusal stopped all the others — including
     * the one a viewer had just added to get away from it. Two accounts on one panel do share it: a
     * panel refuses an address, not an account.
     */
    private val blockedUntilEpochMillis = ConcurrentHashMap<String, Long>()

    private suspend fun isBlocked(panel: String): Boolean {
        // Read once per process. A user told their provider is refusing them will force-stop the
        // app and open it again, and an in-memory-only backoff is cleared by exactly that — which
        // turns the most likely reaction to a block into the thing that extends it.
        val until = blockedUntilEpochMillis[panel]
            ?: blockStore.blockedUntil(panel).also { blockedUntilEpochMillis[panel] = it }
        return now() < until
    }

    /** Records a block so the other call paths stop too, and passes the error through. */
    private suspend fun <T> noteBlocked(panel: String, error: SourceError, failure: (SourceError) -> T): T {
        if (error == SourceError.ProviderBlocked) {
            beginBackoff(panel)
        }
        return failure(error)
    }

    private suspend fun beginBackoff(panel: String) {
        val until = now() + BLOCK_BACKOFF_MILLIS
        blockedUntilEpochMillis[panel] = until
        blockStore.setBlockedUntil(panel, until)
    }

    override suspend fun load(request: SourceRequest): SourceResult {
        val base = XtreamUrl.normalize(request.location)
            ?: return SourceResult.Failure(SourceError.UnreachableHost)
        if (isBlocked(base)) return SourceResult.Failure(SourceError.ProviderBlocked)

        val credentials = credentialStore.credentials(request.sourceId)
            ?: return SourceResult.Failure(SourceError.Unauthorized)

        return when (val auth = client.authenticate(base, credentials)) {
            is ApiResult.Err -> noteBlocked(base, auth.error, SourceResult::Failure)
            is ApiResult.Ok -> authorised(auth.value)?.let { SourceResult.Failure(it) }
                ?: collect(
                    Context(
                        base = base,
                        credentials = credentials,
                        sourceId = request.sourceId,
                        allowedLiveFormats = auth.value.userInfo?.allowedOutputFormats?.toSet(),
                    ),
                )
        }
    }

    /** @return the reason to reject this account, or null when it is usable. */
    private fun authorised(auth: AuthResponse): SourceError? {
        val user = auth.userInfo ?: return SourceError.Unauthorized
        return when {
            user.auth == false -> SourceError.Unauthorized
            user.isBanned -> SourceError.AccountDisabled
            user.isExpiredAt(now()) -> SourceError.SubscriptionExpired
            else -> null
        }
    }

    /**
     * One `player_api.php` authentication call, read as evidence about the account (`FEAT-035`).
     *
     * It costs no stream slot — the panel counts streams, not API calls — and it goes through
     * the same rate limiter and block gate as every other request, so a failing channel being
     * retried by hand cannot turn into a flood. Bounded at [ACCOUNT_CHECK_TIMEOUT_MILLIS]: a
     * diagnosis that arrives after the viewer has given up is not one.
     *
     * Null where there is nothing to go on — no stored credentials, an answer that is not an
     * answer — because a null becomes "undetermined", and a wrong guess sends a viewer to argue
     * with the wrong party.
     */
    /**
     * The URL for a stored [locator], with this account's credentials in it (`BUG-041`).
     *
     * Built here, at the moment of playing, from the encrypted store — so the password is never in
     * the database, and a password changed at the provider is the one used the next time anything
     * plays. Makes no request. A locator that is not this module's is returned unchanged, which is
     * what a stream URL that was never a locator needs.
     */
    override suspend fun playbackUrl(request: SourceRequest, locator: String): String {
        val base = XtreamUrl.normalize(request.location) ?: return locator
        val credentials = credentialStore.credentials(request.sourceId) ?: return locator
        return XtreamUrl.resolve(
            base = base,
            username = credentials.username,
            password = credentials.password,
            locator = locator,
            liveExtension = XtreamUrl.liveExtension(request.liveFormat, request.allowedLiveFormats),
        ) ?: locator
    }

    override suspend fun accountHealth(request: SourceRequest): AccountHealth? {
        val base = XtreamUrl.normalize(request.location) ?: return null
        if (isBlocked(base)) return AccountHealth.Blocked
        val credentials = credentialStore.credentials(request.sourceId) ?: return null

        val auth = withTimeoutOrNull(ACCOUNT_CHECK_TIMEOUT_MILLIS) { client.authenticate(base, credentials) }
            ?: return AccountHealth.Unreachable

        return when (auth) {
            is ApiResult.Err -> healthOf(base, auth.error)
            is ApiResult.Ok -> healthOf(auth.value)
        }
    }

    private suspend fun healthOf(panel: String, error: SourceError): AccountHealth? = when (error) {
        SourceError.ProviderBlocked -> {
            beginBackoff(panel)
            AccountHealth.Blocked
        }
        SourceError.Unauthorized -> AccountHealth.CredentialsRejected
        SourceError.Timeout, SourceError.UnreachableHost -> AccountHealth.Unreachable
        SourceError.NotFound -> AccountHealth.ServerError(HTTP_NOT_FOUND)
        is SourceError.HttpStatus -> AccountHealth.ServerError(error.code)
        else -> null
    }

    private fun healthOf(auth: AuthResponse): AccountHealth {
        val user = auth.userInfo ?: return AccountHealth.CredentialsRejected
        return when {
            user.auth == false -> AccountHealth.CredentialsRejected
            user.isBanned -> AccountHealth.Disabled
            user.isExpiredAt(now()) -> AccountHealth.Expired(user.expiresAtEpochMillis)
            else -> AccountHealth.Ok(
                expiresAtEpochMillis = user.expiresAtEpochMillis,
                activeConnections = user.activeConnections,
                maxConnections = user.maxConnections,
            )
        }
    }

    /**
     * One content type's contribution: what was usable, and how much was not.
     *
     * [unread] is why there is nothing here when that is not the provider's answer but the want of
     * one. An empty batch without it means the account carries none of this kind.
     */
    private data class Batch(val channels: List<Channel>, val skipped: Int, val unread: SourceError? = null)

    /**
     * One content type's contribution, or the reason there is not one.
     *
     * The reason is carried rather than reduced to a boolean because it becomes the load's own
     * failure, and "the panel timed out on the categories" and "the panel is refusing us" are
     * two different things to tell a viewer.
     */
    private sealed interface BatchOutcome {
        data class Loaded(val batch: Batch) : BatchOutcome
        data class Refused(val error: SourceError) : BatchOutcome
    }

    private suspend fun collect(ctx: Context): SourceResult {
        val base = ctx.base
        val credentials = ctx.credentials
        return when (val result = client.liveStreams(base, credentials)) {
            // Live is the point of the account. If it fails, the load failed.
            is ApiResult.Err -> noteBlocked(base, result.error, SourceResult::Failure)
            is ApiResult.Ok ->
                when (val grouping = grouping(base, result.value, client.liveCategories(base, credentials))) {
                    is ApiResult.Err -> SourceResult.Failure(grouping.error)
                    is ApiResult.Ok -> withOptionalCatalogues(
                        ctx = ctx,
                        live = mapLive(result.value, ctx, grouping.value),
                    )
                }
        }
    }

    /**
     * Adds films and series to the live catalogue, if the panel is still talking to us.
     *
     * VOD and series are optional: plenty of accounts carry neither, and a panel that 404s
     * on them is perfectly usable for live TV. One that fails to answer about them is usable too,
     * but it has not said there are none — see [optionalBatch]. A *block* is not an optional-content
     * failure, though, and used to be swallowed as one — so a refresh against an
     * already-blocked panel carried on and spent four more requests on it, each one
     * another strike against an account that was being refused precisely for asking too
     * often. Each step now stops the moment the panel says no.
     */
    private suspend fun withOptionalCatalogues(ctx: Context, live: Batch): SourceResult =
        // Nested rather than flattened with early returns: series is only asked for when films
        // answered, which is the "stop the moment the panel says no" rule this function is for.
        when (val vod = vodBatch(ctx)) {
            is BatchOutcome.Refused -> SourceResult.Failure(vod.error)
            is BatchOutcome.Loaded -> when (val series = seriesBatch(ctx)) {
                is BatchOutcome.Refused -> SourceResult.Failure(series.error)
                is BatchOutcome.Loaded -> assemble(live, vod.batch, series.batch, ctx.allowedLiveFormats)
            }
        }

    private suspend fun vodBatch(ctx: Context): BatchOutcome =
        if (isBlocked(ctx.base)) {
            BatchOutcome.Refused(SourceError.ProviderBlocked)
        } else {
            optionalBatch(ctx.base, client.vodStreams(ctx.base, ctx.credentials)) { streams ->
                categorised(ctx.base, streams, client.vodCategories(ctx.base, ctx.credentials)) { grouping ->
                    mapVod(streams, ctx, grouping)
                }
            }
        }

    private suspend fun seriesBatch(ctx: Context): BatchOutcome =
        if (isBlocked(ctx.base)) {
            BatchOutcome.Refused(SourceError.ProviderBlocked)
        } else {
            optionalBatch(ctx.base, client.series(ctx.base, ctx.credentials)) { entries ->
                categorised(ctx.base, entries, client.seriesCategories(ctx.base, ctx.credentials)) { grouping ->
                    mapSeries(entries, ctx, grouping)
                }
            }
        }

    /**
     * A mapped batch, an empty one, or a refusal.
     *
     * A refusal means the panel would not answer — either it is blocking us, or it would not
     * hand over the grouping for a list it had just handed over. Anything else about films and
     * series is optional: plenty of accounts carry neither, and a panel that 404s on them is
     * perfectly usable for live TV.
     *
     * **Only that 404 means "none" (`BUG-071`).** A timeout, a 502 or a list cut off half way used
     * to come back as the same empty batch, and since a load replaces what is stored, a panel that
     * was slow for one minute took every film off the device. They are marked unread instead: live
     * is still brought up to date, and the films already here stay.
     */
    private suspend fun <T> optionalBatch(
        panel: String,
        result: ApiResult<List<T>>,
        map: suspend (List<T>) -> BatchOutcome,
    ): BatchOutcome = when (result) {
        is ApiResult.Ok -> map(result.value)
        is ApiResult.Err -> when (result.error) {
            SourceError.ProviderBlocked -> {
                beginBackoff(panel)
                BatchOutcome.Refused(SourceError.ProviderBlocked)
            }
            SourceError.NotFound -> BatchOutcome.Loaded(Batch(emptyList(), 0))
            else -> BatchOutcome.Loaded(Batch(emptyList(), 0, unread = result.error))
        }
    }

    /** [map] applied to the grouping [streams] belong in, or the refusal that denied it. */
    private suspend fun <T> categorised(
        panel: String,
        streams: List<T>,
        result: ApiResult<List<CategoryDto>>,
        map: (List<CategoryDto>) -> Batch,
    ): BatchOutcome = when (val grouping = grouping(panel, streams, result)) {
        is ApiResult.Err -> BatchOutcome.Refused(grouping.error)
        is ApiResult.Ok -> BatchOutcome.Loaded(map(grouping.value))
    }

    private fun assemble(live: Batch, vod: Batch, series: Batch, allowedLiveFormats: Set<String>?): SourceResult {
        val channels = live.channels + vod.channels + series.channels
        val skipped = live.skipped + vod.skipped + series.skipped

        return if (channels.isEmpty()) {
            // An account whose only content did not arrive is not an empty account.
            SourceResult.Failure(vod.unread ?: series.unread ?: SourceError.EmptyPlaylist)
        } else {
            SourceResult.Success(
                channels = channels,
                report = SourceReport(parsedEntries = channels.size, skippedEntries = skipped),
                allowedLiveFormats = allowedLiveFormats,
                unread = buildSet {
                    if (vod.unread != null) add(MediaKind.VOD)
                    if (series.unread != null) add(MediaKind.SERIES)
                },
            )
        }
    }

    private data class Context(
        val base: String,
        val credentials: Credentials,
        val sourceId: Long,
        val allowedLiveFormats: Set<String>? = null,
    )

    private fun mapLive(
        streams: List<dev.quiblo.source.xtream.dto.LiveStreamDto>,
        ctx: Context,
        categories: List<CategoryDto>,
    ): Batch {
        val channels = mutableListOf<Channel>()
        var skipped = 0
        streams.forEach { dto ->
            val id = dto.streamId
            val name = dto.name
            if (id.isNullOrBlank() || name.isNullOrBlank()) {
                skipped++
            } else {
                channels += Channel(
                    id = 0L,
                    sourceId = ctx.sourceId,
                    name = name,
                    // A locator, not a URL: the credentials are added when it is played (`BUG-041`).
                    streamUrl = XtreamUrl.liveLocator(id),
                    kind = MediaKind.LIVE,
                    // The EPG key, which ties a channel to its guide and lets a favourite
                    // survive a refresh (AC-FAV-03, AC-EPG-01).
                    tvgId = dto.epgChannelId?.takeIf { it.isNotBlank() } ?: "xtream-live-$id",
                    logoUrl = dto.streamIcon,
                    groupTitle = categories.titleFor(dto.categoryId),
                    categoryIndex = categories.indexFor(dto.categoryId),
                    providerStreamId = id,
                )
            }
        }
        return Batch(channels, skipped)
    }

    private fun mapVod(
        streams: List<dev.quiblo.source.xtream.dto.VodStreamDto>,
        ctx: Context,
        categories: List<CategoryDto>,
    ): Batch {
        val channels = mutableListOf<Channel>()
        var skipped = 0
        streams.forEach { dto ->
            val id = dto.streamId
            val name = dto.name
            if (id.isNullOrBlank() || name.isNullOrBlank()) {
                skipped++
            } else {
                channels += Channel(
                    id = 0L,
                    sourceId = ctx.sourceId,
                    name = name,
                    streamUrl = XtreamUrl.vodLocator(id, dto.containerExtension.orEmpty()),
                    kind = MediaKind.VOD,
                    tvgId = "xtream-vod-$id",
                    logoUrl = dto.streamIcon,
                    groupTitle = categories.titleFor(dto.categoryId),
                    categoryIndex = categories.indexFor(dto.categoryId),
                    // What the film's details and subtitles are asked for by (`BUG-072`).
                    providerStreamId = id,
                    addedAtEpochMillis = dto.addedEpochSeconds?.toEpochMillis(),
                )
            }
        }
        return Batch(channels, skipped)
    }

    private fun mapSeries(
        entries: List<dev.quiblo.source.xtream.dto.SeriesDto>,
        ctx: Context,
        categories: List<CategoryDto>,
    ): Batch {
        val channels = mutableListOf<Channel>()
        var skipped = 0
        entries.forEach { dto ->
            val id = dto.effectiveId
            val name = dto.effectiveName
            if (id.isNullOrBlank() || name.isNullOrBlank()) {
                skipped++
            } else {
                channels += Channel(
                    id = 0L,
                    sourceId = ctx.sourceId,
                    name = name,
                    // A series is a container, not a stream. Episode URLs are resolved on
                    // demand, so it carries no playable URL of its own.
                    streamUrl = "",
                    kind = MediaKind.SERIES,
                    tvgId = "xtream-series-$id",
                    logoUrl = dto.effectiveCover,
                    groupTitle = categories.titleFor(dto.categoryId),
                    categoryIndex = categories.indexFor(dto.categoryId),
                    providerStreamId = id,
                    addedAtEpochMillis = dto.effectiveAddedEpochSeconds?.toEpochMillis(),
                )
            }
        }
        return Batch(channels, skipped)
    }

    /**
     * Fetches now/next for one channel.
     *
     * Panels base64-encode programme titles and descriptions, though not always, so the
     * decode is attempted and falls back to the raw text rather than showing mojibake.
     *
     * Only `start_timestamp`/`stop_timestamp` are used. Panels also send pre-formatted
     * local strings, which carry no offset and cannot be converted safely — storing UTC
     * and formatting at render time is what makes AC-EPG-03 hold.
     */
    override suspend fun guideFor(
        request: SourceRequest,
        channelKey: String,
        providerStreamId: String,
    ): GuideResult {
        val base = XtreamUrl.normalize(request.location)
            ?: return GuideResult.Failure(SourceError.UnreachableHost)
        if (isBlocked(base)) return GuideResult.Failure(SourceError.ProviderBlocked)
        val credentials = credentialStore.credentials(request.sourceId)
            ?: return GuideResult.Failure(SourceError.Unauthorized)

        return when (val result = client.shortEpg(base, credentials, providerStreamId)) {
            is ApiResult.Err -> noteBlocked(base, result.error, GuideResult::Failure)

            is ApiResult.Ok -> GuideResult.Success(
                result.value.listings.mapNotNull { it.toProgramme(request.sourceId, channelKey) },
            )
        }
    }

    override suspend fun fullGuideFor(
        request: SourceRequest,
        channelKey: String,
        providerStreamId: String,
    ): GuideResult {
        val base = XtreamUrl.normalize(request.location)
            ?: return GuideResult.Failure(SourceError.UnreachableHost)
        if (isBlocked(base)) return GuideResult.Failure(SourceError.ProviderBlocked)
        val credentials = credentialStore.credentials(request.sourceId)
            ?: return GuideResult.Failure(SourceError.Unauthorized)

        return when (val result = client.fullEpg(base, credentials, providerStreamId)) {
            is ApiResult.Err -> noteBlocked(base, result.error, GuideResult::Failure)

            is ApiResult.Ok -> GuideResult.Success(
                result.value.listings.mapNotNull { it.toProgramme(request.sourceId, channelKey) },
            )
        }
    }

    override suspend fun seriesDetails(
        request: SourceRequest,
        seriesId: String,
    ): SeriesDetailsResult {
        val base = XtreamUrl.normalize(request.location)
            ?: return SeriesDetailsResult.Failure(SourceError.UnreachableHost)
        if (isBlocked(base)) return SeriesDetailsResult.Failure(SourceError.ProviderBlocked)
        val credentials = credentialStore.credentials(request.sourceId)
            ?: return SeriesDetailsResult.Failure(SourceError.Unauthorized)

        return when (val result = client.seriesInfo(base, credentials, seriesId)) {
            is ApiResult.Err -> noteBlocked(base, result.error, SeriesDetailsResult::Failure)
            is ApiResult.Ok -> SeriesDetailsResult.Success(
                result.value.toSeriesDetails(seriesId),
            )
        }
    }

    override suspend fun vodDetails(
        request: SourceRequest,
        vodId: String,
    ): VodDetailsResult {
        val base = XtreamUrl.normalize(request.location)
            ?: return VodDetailsResult.Failure(SourceError.UnreachableHost)
        if (isBlocked(base)) return VodDetailsResult.Failure(SourceError.ProviderBlocked)
        val credentials = credentialStore.credentials(request.sourceId)
            ?: return VodDetailsResult.Failure(SourceError.Unauthorized)

        return when (val result = client.vodInfo(base, credentials, vodId)) {
            is ApiResult.Err -> noteBlocked(base, result.error, VodDetailsResult::Failure)
            is ApiResult.Ok -> VodDetailsResult.Success(
                VodDetails(
                    vodId = vodId,
                    title = result.value.movieData?.name?.takeIf { it.isNotBlank() }.orEmpty(),
                    overview = result.value.info?.effectivePlot,
                    coverUrl = result.value.info?.effectiveCover,
                    releaseDate = result.value.info?.effectiveReleaseDate,
                    genre = result.value.info?.genre,
                    rating = result.value.info?.rating,
                    durationSeconds = result.value.info?.durationSeconds,
                    subtitles = result.value.info?.subtitles
                        .orEmpty()
                        .map { it.toSubtitleFile(base) },
                ),
            )
        }
    }

    private fun SeriesInfoResponse.toSeriesDetails(seriesId: String): SeriesDetails {
        val seriesTitle = info?.name.orEmpty()
        val coverUrl = info?.cover
        val overview = info?.plot

        val seasonsMap = mutableMapOf<Int, MutableList<Episode>>()

        episodes.forEach { (seasonKey, dtoList) ->
            val seasonNum = seasonKey.toIntOrNull() ?: 1
            val episodeList = seasonsMap.getOrPut(seasonNum) { mutableListOf() }
            dtoList.forEach { dto ->
                val epId = dto.id ?: return@forEach
                val epNum = dto.episodeNum ?: (episodeList.size + 1)
                val epTitle = dto.title?.takeIf { it.isNotBlank() } ?: "Episode $epNum"
                val ext = dto.containerExtension.orEmpty()
                // A locator, and so also the episode's identity in history: no credentials in either.
                val streamUrl = XtreamUrl.seriesLocator(epId, ext)
                val logo = dto.info?.movieImage

                episodeList.add(
                    Episode(
                        id = epId,
                        title = epTitle,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        streamUrl = streamUrl,
                        logoUrl = logo,
                        durationSeconds = dto.info?.effectiveDurationSeconds,
                    )
                )
            }
        }

        // The panel's own list, in its own order, and then every season that has episodes and is not
        // in it (`BUG-077`). Panels fill the two from different places, and the list is the one that
        // falls behind: a series in its fourth season whose list stops at three had no fourth.
        val names = seasons
            .mapNotNull { season -> season.seasonNumber?.let { it to season.name.orEmpty() } }
            .distinctBy { (number, _) -> number }
        val unlisted = (seasonsMap.keys - names.map { (number, _) -> number }.toSet()).sorted()
        val seasonsList = (names + unlisted.map { it to "" }).map { (number, name) ->
            Season(
                seasonNumber = number,
                name = name.ifBlank { "Season $number" },
                episodes = seasonsMap[number]?.sortedBy { it.episodeNumber }.orEmpty(),
            )
        }

        return SeriesDetails(
            seriesId = seriesId,
            title = seriesTitle,
            overview = overview,
            coverUrl = coverUrl,
            seasons = seasonsList,
            releaseYear = releaseYearIn(info?.effectiveReleaseDate),
        )
    }

    /**
     * Converts one listing, dropping anything unusable.
     *
     * A programme with no title, no timestamps, or a stop before its start is not worth
     * showing and would render as a broken row.
     */
    private fun EpgListingDto.toProgramme(sourceId: Long, channelKey: String): Programme? {
        val start = startEpochSeconds ?: return null
        val end = stopEpochSeconds ?: return null
        if (end <= start) return null
        val name = title?.decodeMaybeBase64()?.takeIf { it.isNotBlank() } ?: return null

        return Programme(
            id = 0L,
            sourceId = sourceId,
            channelKey = channelKey,
            title = name,
            description = description?.decodeMaybeBase64()?.takeIf { it.isNotBlank() },
            startEpochMillis = start * MILLIS_PER_SECOND,
            endEpochMillis = end * MILLIS_PER_SECOND,
        )
    }

    /**
     * Decodes base64 when the value actually is base64, otherwise returns it unchanged.
     *
     * Panels usually base64-encode programme titles, but not all of them do, and some do
     * it inconsistently within one response. Decoding blindly turns plain text into
     * mojibake, so a decode that yields control characters is rejected as a false
     * positive and the original is kept.
     */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun String.decodeMaybeBase64(): String = try {
        val decoded = String(Base64.getDecoder().decode(this), Charsets.UTF_8)
        val looksLikeText = decoded.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }
        if (looksLikeText) decoded else this
    } catch (_: IllegalArgumentException) {
        this
    } catch (_: Exception) {
        this
    }

    /**
     * The grouping [streams] belong in, or the reason the panel would not give it.
     *
     * **A category list that fails is not an optional failure, and treating it as one is
     * `BUG-033`.** This used to answer an empty list and let the load continue: [titleFor] then
     * returned [Category.UNGROUPED_TITLE] for every stream, `assemble` still reported success,
     * and the scheduled sync wrote a whole catalogue with its grouping erased over the top of a
     * correct one. Categories are not a table — they are `channels.groupTitle` — so there was
     * nothing left to recover from, and a household saw every channel it owned in one heap
     * called `__ungrouped__` until somebody refreshed by hand.
     *
     * It surfaced under the scheduled sync rather than under a refresh somebody asked for
     * because that one walks every source unattended and panels rate-limit; the category calls
     * are the ones that lose.
     *
     * **Empty streams need no grouping.** An account with no films answers `get_vod_streams`
     * and `get_vod_categories` the same unhelpful way, and it is a perfectly healthy account
     * for live TV. Only a list that arrived and cannot be grouped is a broken load.
     *
     * A block is still recorded on the way past, as it was before.
     */
    private suspend fun grouping(
        panel: String,
        streams: List<*>,
        result: ApiResult<List<CategoryDto>>,
    ): ApiResult<List<CategoryDto>> = when {
        streams.isEmpty() -> ApiResult.Ok(emptyList())
        result is ApiResult.Err -> {
            if (result.error == SourceError.ProviderBlocked) beginBackoff(panel)
            result
        }
        else -> result
    }

    /**
     * Where this category sat in the provider's list, or null when it is not in it.
     *
     * This is the ordering the panel intends. It cannot be recovered from the streams,
     * because `get_vod_streams` and `get_series` return items in an order unrelated to the
     * category list — which is why films and series came out alphabetical while live,
     * whose streams happen to arrive grouped, looked correct.
     */
    private fun List<CategoryDto>.indexFor(categoryId: String?): Int? =
        indexOfFirst { it.categoryId == categoryId }.takeIf { it >= 0 }

    /**
     * A panel's unix seconds as this app's epoch millis, or null when the value is unusable.
     *
     * Zero and negatives are rejected rather than carried: a panel that sends `"added": "0"`
     * — or an empty string, which the flexible serializer reads as zero — means "I do not
     * know", and the difference between that and "added on 1 January 1970" is the difference
     * between a title being absent from a newest-first row and being pinned to the end of it.
     */
    private fun Long.toEpochMillis(): Long? = takeIf { it > 0L }?.times(MILLIS_PER_SECOND)

    private fun List<CategoryDto>.titleFor(categoryId: String?): String =
        firstOrNull { it.categoryId == categoryId }
            ?.categoryName
            ?.takeIf { it.isNotBlank() }
            ?: Category.UNGROUPED_TITLE

    private companion object {
        const val MILLIS_PER_SECOND = 1000L

        /** How long a playback diagnosis waits for the panel before calling it unreachable. */
        const val ACCOUNT_CHECK_TIMEOUT_MILLIS = 5_000L

        const val HTTP_NOT_FOUND = 404

        /**
         * How long to stop asking after the panel refuses us.
         *
         * Long enough that an anti-flood counter has time to decay, short enough that a
         * user who waits a moment and retries is not told to come back tomorrow.
         */
        const val BLOCK_BACKOFF_MILLIS = 15L * 60L * 1000L
    }
}

/**
 * One panel-supplied subtitle entry, as something the player can offer (INC-F10).
 *
 * **The format here is only a placeholder.** Panels routinely serve a subtitle from a path like
 * `/subtitle/12345` with no hint of what is behind it, so this says SubRip when the URL is silent.
 * Nothing trusts it: the player fetches the file before using it and reads the format from the
 * bytes (`BUG-045`), because a *wrong URL* handed to the engine — and panels list dead ones —
 * stopped the whole film, not just the subtitle.
 *
 * A relative path is resolved against the panel, which is where it came from.
 */
private fun XtreamSubtitle.toSubtitleFile(base: String): SubtitleFile {
    val absolute = if (url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)
    ) {
        url
    } else {
        base.trimEnd('/') + "/" + url.trimStart('/')
    }

    return SubtitleFile(
        uri = absolute,
        label = label,
        mimeType = (subtitleFormatOfName(absolute) ?: SubtitleFormat.SubRip).mimeType,
        language = language?.let(::languageCodeOf),
        origin = SubtitleOrigin.PROVIDER,
    )
}
