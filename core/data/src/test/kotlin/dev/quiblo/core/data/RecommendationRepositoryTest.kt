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

import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.ChannelTitle
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.dao.FavoriteDao
import dev.quiblo.core.database.dao.TitleFactRow
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.FavoriteEntity
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Opinion
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The plumbing around [Recommender], which is where the arithmetic is tested.
 *
 * What is asserted here is the three things this class decides for itself: that it stays silent
 * rather than guessing, that hidden categories are not proposed out of, and when each watched
 * title was last played — the fact the remembered suggestions row uses to tell that a cause has
 * been watched again since it was suggested.
 */
class RecommendationRepositoryTest {

    private val history: WatchHistoryRepository = mockk()
    private val titleMetadataDao: TitleMetadataDao = mockk {
        coEvery { count() } returns 1
        coEvery { factRowsFor(any()) } coAnswers {
            val names = firstArg<List<String>>()
            allFactRows().filter { it.searchTitle in names }
        }
    }
    private val channelDao: ChannelDao = mockk {
        coEvery { newestId(any()) } returns 1L
        coEvery { hiddenCategories(any()) } returns emptyList()
    }

    private val watchEvents: WatchEventRepository = mockk(relaxed = true)
    private val opinions: TitleOpinionRepository = mockk(relaxed = true)
    private val favoriteDao: FavoriteDao = mockk(relaxed = true)

    private val watchedDao = FakeWatchedTitleDao()

    private val repository = RecommendationRepository(
        history = history,
        watched = watchedRepository(watchedDao, now = { NOW }),
        profiles = fakeProfiles(),
        watchEvents = watchEvents,
        opinions = opinions,
        titleMetadataDao = titleMetadataDao,
        channelDao = channelDao,
        favoriteDao = favoriteDao,
        catalogue = CatalogueInMemory(
            channelDao = channelDao,
            titleMetadataDao = titleMetadataDao,
            profiles = fakeProfiles(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        ),
        matchDispatcher = Dispatchers.Unconfined,
        now = { NOW },
    )

    private fun watched(vararg entries: HistoryEntry) =
        played(*entries.map { PlayedTitle(it, listOf(it)) }.toTypedArray())

    private fun played(vararg titles: PlayedTitle) {
        coEvery { history.played(SOURCE_ID) } returns titles.toList()
    }

    private fun said(vararg opinions: HeldOpinion) {
        coEvery { this@RecommendationRepositoryTest.opinions.held() } returns opinions.toList()
    }

    /** A catalogue of Japanese animation, which is what [learned] has watched. */
    private fun catalogue(vararg titles: String) {
        coEvery { titleMetadataDao.allFactRows() } returns
            (learned().map { it.title.lowercase() } + titles.map { it.lowercase() })
                .map { factRow(it, "Animation", kind = MediaKind.SERIES) }
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns
            titles.mapIndexed { index, title ->
                ChannelTitle(id = index + 1L, name = title, kind = MediaKind.SERIES.name)
            }
    }

    /** `BUG-145`: a thumb on a title nobody had played was written down and read by nothing. */
    @Test
    fun `a title turned down without being played is never suggested`() = runTest {
        watched(*learned())
        catalogue("Naruto", "Bleach")
        said(HeldOpinion("naruto", MediaKind.SERIES, Opinion.DOWN, NOW))

        assertEquals(listOf(2L), repository.suggestions(SOURCE_ID).map { it.channelId })
    }

    @Test
    fun `titles liked without being played here are evidence of a taste`() = runTest {
        watched()
        catalogue("Naruto")
        said(*learned().map { HeldOpinion(it.title.lowercase(), MediaKind.SERIES, Opinion.UP, NOW) }.toTypedArray())

        assertEquals(listOf(1L), repository.suggestions(SOURCE_ID).map { it.channelId })
    }

    /** `FEAT-054`: the eye feeds the suggestions, in both directions. */
    @Test
    fun `what was marked as seen teaches, and is not offered`() = runTest {
        watched()
        catalogue("Naruto", "Bleach")
        val marks = watchedRepository(watchedDao, now = { NOW })
        (learned().toList() + entry("Naruto", MediaKind.SERIES)).forEach { marks.add(it) }

        assertEquals(listOf(2L), repository.suggestions(SOURCE_ID).map { it.channelId })
    }

    /**
     * `BUG-145`: a series was judged by the episode last opened.
     *
     * Five series, every one of them watched for a season and with its next episode just begun, were five
     * things nobody had watched, and the row never came.
     */
    @Test
    fun `a series counts by the most of it that was watched`() = runTest {
        val begun = learned().map { entry ->
            val next = entry.copy(stableKey = "${entry.stableKey}-next", positionMillis = 1_000)
            PlayedTitle(latest = next, parts = listOf(next, entry))
        }
        played(*begun.toTypedArray())
        catalogue("Naruto")

        assertEquals(listOf(1L), repository.suggestions(SOURCE_ID).map { it.channelId })
    }

    /** `BUG-145`: of two films with one name, the last one read described both. */
    @Test
    fun `a title is described by the answer filed under its own year`() = runTest {
        watched(*learned())
        coEvery { titleMetadataDao.allFactRows() } returns
            learned().map { factRow(it.title.lowercase(), "Animation", kind = MediaKind.SERIES) } +
            factRow("night ferry", "Animation").copy(year = 1984) +
            factRow("night ferry", "Western").copy(year = 2021)
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns listOf(
            ChannelTitle(id = 1L, name = "Night Ferry (1984)", kind = MediaKind.VOD.name),
            ChannelTitle(id = 2L, name = "Night Ferry (2021)", kind = MediaKind.VOD.name),
        )

        assertEquals(listOf(1L), repository.suggestions(SOURCE_ID).map { it.channelId })
    }

    @Test
    fun `asked for films it answers with films`() = runTest {
        watched(*learned())
        catalogue("Naruto")
        coEvery { titleMetadataDao.allFactRows() } returns
            learned().map { factRow(it.title.lowercase(), "Animation", kind = MediaKind.SERIES) } +
            factRow("naruto", "Animation", kind = MediaKind.SERIES) + factRow("a film", "Animation")
        coEvery {
            channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any())
        } returns listOf(
            ChannelTitle(id = 1L, name = "Naruto", kind = MediaKind.SERIES.name),
            ChannelTitle(id = 2L, name = "A Film", kind = MediaKind.VOD.name),
        )

        assertEquals(listOf(2L), repository.suggestions(SOURCE_ID, kind = MediaKind.VOD).map { it.channelId })
    }

