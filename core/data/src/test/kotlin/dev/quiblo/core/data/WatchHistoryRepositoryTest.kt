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

import dev.quiblo.core.database.dao.ResumePositionDao
import dev.quiblo.core.database.entity.ResumePositionEntity
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WatchHistoryRepositoryTest {

    private val dao: ResumePositionDao = mockk(relaxed = true)
    private val watchedDao = FakeWatchedTitleDao()
    private val watched = watchedRepository(watchedDao, PROFILE_ID, now = { FIXED_NOW })
    private val repository = WatchHistoryRepository(dao, fakeProfiles(PROFILE_ID), watched, now = { FIXED_NOW })

    @Test
    fun `collapses a series to the episode last watched`() = runTest {
        every { dao.observeHistory(any(), any(), any(), any()) } returns flowOf(
            listOf(
                episodeRow("s1e4", season = 1, episode = 4, watchedAt = 300L),
                episodeRow("s1e3", season = 1, episode = 3, watchedAt = 200L),
                episodeRow("s1e2", season = 1, episode = 2, watchedAt = 100L),
            ),
        )

        val history = repository.observeHistory(SOURCE_ID, MediaKind.SERIES).first()

        // One programme is one entry. Three tiles for three episodes of the same series is
        // a list of one thing pretending to be three.
        assertEquals(1, history.size)
        assertEquals("s1e4", history.single().stableKey)
        assertEquals(4, history.single().episodeNumber)
    }

    @Test
    fun `keeps different series apart while collapsing each one`() = runTest {
        every { dao.observeHistory(any(), any(), any(), any()) } returns flowOf(
            listOf(
                episodeRow("a2", series = "series-a", watchedAt = 400L),
                episodeRow("b1", series = "series-b", watchedAt = 300L),
                episodeRow("a1", series = "series-a", watchedAt = 200L),
            ),
        )

        val history = repository.observeHistory(SOURCE_ID, MediaKind.SERIES).first()

        assertEquals(listOf("a2", "b1"), history.map { it.stableKey })
    }

    @Test
    fun `films collapse to themselves rather than to each other`() = runTest {
        // Films carry no parent key. Grouping on a null would fold the entire film history
        // into a single entry — the failure this test exists to pin down.
        every { dao.observeHistory(any(), any(), any(), any()) } returns flowOf(
            listOf(
                filmRow("film-1", watchedAt = 200L),
                filmRow("film-2", watchedAt = 100L),
            ),
        )

        val history = repository.observeHistory(SOURCE_ID, MediaKind.VOD).first()

        assertEquals(listOf("film-1", "film-2"), history.map { it.stableKey })
    }

    /**
     * BUG-105: a film watched to its credits led the row of things to carry on with, and *Resume* played
     * the credits. It stays in the history, which is what suggestions are drawn from.
     */
    @Test
    fun `a film watched to its credits is not one to carry on with`() = runTest {
        val rows = listOf(
            filmRow("finished", watchedAt = 400L).copy(positionMillis = 118 * MINUTE, durationMillis = 120 * MINUTE),
            filmRow("half", watchedAt = 300L).copy(positionMillis = 60 * MINUTE, durationMillis = 120 * MINUTE),
            filmRow("no length", watchedAt = 200L).copy(positionMillis = 60 * MINUTE, durationMillis = 0L),
            episodeRow("s1e3", watchedAt = 100L).copy(positionMillis = 45 * MINUTE, durationMillis = 45 * MINUTE),
        )
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns flowOf(rows)

        val row = repository.observeContinueWatching(SOURCE_ID, listOf(MediaKind.VOD, MediaKind.SERIES)).first()
        val history = repository.observeHistory(SOURCE_ID, listOf(MediaKind.VOD, MediaKind.SERIES)).first()

        assertEquals(listOf("half", "no length", "s1e3"), row.map { it.stableKey })
        assertEquals(rows.map { it.stableKey }, history.map { it.stableKey })
    }

    /** They are taken out before the row is cut to length, so a week of films does not empty it. */
    @Test
    fun `finished films do not take the places of what is unfinished`() = runTest {
        val finished = (1..30).map {
            filmRow("finished-$it", watchedAt = 1_000L - it).copy(positionMillis = MINUTE, durationMillis = MINUTE)
        }
        val half = filmRow("half", watchedAt = 1L).copy(positionMillis = MINUTE, durationMillis = 2 * MINUTE)
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns flowOf(finished + half)

        val row = repository.observeContinueWatching(SOURCE_ID, listOf(MediaKind.VOD)).first()

        assertEquals(listOf("half"), row.map { it.stableKey })
    }

    @Test
    fun `playing a finished film again starts it over`() = runTest {
        fun leftAt(position: Long) = filmRow("film-1", watchedAt = 1L)
            .copy(positionMillis = position, durationMillis = 120 * MINUTE)
        coEvery { dao.find(any(), any(), "film-1") } returns leftAt(118 * MINUTE)
        every { dao.observe(any(), any(), "film-1") } returns flowOf(leftAt(118 * MINUTE), leftAt(60 * MINUTE))

        val positions = repository.observeResumePosition(SOURCE_ID, "film-1").take(2)
        assertEquals(0L, repository.resumePosition(SOURCE_ID, "film-1"))
        assertEquals(listOf(0L, 60 * MINUTE), positions.toList())
    }

    /** `FEAT-054`: the credits are where a film leaves the one list and joins the other. */
    @Test
    fun `a film that reaches its credits is written down as seen`() = runTest {
        repository.saveProgress(playing("film-1", "Harbour Lights", position = 118 * MINUTE, length = 120 * MINUTE))
        repository.saveProgress(playing("film-2", "Night Ferry", position = 60 * MINUTE, length = 120 * MINUTE))
        // Nobody knows how long it is, so nobody knows it is over.
        repository.saveProgress(playing("film-3", "No Length", position = 60 * MINUTE, length = 0L))

        assertEquals(listOf("film-1"), watchedDao.rows.value.map { it.stableKey })
    }

    /** One episode ending is not the series ending, and this class cannot tell which one it was. */
    @Test
    fun `an episode that reaches its credits does not finish its series`() = runTest {
        repository.saveProgress(
            playing("s1e1", "Night Ferry", position = 45 * MINUTE, length = 45 * MINUTE)
                .copy(kind = MediaKind.SERIES, seriesStableKey = "series-a", seasonNumber = 1, episodeNumber = 1),
        )

        assertTrue(watchedDao.rows.value.isEmpty())
    }

    @Test
    fun `what was marked as seen is not one to carry on with, until it is played again`() = runTest {
        val half = filmRow("half", watchedAt = FIXED_NOW - 1)
            .copy(positionMillis = 60 * MINUTE, durationMillis = 120 * MINUTE)
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns flowOf(listOf(half))
        coEvery { dao.find(any(), any(), "half") } returns half
        suspend fun row() = repository.observeContinueWatching(SOURCE_ID, listOf(MediaKind.VOD)).first()
        assertEquals(1, row().size)

        watched.add(half.toDomain())

        assertTrue(row().isEmpty())
        assertEquals(0L, repository.resumePosition(SOURCE_ID, "half"))

        // The place is still there, so taking the mark back gives it back, and so does playing on.
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns
            flowOf(listOf(half.copy(updatedAtEpochMillis = FIXED_NOW + 1)))
        coEvery { dao.find(any(), any(), "half") } returns half.copy(updatedAtEpochMillis = FIXED_NOW + 1)
        assertEquals(1, row().size)
        assertEquals(60 * MINUTE, repository.resumePosition(SOURCE_ID, "half"))
    }

    @Test
    fun `a finished series leaves the row, and a new episode brings it back`() = runTest {
        val last = episodeRow("s1e8", watchedAt = FIXED_NOW - 1)
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns flowOf(listOf(last))
        suspend fun row() = repository.observeContinueWatching(SOURCE_ID, listOf(MediaKind.SERIES)).first()

        watched.add(last.toDomain())
        assertTrue(row().isEmpty())

        watchedDao.changedAt[last.seriesStableKey!!] = FIXED_NOW + 1
        assertEquals(1, row().size)
    }

    /** The last minute of the last episode is not somewhere to carry on from (`FEAT-054`). */
    @Test
    fun `a series that has been seen has nothing to resume until it is played again`() = runTest {
        var last = episodeRow("s1e8", watchedAt = FIXED_NOW - 1)
        coEvery { dao.mostRecentOf(any(), any(), any()) } answers { last }
        every { dao.observeMostRecentOf(any(), any(), any()) } answers { flowOf(last) }
        watched.add(last.toDomain())

        assertNull(repository.mostRecentlyWatched(SOURCE_ID, listOf(last.stableKey)))
        assertNull(repository.observeMostRecentlyWatched(SOURCE_ID, listOf(last.stableKey)).first())

        last = episodeRow("s1e1", watchedAt = FIXED_NOW + 1)
        assertEquals("s1e1", repository.mostRecentlyWatched(SOURCE_ID, listOf(last.stableKey))?.first)
    }

    /** `BUG-145`: the suggestions read the twenty titles of the list on screen, and called that the history. */
    @Test
    fun `everything played is one entry a title, with all of its episodes`() = runTest {
        val episodes = (30 downTo 1).map { episodeRow("s1e$it", episode = it, watchedAt = it.toLong()) }
        val films = (1..40).map { filmRow("film-$it", watchedAt = 1_000L - it) }
        every { dao.observeHistoryOfKinds(any(), any(), any(), any()) } returns flowOf(films + episodes)

        val played = repository.played(SOURCE_ID)

        assertEquals(41, played.size)
        assertEquals("s1e30", played.last().latest.stableKey)
        assertEquals(30, played.last().parts.size)
    }

    private fun playing(key: String, title: String, position: Long, length: Long) = HistoryEntry(
        stableKey = key,
        sourceId = SOURCE_ID,
        kind = MediaKind.VOD,
        title = title,
        positionMillis = position,
        durationMillis = length,
        watchedAtEpochMillis = 0L,
    )

    @Test
    fun `stamps the write time itself rather than trusting the caller`() = runTest {
        val written = slot<ResumePositionEntity>()

        repository.saveProgress(
            HistoryEntry(
                stableKey = "film-1",
                sourceId = SOURCE_ID,
                kind = MediaKind.VOD,
                title = "Heat",
                positionMillis = 90_000L,
                // Deliberately wrong. When something was watched is not the caller's to say.
                watchedAtEpochMillis = 1L,
            ),
        )

        coVerify { dao.upsert(capture(written)) }
        assertEquals(FIXED_NOW, written.captured.updatedAtEpochMillis)
        assertEquals("VOD", written.captured.kind)
    }

    @Test
    fun `an item never played has no resume point`() = runTest {
        every { dao.observeHistory(any(), any(), any(), any()) } returns flowOf(emptyList())
        coEvery { dao.find(any(), any(), any()) } returns null

        // Zero, not null: callers seek to this, and "start at the beginning" is the right
        // answer for something nobody has watched.
        assertEquals(0L, repository.resumePosition(SOURCE_ID, "never-played"))
        assertNull(repository.mostRecentlyWatched(SOURCE_ID, emptyList()))
    }

    /**
     * BUG-076: a daily programme passes a thousand episodes in three years.
     *
     * Android 11's SQLite refuses a statement with more than 999 variables, and the refusal closed
     * the app on the way into the series.
     */
    @Test
    fun `a series of two thousand episodes resumes where it was left`() = runTest {
        val episodes = (1..2_000).map { "episode-$it" }
        val asked = mutableListOf<List<String>>()
        fun latestOf(keys: List<String>) = listOf(episodeRow("episode-5", watchedAt = 100L), lastWatched)
            .filter { it.stableKey in keys }
            .maxByOrNull { it.updatedAtEpochMillis }
            .also { asked += keys }
        coEvery { dao.mostRecentOf(any(), any(), any()) } answers { latestOf(thirdArg()) }
        every { dao.observeMostRecentOf(any(), any(), any()) } answers { flowOf(latestOf(thirdArg())) }

        val expected = lastWatched.stableKey to lastWatched.positionMillis
        assertEquals(expected, repository.mostRecentlyWatched(SOURCE_ID, episodes))
        assertEquals(expected, repository.observeMostRecentlyWatched(SOURCE_ID, episodes).first())

        assertTrue(asked.all { it.size <= SQLITE_VARIABLES_ON_ANDROID_11 - 2 }, "a query named too many episodes")
        assertEquals(episodes + episodes, asked.flatten())
    }

    private val lastWatched = episodeRow("episode-1950", watchedAt = 200L)

    private fun episodeRow(
        key: String,
        series: String = "series-a",
        season: Int = 1,
        episode: Int = 1,
        watchedAt: Long,
    ) = ResumePositionEntity(
        stableKey = key,
        profileId = PROFILE_ID,
        positionMillis = 60_000L,
        updatedAtEpochMillis = watchedAt,
        sourceId = SOURCE_ID,
        kind = MediaKind.SERIES.name,
        title = "A Programme",
        seriesStableKey = series,
        seasonNumber = season,
        episodeNumber = episode,
    )

    private fun filmRow(key: String, watchedAt: Long) = ResumePositionEntity(
        stableKey = key,
        profileId = PROFILE_ID,
        positionMillis = 60_000L,
        updatedAtEpochMillis = watchedAt,
        sourceId = SOURCE_ID,
        kind = MediaKind.VOD.name,
        title = "A Film",
    )

    private companion object {
        const val MINUTE = 60_000L
        const val SOURCE_ID = 1L
        const val SQLITE_VARIABLES_ON_ANDROID_11 = 999
        const val PROFILE_ID = 1L
        const val FIXED_NOW = 1_700_000_000_000L
    }
}
