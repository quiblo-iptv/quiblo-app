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

import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.common.toMask
import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.FeedRowEntry
import dev.quiblo.core.model.FeedRowId
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** What the deck may and may not hold, genres, deck caching, and what it remembers (`FEAT-055`). */
class PickRepositoryTest {

    private val channelDao: ChannelDao = mockk()
    private val titleMetadataDao: TitleMetadataDao = mockk()
    private val channels: ChannelRepository = mockk()
    private val recommendations: RecommendationRepository = mockk()
    private val popularTitles: PopularTitlesRepository = mockk()
    private val inMemory: CatalogueInMemory = mockk()
    private val feedRows: FeedRowCacheRepository = mockk()
    private val hiddenScripts = MutableStateFlow<Set<TitleScript>>(emptySet())

    private val viewer = MutableStateFlow<Profile?>(Profile(id = 1L, name = "Test"))
    private val profiles: ProfileRepository = mockk<ProfileRepository>().apply {
        every { activeProfile } returns viewer
        every { activeProfileId } answers { viewer.value?.id ?: Profile.NONE_ID }
    }

    private var clock = NOW

    private val repository = PickRepository(
        channelDao = channelDao,
        channels = channels,
        recommendations = recommendations,
        popularTitles = popularTitles,
        profiles = profiles,
        catalogue = inMemory,
        feedRows = feedRows,
        titleMetadataDao = titleMetadataDao,
        hiddenScripts = hiddenScripts,
        matchDispatcher = Dispatchers.Unconfined,
        random = Random(seed = 7),
        now = { clock },
    )

    private fun Channel.toRow(isUnreadable: Boolean) = ChannelWithFavorite(
        channel = ChannelEntity(
            id = id,
            sourceId = sourceId,
            stableKey = stableKey,
            name = name,
            streamUrl = streamUrl,
            kind = kind.name,
            groupTitle = groupTitle,
            sortIndex = id.toInt(),
            scriptMask = if (isUnreadable) setOf(TitleScript.Arabic).toMask() else SCRIPT_MASK_UNKNOWN,
        ),
        isFavorite = isFavorite,
    )

    /** Titles the provider lists, and nothing said about any of them. */
    private fun catalogue(
        vararg films: Channel,
        unreadable: Set<Long> = emptySet(),
        metadataGenres: Map<Long, List<String>> = emptyMap(),
        hiddenIds: Set<Long> = emptySet(),
    ) {
        val visible = films.filter { it.id !in hiddenIds }
        val rows = visible.map { it.toRow(it.id in unreadable) }
        stubSampling(rows, visible, metadataGenres)
        coEvery { channels.channelsByIds(any()) } answers {
            val wanted = firstArg<List<Long>>()
            visible.filter { it.id in wanted && it.id !in unreadable }
        }
        coEvery { channels.channelsByStableKeys(SOURCE_ID, any()) } answers {
            val wanted = secondArg<List<String>>()
            visible.filter { it.stableKey in wanted && it.id !in unreadable }
        }
        pool = CandidatePool(
            visible.asSequence().map { film ->
                CandidateTitle(
                    channelId = film.id,
                    kind = film.kind,
                    title = film.name.lowercase(),
                    facts = TitleFacts(genres = metadataGenres[film.id].orEmpty()),
                    category = film.groupTitle,
                    scriptMask = film.toRow(film.id in unreadable).channel.scriptMask,
                )
            },
        )
        coEvery { inMemory.poolIfHeld(SOURCE_ID) } returns null
        answeredFor()
        liked()
        suggestedLastTime()
        popular()
    }

    private var pool = CandidatePool(emptySequence())

    /** The whole catalogue is in memory, and nothing is asked of the database that reads all of it. */
    private fun nowInMemory() {
        coEvery { inMemory.poolIfHeld(SOURCE_ID) } returns pool
        coEvery { channelDao.sampleRandom(any(), any(), any(), any(), any(), any()) } throws AssertionError("sampled")
        coEvery {
            channelDao.sampleRandomByGenre(any(), any(), any(), any(), any(), any(), any(), any())
        } throws AssertionError("sampled")
    }