    /** Somebody in front of a deck is given something else to look at meanwhile. */
    @Test
    fun `asked not to wait, it says nothing until the catalogue is in memory`() = runTest {
        watched(*learned())
        catalogue("Naruto")

        assertTrue(repository.suggestions(SOURCE_ID, mayWait = false).isEmpty())
        // Which it is by now: asking is what starts the reading.
        assertEquals(listOf(1L), repository.suggestions(SOURCE_ID, mayWait = false).map { it.channelId })
    }

    /** A tile that was answered for on its own page has to leave the row it was opened from. */
    @Test
    fun `what was just seen or turned down is known at once`() = runTest {
        every { opinions.observeUnwanted() } returns flowOf(setOf(MediaKind.SERIES to "bleach"))
        watchedRepository(watchedDao, now = { NOW }).add(entry("Naruto", MediaKind.SERIES))

        val dismissed = repository.observeDismissed().first()

        assertTrue(titleKeyOf(MediaKind.SERIES, "Naruto") in dismissed)
        assertTrue(titleKeyOf(MediaKind.SERIES, "Bleach") in dismissed)
        assertFalse(titleKeyOf(MediaKind.SERIES, "One Piece") in dismissed)
    }

    @Test
    fun `a profile that has watched nothing is offered nothing`() = runTest {
        watched()
        coEvery { titleMetadataDao.allFactRows() } returns listOf(factRow("dune", "Science Fiction"))

        assertTrue(repository.suggestions(SOURCE_ID).isEmpty())
    }

    @Test
    fun `a catalogue nobody has described yet is offered nothing`() = runTest {
        watched(*learned())
        coEvery { titleMetadataDao.allFactRows() } returns emptyList()

        assertTrue(repository.suggestions(SOURCE_ID).isEmpty())
        // And it does not read the catalogue to find that out: sixty thousand rows for an answer
        // already known is the cost this early return exists to avoid.
        coVerify(exactly = 0) { channelDao.titlesForMetadata(any(), any(), any()) }
    }

    /**
     * A viewer who has starred things and finished nothing is still answered — `027` #8.
     *
     * **The reported case.** Ten films opened and left part-way, ten titles starred, and the row
     * never appeared: the favourites table was read only to *weight* a title that was also in the
     * watch history, so a starred title nobody had played was worth nothing at all. It is a
     * statement about taste and it is now seeded as one.
     */
    @Test
    fun `titles that were only starred are seeds in their own right`() = runTest {
        watched()
        starred(*(1..Recommender.MINIMUM_DISTINCT_TITLES).map { "Starred $it" }.toTypedArray())
        coEvery { titleMetadataDao.allFactRows() } returns
            (1..Recommender.MINIMUM_DISTINCT_TITLES)
                .map { factRow("starred $it", "Animation", kind = MediaKind.SERIES) } +
            factRow("naruto", "Animation", kind = MediaKind.SERIES)
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns
            listOf(ChannelTitle(id = 9L, name = "Naruto", kind = MediaKind.SERIES.name))

        val suggestions = repository.suggestions(SOURCE_ID)

        assertEquals(
            listOf(9L),
            suggestions.map { it.channelId },
            "Five starred titles produced no suggestions (`027` #8).",
        )
        // And the tile says which of the viewer's own choices caused it, as every suggestion must.
        assertTrue(suggestions.all { it.becauseOf.startsWith("starred") })
    }

