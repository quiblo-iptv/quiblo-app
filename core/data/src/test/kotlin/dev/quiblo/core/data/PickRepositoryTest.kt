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
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** What the deck may and may not hold, and what it remembers (`FEAT-055`). */
class PickRepositoryTest {

    private val channelDao: ChannelDao = mockk()
    private val channels: ChannelRepository = mockk()
    private val recommendations: RecommendationRepository = mockk()
    private val popularTitles: PopularTitlesRepository = mockk()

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
        matchDispatcher = Dispatchers.Unconfined,
        random = Random(seed = 7),
        now = { clock },
    )

    /** Titles the provider lists, and nothing said about any of them. */
    private fun catalogue(vararg films: Channel, unreadable: Set<Long> = emptySet()) {
        coEvery { channelDao.titlesForMetadata(SOURCE_ID, includeHidden = false, profileId = any()) } returns
            films.map { ChannelTitle(id = it.id, name = it.name, kind = it.kind.name, groupTitle = it.groupTitle) }
        coEvery { channels.channelsByIds(any()) } answers {
            val wanted = firstArg<List<Long>>()
            films.filter { it.id in wanted && it.id !in unreadable }
        }
        answeredFor()
        liked()
        popular()
    }

    private fun answeredFor(vararg titles: String) {
        coEvery { recommendations.settled(SOURCE_ID) } returns
            SettledTitles(titles.map { titleKeyOf(MediaKind.VOD, it) })
    }

    private fun liked(vararg ids: Long) {
        coEvery { recommendations.suggestions(any(), any(), any(), any(), any()) } returns
            ids.map { Suggestion(it, MediaKind.VOD, "low tide") }
    }

    private fun popular(vararg ids: Long, kind: MediaKind = MediaKind.VOD) {
        coEvery { popularTitles.popular(SOURCE_ID) } returns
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
    fun `a category deck holds that category and says so`() = runTest {
        catalogue(film(1, "Alpha", group = "Drama"), film(2, "Bravo", group = "Comedy"))

        val cards = deal(PickFrom.OneCategory("Comedy"))

        assertEquals(listOf(2L), cards.ids)
        assertEquals(PickReason.FromCategory("Comedy"), cards.single().reason)
    }

    @Test
    fun `one film in three qualities is one card`() = runTest {
        catalogue(film(1, "Alpha (2020)"), film(2, "Alpha (2020) 4K"), film(3, "Alpha (2020) 1080p"))

        assertEquals(1, deal(PickFrom.Anything).size)
    }

    /** A hidden writing system comes back as nothing, and on some playlists that is most of them. */
    @Test
    fun `what cannot be read is passed over, however much of it there is`() = runTest {
        val films = (1L..400L).map { film(it, "Film number $it") }
        catalogue(*films.toTypedArray(), unreadable = (1L..395L).toSet())

        assertEquals((396L..400L).toSet(), deal(PickFrom.Anything).ids.toSet())
    }

    @Test
    fun `Quiblo leads with what is liked, lets in what is popular, and one that is neither`() = runTest {
        catalogue(*(1L..40L).map { film(it, "Film number $it") }.toTypedArray())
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
        // 9 is in a category this viewer has hidden, so the catalogue was never told of it.
        popular(1, 9)
        assertTrue(deal(PickFrom.Quiblo).none { it.reason == PickReason.PopularNow })

        popular(2, kind = MediaKind.SERIES)
        assertTrue(deal(PickFrom.Quiblo).none { it.reason == PickReason.PopularNow })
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