    /** What Home's own row says from the last time it was worked out. */
    private fun suggestedLastTime(vararg films: Channel) {
        coEvery { feedRows.cached(SOURCE_ID) } returns mapOf(
            FeedRowId.YOU_MAY_LIKE to films.mapIndexed { index, film ->
                FeedRowEntry(
                    rowId = FeedRowId.YOU_MAY_LIKE,
                    position = index,
                    stableKey = film.stableKey,
                    title = film.name,
                    kind = film.kind,
                    becauseOf = "low tide",
                )
            },
        )
    }

    private fun stubSampling(
        rows: List<ChannelWithFavorite>,
        visible: List<Channel>,
        metadataGenres: Map<Long, List<String>>,
    ) {
        coEvery { channelDao.sampleRandom(any(), SOURCE_ID, any(), any(), any(), any()) } answers {
            val kind = arg<String>(2)
            val hiddenMask = arg<Int>(3)
            rows.filter {
                it.channel.kind == kind &&
                    (it.channel.scriptMask == SCRIPT_MASK_UNKNOWN || (hiddenMask and it.channel.scriptMask) == 0)
            }.take(arg(5))
        }
        coEvery { channelDao.sampleRandomByGenre(any(), SOURCE_ID, any(), any(), any(), any(), any(), any()) } answers {
            val kind = arg<String>(2)
            val genre = arg<String>(3)
            val altGenre = arg<String>(4)
            rows.filter { row ->
                val genres = metadataGenres[row.channel.id].orEmpty()
                row.channel.kind == kind && (genre in genres || (altGenre.isNotEmpty() && altGenre in genres))
            }.take(arg(7))
        }
        coEvery { channelDao.sampleRandomByGroupKeyword(any(), SOURCE_ID, any(), any(), any(), any(), any()) } answers {
            val kind = arg<String>(2)
            val keyword = arg<String>(3)
            rows.filter {
                it.channel.kind == kind && it.channel.groupTitle.contains(keyword, ignoreCase = true)
            }.take(arg(6))
        }
        coEvery { channelDao.distinctGroupTitlesForKind(SOURCE_ID, any(), any()) } answers {
            visible.filter { it.kind.name == secondArg<String>() }.map { it.groupTitle }.distinct()
        }
        coEvery { channelDao.visibleIds(any(), any()) } answers {
            val visibleIds = visible.map { it.id }.toSet()
            secondArg<List<Long>>().filter { it in visibleIds }
        }
        coEvery { titleMetadataDao.genresForKind(any()) } answers {
            visible.filter { it.kind.name == firstArg<String>() }
                .mapNotNull { metadataGenres[it.id]?.joinToString("\n") }
        }
    }

    private fun answeredFor(vararg titles: String) {
        coEvery { recommendations.settled(SOURCE_ID) } returns
            SettledTitles(titles.map { titleKeyOf(MediaKind.VOD, it) })
    }

    private fun liked(vararg ids: Long) {
        coEvery { recommendations.suggestions(any(), any(), any(), any(), any(), any(), any()) } returns
            ids.map { Suggestion(it, MediaKind.VOD, "low tide") }
    }

    private fun popular(vararg ids: Long, kind: MediaKind = MediaKind.VOD) {
        coEvery { popularTitles.held(SOURCE_ID) } returns
            ids.mapIndexed { index, id -> PopularEntry(index + 1, kind, id, "popular", null) }
    }

    private suspend fun deal(from: PickFrom, vararg except: String, kind: MediaKind = MediaKind.VOD) =
        repository.deal(SOURCE_ID, kind, from, except.map { titleKeyOf(kind, it) })

    private val List<PickCard>.ids get() = map { it.channel.id }

    @Test
    fun `a random deck holds films when films were asked for, and never an answered one`() = runTest {
        catalogue(film(1, "Alpha"), film(2, "Bravo"), film(3, "Charlie"), film(4, "Delta", MediaKind.SERIES))
        answeredFor("Bravo")

        assertEquals(setOf(1L, 3L), deal(PickFrom.Anything).ids.toSet())
        assertEquals(listOf(3L), deal(PickFrom.Anything, "Alpha").ids)
        assertEquals(listOf(PickReason.AtRandom), deal(PickFrom.Anything, "Alpha").map { it.reason })
    }

