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

package dev.quiblo.core.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.entity.CategoryOverrideEntity
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.FavoriteEntity
import dev.quiblo.core.database.entity.ProfileEntity
import dev.quiblo.core.database.entity.SourceEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The browse query exists twice, and this is what stops the two drifting apart.
 *
 * Room cannot return both a `Flow<List<…>>` and a `PagingSource` from one declaration, and both
 * shapes are genuinely wanted: a flat grid must not read a catalogue to draw a screenful, and the
 * television's poster grid groups its whole answer into rows and so cannot take a paged list at
 * all. So the predicates are written out twice.
 *
 * A predicate added to one and forgotten in the other is not a build failure and not a crash. It
 * is one app hiding a writing system the other does not, or a favourites filter that works on a
 * phone and not on a television — differences nobody sees until somebody reports the wrong list.
 * Asserting the two answers are the same list, over a fixture that exercises every predicate, is
 * cheaper than remembering.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class PagedBrowseMatchesUnpagedTest {

    private lateinit var db: QuibloDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            QuibloDatabase::class.java,
        ).build()
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun `the two queries answer the same, with nothing filtered`() = runTest {
        seed()
        assertSameAnswer()
    }

    @Test
    fun `the two queries answer the same when a category is chosen`() = runTest {
        seed()
        assertSameAnswer(groupTitle = "Drama")
    }

    @Test
    fun `the two queries answer the same for a search term`() = runTest {
        seed()
        assertSameAnswer(query = "Dune")
    }

    @Test
    fun `the two queries answer the same when a writing system is hidden`() = runTest {
        seed()
        assertSameAnswer(hiddenMask = TitleScript.Arabic.bit)
    }

    @Test
    fun `the two queries answer the same for favourites only`() = runTest {
        seed()
        db.favoriteDao().add(
            FavoriteEntity(
                profileId = PROFILE_ID,
                sourceId = SOURCE_ID,
                stableKey = "key-2",
                favoritedAtEpochMillis = 0L,
            ),
        )

        assertSameAnswer(favoritesOnly = 1)
    }

    /**
     * A row with no computed mask reaches both, and reaches them the same way.
     *
     * Both queries deliberately let these through — an unknown mask has every bit set, so
     * filtering on it would hide the whole catalogue — and Kotlin decides afterwards. If only one
     * of them did, a catalogue mid-backfill would show different lists on the two apps.
     */
    @Test
    fun `an uncomputed row reaches both queries`() = runTest {
        seed()
        db.channelDao().insertAll(
            listOf(channel(id = 90, name = "Older row", scriptMask = SCRIPT_MASK_UNKNOWN)),
        )

        assertSameAnswer(hiddenMask = TitleScript.Arabic.bit)
    }

    /**
     * The merge predicate is on both queries or on neither.
     *
     * It is the newest reason the two can drift: a predicate added to the flow and forgotten on
     * the pager would show a phone one row per title and a television four, from the same setting.
     */
    @Test
    fun `merging duplicates gives the same answer paged and unpaged`() = runTest {
        seed()

        assertSameAnswer(mergeDuplicates = 1)
    }

    /** One title in three listings, so every filter has a first listing to take away (`BUG-080`). */
    @Test
    fun `merging gives the same answer when a filter takes the first listing`() = runTest {
        seed()
        db.channelDao().insertAll(
            listOf("Adult" to TitleScript.Latin, "Crime" to TitleScript.Arabic, "Drama" to TitleScript.Latin)
                .mapIndexed { index, (category, script) ->
                    channel(id = 20L + index, name = "Ran $index", category = category, scriptMask = script.bit)
                        .copy(searchTitle = "ran")
                },
        )
        db.favoriteDao().add(FavoriteEntity(SOURCE_ID, "key-22", favoritedAtEpochMillis = 0L, profileId = PROFILE_ID))

        assertSameAnswer(mergeDuplicates = 1)
        assertSameAnswer(mergeDuplicates = 1, hiddenMask = TitleScript.Arabic.bit)
        assertSameAnswer(mergeDuplicates = 1, favoritesOnly = 1)
        assertSameAnswer(mergeDuplicates = 1, query = "Ran 2")
    }

    @Suppress("LongParameterList")
    private suspend fun assertSameAnswer(
        groupTitle: String? = null,
        query: String = "",
        favoritesOnly: Int = 0,
        hiddenMask: Int = 0,
        mergeDuplicates: Int = 0,
    ) {
        val unpaged = db.channelDao().observeBrowse(
            profileId = PROFILE_ID,
            sourceId = SOURCE_ID,
            kind = "VOD",
            groupTitle = groupTitle,
            query = query,
            favoritesOnly = favoritesOnly,
            includeHiddenCategories = 0,
            mergeDuplicates = mergeDuplicates,
            hiddenMask = hiddenMask,
            unknownMask = SCRIPT_MASK_UNKNOWN,
        ).first()

        val source = db.channelDao().pagedBrowse(
            profileId = PROFILE_ID,
            sourceId = SOURCE_ID,
            kind = "VOD",
            groupTitle = groupTitle,
            query = query,
            favoritesOnly = favoritesOnly,
            includeHiddenCategories = 0,
            mergeDuplicates = mergeDuplicates,
            hiddenMask = hiddenMask,
            unknownMask = SCRIPT_MASK_UNKNOWN,
        )
        val paged = source.everything()

        assertEquals(unpaged.map { it.channel.id to it.isFavorite }, paged.map { it.channel.id to it.isFavorite })

        // The third of them, which is read by everybody who is not looking at their favourites.
        if (favoritesOnly == 0) {
            val catalogue = catalogue(groupTitle, query, mergeDuplicates, hiddenMask).everything()
            assertEquals(unpaged.map { it.channel.id }, catalogue.map { it.channel.id })
        }
    }

    private fun catalogue(
        groupTitle: String? = null,
        query: String = "",
        mergeDuplicates: Int = 0,
        hiddenMask: Int = 0,
    ) = db.channelDao().pagedCatalogue(
        profileId = PROFILE_ID,
        sourceId = SOURCE_ID,
        kind = "VOD",
        groupTitle = groupTitle,
        query = query,
        mergeDuplicates = mergeDuplicates,
        hiddenMask = hiddenMask,
        unknownMask = SCRIPT_MASK_UNKNOWN,
    )

    /**
     * One page bigger than the fixture, so the whole answer is in it and the comparison is about the
     * predicates rather than about where a page happens to end.
     */
    private suspend fun PagingSource<Int, ChannelWithFavorite>.everything(): List<ChannelWithFavorite> {
        val page = load(PagingSource.LoadParams.Refresh(key = null, loadSize = PAGE, placeholdersEnabled = false))
        return (page as PagingSource.LoadResult.Page<Int, ChannelWithFavorite>).data
    }

    /**
     * A heart does not have the list read again under the person who pressed it (`BUG-147`).
     *
     * Told apart from a slow answer by the other query, which does ask about favourites and does have to be read
     * again: once that one knows, this one would.
     */
    @Test
    fun `pressing a heart leaves the pages of a catalogue as they are`() = runTest {
        seed()
        val catalogue = catalogue()
        val favourites = db.channelDao().pagedBrowse(
            profileId = PROFILE_ID,
            sourceId = SOURCE_ID,
            kind = "VOD",
            groupTitle = null,
            query = "",
            favoritesOnly = 1,
            includeHiddenCategories = 1,
            mergeDuplicates = 0,
            hiddenMask = 0,
            unknownMask = SCRIPT_MASK_UNKNOWN,
        )
        catalogue.everything()
        favourites.everything()
        val isOutOfDate = CompletableDeferred<Unit>()
        favourites.registerInvalidatedCallback { isOutOfDate.complete(Unit) }

        db.favoriteDao().add(FavoriteEntity(SOURCE_ID, "key-2", favoritedAtEpochMillis = 0L, profileId = PROFILE_ID))
        isOutOfDate.await()

        assertFalse(catalogue.invalid)
    }

    @Test
    fun `favourites are counted by kind, and one viewer's at a time`() = runTest {
        seed()
        db.profileDao().insert(ProfileEntity(id = 2L, name = "Somebody else", createdAtEpochMillis = 0L))
        db.channelDao().insertAll(listOf(channel(id = 30, name = "News").copy(kind = "LIVE")))
        // The third is no longer in the playlist, and nobody can be shown it.
        listOf("key-2", "key-5", "gone", "key-30").forEach { title ->
            db.favoriteDao().add(FavoriteEntity(SOURCE_ID, title, favoritedAtEpochMillis = 0L, profileId = PROFILE_ID))
        }
        db.favoriteDao().add(FavoriteEntity(SOURCE_ID, "key-3", favoritedAtEpochMillis = 0L, profileId = 2L))

        assertEquals(1, db.channelDao().observeFavoriteCount(PROFILE_ID, SOURCE_ID, "LIVE").first())
        assertEquals(2, db.channelDao().observeFavoriteCount(PROFILE_ID, SOURCE_ID, "VOD").first())
    }

    private suspend fun seed() {
        db.sourceDao().insert(
            SourceEntity(
                id = SOURCE_ID,
                name = "A panel",
                kind = "XTREAM",
                url = "https://example.invalid",
                createdAtEpochMillis = 0L,
            ),
        )
        db.profileDao().insert(
            ProfileEntity(
                id = PROFILE_ID,
                name = "Someone",
                createdAtEpochMillis = 0L,
            ),
        )
        db.channelDao().insertAll(
            listOf(
                channel(id = 1, name = "Dune (1984)", category = "Drama"),
                channel(id = 2, name = "Dune (2021)", category = "Drama"),
                channel(id = 3, name = "Heat", category = "Crime"),
                channel(id = 4, name = "مسلسل الاختيار", category = "Crime", scriptMask = TitleScript.Arabic.bit),
                channel(id = 5, name = "Hidden shelf", category = "Adult"),
            ),
        )
        db.categoryOverrideDao().upsert(
            CategoryOverrideEntity(
                profileId = PROFILE_ID,
                kind = "VOD",
                originalTitle = "Adult",
                isHidden = true,
            ),
        )
    }

    private fun channel(
        id: Long,
        name: String,
        category: String = "Everything",
        scriptMask: Int = TitleScript.Latin.bit,
    ) = ChannelEntity(
        id = id,
        sourceId = SOURCE_ID,
        name = name,
        streamUrl = "https://example.invalid/$id",
        kind = "VOD",
        groupTitle = category,
        stableKey = "key-$id",
        sortIndex = id.toInt(),
        scriptMask = scriptMask,
    )

    private companion object {
        const val SOURCE_ID = 7L
        const val PROFILE_ID = 1L

        /** Larger than the fixture, so a page boundary is never what the assertion is about. */
        const val PAGE = 50
    }
}