    /** A starred title that has also been watched is one seed, not two. */
    @Test
    fun `a starred title that was also watched is not seeded twice`() = runTest {
        watched(*learned())
        starred("Watched 1")
        coEvery { titleMetadataDao.allFactRows() } returns
            learned().map { factRow(it.title.lowercase(), "Animation", kind = MediaKind.SERIES) } +
            factRow("naruto", "Animation", kind = MediaKind.SERIES)
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns
            listOf(ChannelTitle(id = 9L, name = "Naruto", kind = MediaKind.SERIES.name))

        val suggestions = repository.suggestions(SOURCE_ID)

        assertEquals(1, suggestions.size)
    }

    /**
     * A shelf the viewer has put away is not proposed out of.
     *
     * The popular row does the opposite deliberately — it is about what a provider carries, and
     * tidying a category away is not a claim that its films stopped existing. A suggestion is the
     * app speaking unprompted, and proposing out of a hidden shelf is the app arguing.
     */
    @Test
    fun `suggestions never come out of a hidden category`() = runTest {
        watched(*learned())
        coEvery { titleMetadataDao.allFactRows() } returns
            learned().map { factRow(it.title.lowercase(), "Animation", kind = MediaKind.SERIES) } +
            factRow("naruto", "Animation", kind = MediaKind.SERIES)
        // The hidden ones are simply not in this answer: the exclusion is the query's, and what is
        // asserted here is that this is the query asked.
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns
            listOf(ChannelTitle(id = 9L, name = "Naruto", kind = MediaKind.SERIES.name))

        val suggestions = repository.suggestions(SOURCE_ID)

        assertEquals(listOf(9L), suggestions.map { it.channelId })
        coVerify(exactly = 0) { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = true, profileId = any()) }
    }

    @Test
    fun `the last time each title was watched is read across both kinds`() = runTest {
        watched(
            entry("One Piece", MediaKind.SERIES, watchedAt = NOW - 100),
            entry("EN | One Piece (1999) 4K", MediaKind.SERIES, watchedAt = NOW - 10),
            entry("Dune", MediaKind.VOD, watchedAt = NOW - 50),
        )

        val lastWatched = repository.lastWatchedByTitle(SOURCE_ID)

        // The most recent of the two, not the first one found: this is the fact the remembered
        // suggestions row uses to decide that a cause has been watched again since. Under the name
        // the row remembers its cause by, which is the cleaned one (`BUG-119`).
        assertEquals(mapOf("one piece" to NOW - 10, "dune" to NOW - 50), lastWatched)
    }

    /**
     * The titles this profile has starred, and the catalogue rows behind them.
     *
     * Both halves, because the favourites table stores identity and nothing else — the name and
     * the kind come from the catalogue, which is the join the repository has to make.
     */
    private fun starred(vararg titles: String) {
        val keys = titles.map { "key-$it-$NOW" }
        coEvery { favoriteDao.allFor(any(), SOURCE_ID) } returns titles.mapIndexed { index, title ->
            FavoriteEntity(
                sourceId = SOURCE_ID,
                stableKey = keys[index],
                favoritedAtEpochMillis = NOW - index * 1_000L,
                profileId = 1L,
            )
        }
        coEvery { channelDao.findAllByStableKeys(any(), SOURCE_ID, any()) } returns
            titles.mapIndexed { index, title ->
                ChannelWithFavorite(
                    channel = ChannelEntity(
                        id = 100L + index,
                        sourceId = SOURCE_ID,
                        name = title,
                        streamUrl = "https://example.invalid/$index",
                        kind = MediaKind.SERIES.name,
                        groupTitle = "Starred",
                        stableKey = keys[index],
                        sortIndex = index,
                    ),
                    isFavorite = true,
                )
            }
    }

    private fun entry(
        title: String,
        kind: MediaKind,
        watchedAt: Long = NOW,
    ) = HistoryEntry(
        stableKey = "key-$title-$watchedAt",
        sourceId = SOURCE_ID,
        kind = kind,
        title = title,
        artworkUrl = null,
        positionMillis = 110_000,
        durationMillis = 120_000,
        watchedAtEpochMillis = watchedAt,
    )

    /** Enough watched titles for the scorer to answer at all. See `Recommender`'s cold start. */
    private fun learned(): Array<HistoryEntry> =
        (1..Recommender.MINIMUM_DISTINCT_TITLES)
            .map { entry("Watched $it", MediaKind.SERIES, watchedAt = NOW - it * 1_000L) }
            .toTypedArray()

    private fun factRow(searchTitle: String, genres: String, kind: MediaKind = MediaKind.VOD) = TitleFactRow(
        searchTitle = searchTitle,
        kind = kind.name,
        year = 0,
        genres = genres,
        overview = null,
        originalLanguage = "ja",
        popularity = null,
        rating = null,
        releaseYear = null,
        runtimeMinutes = null,
    )

    private companion object {
        const val SOURCE_ID = 6L
        const val NOW = 1_780_000_000_000L
    }
}