    @Test
    fun `a genre deck uses movie metadata genres and falls back to clean genre keywords`() = runTest {
        catalogue(
            film(1, "Alpha", group = "EN | Drama Movies"),
            film(2, "Bravo", group = "UK - Horror 4K"),
            film(3, "Charlie", group = "Provider Misc"),
            metadataGenres = mapOf(3L to listOf("Science Fiction", "Action")),
        )

        val genres = repository.availableGenres(SOURCE_ID, MediaKind.VOD)
        assertTrue("Action" in genres)
        assertTrue("Sci-Fi" in genres)
        assertTrue("Horror" in genres)
        assertTrue("Drama" in genres)
        assertTrue(genres.none { "EN |" in it || "Provider" in it })

        val sciFi = deal(PickFrom.OneGenre("Sci-Fi"))
        assertEquals(listOf(3L), sciFi.ids)
        assertEquals(PickReason.FromGenre("Sci-Fi"), sciFi.single().reason)

        val horror = deal(PickFrom.OneGenre("Horror"))
        assertEquals(listOf(2L), horror.ids)
        assertEquals(PickReason.FromGenre("Horror"), horror.single().reason)
    }

    @Test
    fun `one film in three qualities is one card`() = runTest {
        catalogue(film(1, "Alpha (2020)"), film(2, "Alpha (2020) 4K"), film(3, "Alpha (2020) 1080p"))

        assertEquals(1, deal(PickFrom.Anything).size)
    }

    @Test
    fun `what cannot be read is filtered out by script mask`() = runTest {
        hiddenScripts.value = setOf(TitleScript.Arabic)
        val films = (1L..400L).map { film(it, "Film number $it") }
        catalogue(*films.toTypedArray(), unreadable = (1L..395L).toSet())

        assertEquals((396L..400L).toSet(), deal(PickFrom.Anything).ids.toSet())
    }

    @Test
    fun `Quiblo leads with what is liked, lets in what is popular, and one that is neither`() = runTest {
        catalogue(*(1L..40L).map { film(it, "Film number $it") }.toTypedArray())
        nowInMemory()
        liked(11, 12, 13, 14)
        popular(21, 22)

        val cards = deal(PickFrom.Quiblo)

        val because = PickReason.BecauseOf("low tide")
        assertEquals(
            listOf(because, because, PickReason.PopularNow, because, because, PickReason.SomethingDifferent),
            cards.take(6).map { it.reason },
        )
        assertEquals(listOf(11L, 12L, 21L, 13L, 14L), cards.take(5).ids)
        assertEquals(cards.size, cards.map { it.key }.distinct().size)
    }

    /**
     * The reported case: a television read and scored a whole catalogue while somebody looked at a spinner.
     *
     * A hand comes at once, out of what Home said last, and it is short so that a better one comes soon after.
     */
    @Test
    fun `a deck does not wait for the catalogue to be read`() = runTest {
        val films = (1L..60L).map { film(it, "Film number $it") }
        catalogue(*films.toTypedArray())
        // Hidden since Home was last worked out.
        coEvery { channelDao.visibleIds(any(), any()) } answers { secondArg<List<Long>>().filter { it != 13L } }
        suggestedLastTime(films[10], films[11], films[12])
        popular(21)

        val cards = deal(PickFrom.Quiblo)

        assertEquals(setOf(11L, 12L), cards.filter { it.reason == PickReason.BecauseOf("low tide") }.ids.toSet())
        assertTrue(21L in cards.ids)
        assertEquals(12, cards.size, "a long first hand puts off the real one")
        coVerify(exactly = 0) { recommendations.suggestions(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `drawn from memory, a random deck keeps to the same rules`() = runTest {
        hiddenScripts.value = setOf(TitleScript.Arabic)
        catalogue(
            film(1, "Alpha"),
            film(2, "Bravo"),
            film(3, "Charlie"),
            film(4, "Delta", MediaKind.SERIES),
            film(5, "Echo"),
            unreadable = setOf(5L),
        )
        nowInMemory()
        answeredFor("Bravo")

        assertEquals(setOf(1L, 3L), deal(PickFrom.Anything).ids.toSet())
        assertEquals(listOf(3L), deal(PickFrom.Anything, "Alpha").ids)
        assertEquals(listOf(4L), deal(PickFrom.Anything, kind = MediaKind.SERIES).ids)
    }

    @Test
    fun `drawn from memory, a genre is what it is known as and then what it is filed under`() = runTest {
        catalogue(
            film(1, "Alpha", group = "EN | Drama Movies"),
            film(2, "Bravo", group = "UK - Horror 4K"),
            film(3, "Charlie", group = "Provider Misc"),
            metadataGenres = mapOf(3L to listOf("Science Fiction", "Horror")),
        )
        nowInMemory()

        assertEquals(listOf(3L), deal(PickFrom.OneGenre("Sci-Fi")).ids)
        assertEquals(listOf(3L, 2L), deal(PickFrom.OneGenre("Horror")).ids)
    }

    /** Asked for while the playlist was still arriving, a deck was empty, and stayed so for the evening. */
    @Test
    fun `a deck with nothing in it is not remembered`() {
        repository.rememberDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo, emptyList(), isOver = true)

        assertNull(repository.cachedDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo))
    }

    @Test
    fun `somebody nothing is known about still gets a deck, and it says it was drawn blind`() = runTest {
        catalogue(film(1, "Alpha"), film(2, "Bravo"))

        val cards = deal(PickFrom.Quiblo)

        assertEquals(2, cards.size)
        assertTrue(cards.all { it.reason == PickReason.AtRandom })
    }

    @Test
    fun `a popular title is not dealt when it was seen, is put away, or is the other kind`() = runTest {
        catalogue(film(1, "Alpha"), film(2, "Bravo"))
        answeredFor("Alpha")
        // 9 is in a category this viewer has hidden, so visibleIds never returns it.
        popular(1, 9)
        assertTrue(deal(PickFrom.Quiblo).none { it.reason == PickReason.PopularNow })

        popular(2, kind = MediaKind.SERIES)
        assertTrue(deal(PickFrom.Quiblo).none { it.reason == PickReason.PopularNow })
    }

    @Test
    fun `dealt decks are cached for the evening and cleared on startOver or forgetRefusals`() {
        val alpha = PickCard(film(1, "Alpha"), PickReason.AtRandom)
        repository.rememberDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo, listOf(alpha), isOver = false)

        val cached = repository.cachedDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo)
        assertNotNull(cached)
        assertEquals(listOf(alpha), cached?.cards)

