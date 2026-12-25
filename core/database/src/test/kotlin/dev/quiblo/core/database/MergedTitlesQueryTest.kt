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

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.database.dao.CategoryCount
import dev.quiblo.core.database.dao.ChannelWithFavorite
import dev.quiblo.core.database.entity.CategoryOverrideEntity
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.FavoriteEntity
import dev.quiblo.core.database.entity.ProfileEntity
import dev.quiblo.core.database.entity.SourceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One film listed four times, shown once — and the two ways that can go wrong.
 *
 * A panel that carries a film in SD, HD, FHD and 4K sends four rows with one identity between
 * them. The merge predicate keeps the provider's own first listing of each identity, which is a
 * correlated subquery: a mocked DAO proves none of it, and a predicate that is nearly right
 * returns a plausible list of the wrong rows.
 *
 * The second failure is the expensive one. A row whose title cleans away to nothing carries the
 * blank identity, a hundred unrelated channels share it, and a merge that grouped on it would
 * collapse the lot into one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class MergedTitlesQueryTest {

    private lateinit var db: QuibloDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            QuibloDatabase::class.java,
        ).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun `merging off shows every listing the provider sent`() = runTest {
        seed()

        assertEquals(
            listOf("Dune (2021) SD", "Dune (2021) HD", "Dune (2021) 4K", "Heat (1995)", "؟؟؟", "Unnameable"),
            browse(mergeDuplicates = 0).map { it.channel.name },
        )
    }

    @Test
    fun `merging on keeps the provider's first listing of each title`() = runTest {
        seed()

        assertEquals(
            listOf("Dune (2021) SD", "Heat (1995)", "؟؟؟", "Unnameable"),
            browse(mergeDuplicates = 1).map { it.channel.name },
        )
    }

    /**
     * A film listed once is untouched, and so is a film of the same name from another year.
     *
     * The identity is title *and* year, which is what stops the 1984 Dune and the 2021 one being
     * one film — `014`'s defect, wearing the merge setting.
     */
    @Test
    fun `two films with one title and different years are not one film`() = runTest {
        seed()
        db.channelDao().insertAll(
            listOf(channel(id = 10, name = "Dune (1984)", searchTitle = "dune", identityYear = 1984)),
        )

        assertEquals(1, browse(mergeDuplicates = 1).count { it.channel.name.startsWith("Dune (1984)") })
    }

    /** The blank identity is shared by every unnameable row, and nothing may group on it. */
    @Test
    fun `rows with no computed identity are never merged together`() = runTest {
        seed()

        val merged = browse(mergeDuplicates = 1).map { it.channel.name }
        assertEquals(listOf("؟؟؟", "Unnameable"), merged.filter { it == "؟؟؟" || it == "Unnameable" })
    }

    /** The category counts follow the list, or a shelf says four over a list showing one. */
    @Test
    fun `the category count counts what the list will show`() = runTest {
        seed()

        assertEquals(
            listOf(6),
            counts(mergeDuplicates = 0).map { it.itemCount },
        )
        assertEquals(
            listOf(4),
            counts(mergeDuplicates = 1).map { it.itemCount },
        )
    }

    /**
     * The television's poster grid follows the same merge, or it draws what its count denies.
     *
     * It was the one catalogue read left out of `0.25.0`: the shelf said four because
     * `observeCategoriesByKind` had merged, and the row under it drew six because this had not.
     * The cap is a window function, so the merge has to be inside the window — applied after it,
     * a category whose first rows were four copies of one film would come back as one tile.
     */
    @Test
    fun `the poster grid draws what the category count promised`() = runTest {
        seed()

        assertEquals(
            listOf("Dune (2021) SD", "Dune (2021) HD", "Dune (2021) 4K", "Heat (1995)", "؟؟؟", "Unnameable"),
            categoryRows(mergeDuplicates = 0).map { it.channel.name },
        )
        assertEquals(
            listOf("Dune (2021) SD", "Heat (1995)", "؟؟؟", "Unnameable"),
            categoryRows(mergeDuplicates = 1).map { it.channel.name },
        )
    }

    /**
     * BUG-080: the listing that stands for a title is the first this viewer may see, not the first
     * there is.
     *
     * It was picked before any filter ran, so whatever removed that one row removed the title.
     */
    @Test
    fun `a title whose first listing is in a hidden category is shown by its next one`() = runTest {
        seedCategories()
        hide("SD")

        assertEquals(listOf("Dune HD", "Heat 4K"), browse(mergeDuplicates = 1).names())
        assertEquals(listOf("Dune HD", "Heat 4K"), categoryRows(mergeDuplicates = 1).names())
        assertEquals(listOf("Dune HD"), search("dune").names())
        assertEquals(listOf("Dune HD", "Heat 4K"), recentlyAdded().names().sorted())
    }

    @Test
    fun `a favourite is found though it is not the title's first listing`() = runTest {
        seedCategories()
        db.favoriteDao().add(FavoriteEntity(SOURCE_ID, "key-3", favoritedAtEpochMillis = 0L, profileId = PROFILE_ID))

        assertEquals(listOf("Dune 4K"), browse(mergeDuplicates = 1, favoritesOnly = 1).names())
    }

    @Test
    fun `a search that only a later listing answers finds it`() = runTest {
        seedCategories()

        assertEquals(listOf("Dune 4K", "Heat 4K"), search("4K").names())
        assertEquals(listOf("Dune 4K", "Heat 4K"), browse(mergeDuplicates = 1, query = "4K").names())
    }

    @Test
    fun `a title whose first listing is in a hidden script is shown by its next one`() = runTest {
        seedCategories()

        assertEquals(
            listOf("Dune HD", "Heat 4K"),
            browse(mergeDuplicates = 1, hiddenMask = TitleScript.Arabic.bit).names(),
        )
    }

    /**
     * The counts follow the list as the hiding does, and a hidden category still counts something:
     * one that counted nothing would leave the screen it is shown again from.
     */
    @Test
    fun `a hidden category's titles are counted where they are shown, and it keeps its own`() = runTest {
        seedCategories()
        assertEquals(mapOf("SD" to 1, "4K" to 1), mergedCounts())

        hide("SD")

        assertEquals(mapOf("SD" to 1, "HD" to 1, "4K" to 1), mergedCounts())
    }

    private fun List<ChannelWithFavorite>.names() = map { it.channel.name }

    /** A category with nothing to show is not offered, and the copy that stands for a film is one that is shown. */
    @Test
    fun `titles in a hidden writing system are not counted`() = runTest {
        seedCategories()
        val arabic = TitleScript.Arabic.bit

        assertEquals(mapOf("HD" to 1, "4K" to 2), countsWithout(arabic, mergeDuplicates = 0))
        assertEquals(mapOf("HD" to 1, "4K" to 1), countsWithout(arabic, mergeDuplicates = 1))
    }

    private suspend fun countsWithout(hiddenMask: Int, mergeDuplicates: Int): Map<String, Int> =
        counts(mergeDuplicates, hiddenMask).associate { it.groupTitle to it.itemCount }

    private suspend fun mergedCounts(): Map<String, Int> = countsWithout(hiddenMask = 0, mergeDuplicates = 1)

    private suspend fun counts(mergeDuplicates: Int, hiddenMask: Int = 0): List<CategoryCount> =
        db.channelDao().observeCategoriesByKind(
            profileId = PROFILE_ID,
            sourceId = SOURCE_ID,
            kind = "VOD",
            mergeDuplicates = mergeDuplicates,
            hiddenMask = hiddenMask,
            unknownMask = SCRIPT_MASK_UNKNOWN,
        ).first()

    private suspend fun hide(category: String) = db.categoryOverrideDao().upsert(
        CategoryOverrideEntity(profileId = PROFILE_ID, kind = "VOD", originalTitle = category, isHidden = true),
    )

    private suspend fun search(query: String) = db.channelDao().search(
        profileId = PROFILE_ID,
        sourceId = SOURCE_ID,
        kind = "VOD",
        query = query,
        limit = 40,
        includeHidden = false,
        mergeDuplicates = 1,
        hiddenMask = 0,
        unknownMask = SCRIPT_MASK_UNKNOWN,
    )

    private suspend fun recentlyAdded() = db.channelDao().observeRecentlyAdded(
        profileId = PROFILE_ID,
        sourceId = SOURCE_ID,
        sinceEpochMillis = 0L,
        limit = 40,
        mergeDuplicates = 1,
        hiddenMask = 0,
        unknownMask = SCRIPT_MASK_UNKNOWN,
    ).first()

    /** One film in three categories, the first of them with an Arabic note, and one in the last alone. */
    private suspend fun seedCategories() {
        db.sourceDao().insert(SOURCE)
        db.profileDao().insert(ProfileEntity(id = PROFILE_ID, name = "Someone", createdAtEpochMillis = 0L))
        val latin = TitleScript.Latin.bit
        db.channelDao().insertAll(
            listOf(
                channel(id = 1, name = "Dune SD مترجم", searchTitle = "dune")
                    .copy(groupTitle = "SD", scriptMask = latin or TitleScript.Arabic.bit),
                channel(id = 2, name = "Dune HD", searchTitle = "dune").copy(groupTitle = "HD", scriptMask = latin),
                channel(id = 3, name = "Dune 4K", searchTitle = "dune").copy(groupTitle = "4K", scriptMask = latin),
                channel(id = 4, name = "Heat 4K", searchTitle = "heat").copy(groupTitle = "4K", scriptMask = latin),
            ).map { it.copy(addedAtEpochMillis = 1L) },
        )
    }

    private suspend fun categoryRows(mergeDuplicates: Int) = db.channelDao().observeCategoryRows(
        profileId = 1L,
        sourceId = SOURCE_ID,
        kind = "VOD",
        query = "",
        perCategory = 40,
        mergeDuplicates = mergeDuplicates,
        hiddenMask = 0,
        unknownMask = SCRIPT_MASK_UNKNOWN,
    ).first()

    private suspend fun browse(
        mergeDuplicates: Int,
        query: String = "",
        favoritesOnly: Int = 0,
        hiddenMask: Int = 0,
    ) = db.channelDao().observeBrowse(
        profileId = PROFILE_ID,
        sourceId = SOURCE_ID,
        kind = "VOD",
        groupTitle = null,
        query = query,
        favoritesOnly = favoritesOnly,
        includeHiddenCategories = 0,
        mergeDuplicates = mergeDuplicates,
        hiddenMask = hiddenMask,
        unknownMask = SCRIPT_MASK_UNKNOWN,
    ).first()

    private suspend fun seed() {
        db.sourceDao().insert(SOURCE)
        db.channelDao().insertAll(
            listOf(
                channel(id = 1, name = "Dune (2021) SD", searchTitle = "dune", identityYear = 2021),
                channel(id = 2, name = "Dune (2021) HD", searchTitle = "dune", identityYear = 2021),
                channel(id = 3, name = "Dune (2021) 4K", searchTitle = "dune", identityYear = 2021),
                channel(id = 4, name = "Heat (1995)", searchTitle = "heat", identityYear = 1995),
                // Two rows that cleaned away to nothing. They share the blank identity and must
                // still be two rows.
                channel(id = 5, name = "؟؟؟", searchTitle = ""),
                channel(id = 6, name = "Unnameable", searchTitle = ""),
            ),
        )
    }

    private fun channel(
        id: Long,
        name: String,
        searchTitle: String,
        identityYear: Int = 0,
    ) = ChannelEntity(
        id = id,
        sourceId = SOURCE_ID,
        name = name,
        streamUrl = "https://example.invalid/$id",
        kind = "VOD",
        groupTitle = "Everything",
        stableKey = "key-$id",
        sortIndex = id.toInt(),
        searchTitle = searchTitle,
        identityYear = identityYear,
    )

    private companion object {
        const val SOURCE_ID = 11L
        const val PROFILE_ID = 1L

        val SOURCE = SourceEntity(
            id = SOURCE_ID,
            name = "A panel",
            kind = "XTREAM",
            url = "https://example.invalid",
            createdAtEpochMillis = 0L,
        )
    }
}