        repository.forgetRefusals(SOURCE_ID, MediaKind.VOD)
        assertNull(repository.cachedDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo))

        repository.rememberDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo, listOf(alpha), isOver = false)
        clock += 13 * 60 * 60 * 1000L
        assertNull(repository.cachedDeck(SOURCE_ID, MediaKind.VOD, PickFrom.Quiblo))
    }

    @Test
    fun `answers are kept in order, taken back from the end, and refusals can be let back in`() = runTest {
        val said = repository.observeAnswers(SOURCE_ID, MediaKind.VOD)
        val (alpha, bravo, charlie) = listOf("Alpha", "Bravo", "Charlie")
            .mapIndexed { index, name -> PickCard(film(index + 1L, name), PickReason.AtRandom) }

        repository.answer(alpha, isWanted = true)
        repository.answer(bravo, isWanted = false)
        repository.answer(charlie, isWanted = false)
        repository.takeBack(SOURCE_ID, MediaKind.VOD)
        assertEquals(listOf(alpha to true, bravo to false), said.first().map { it.card to it.isWanted })

        repository.forgetRefusals(SOURCE_ID, MediaKind.VOD)
        assertEquals(listOf(alpha), said.first().map { it.card })

        repository.startOver(SOURCE_ID, MediaKind.VOD)
        assertTrue(said.first().isEmpty())
    }

    @Test
    fun `one viewer's answers are not the next one's, and last night's are nobody's`() = runTest {
        val said = repository.observeAnswers(SOURCE_ID, MediaKind.VOD)
        repository.answer(PickCard(film(1, "Alpha"), PickReason.AtRandom), isWanted = false)

        viewer.value = Profile(id = 2L, name = "Other")
        assertTrue(said.first().isEmpty())

        viewer.value = Profile(id = 1L, name = "Test")
        assertEquals(1, said.first().size)

        clock += 13 * 60 * 60 * 1000L
        assertTrue(said.first().isEmpty())
    }

    private fun film(id: Long, name: String, kind: MediaKind = MediaKind.VOD, group: String = "Films") = Channel(
        id = id,
        sourceId = SOURCE_ID,
        name = name,
        streamUrl = "https://example.invalid/$id.mp4",
        kind = kind,
        groupTitle = group,
    )

    private companion object {
        const val SOURCE_ID = 1L
        const val NOW = 1_700_000_000_000L
    }
}
