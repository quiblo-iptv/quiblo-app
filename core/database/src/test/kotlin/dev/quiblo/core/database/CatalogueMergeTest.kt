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
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.FavoriteEntity
import dev.quiblo.core.database.entity.ProfileEntity
import dev.quiblo.core.database.entity.ResumePositionEntity
import dev.quiblo.core.database.entity.SourceEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a scheduled sync does to a catalogue somebody is not watching.
 *
 * The refresh a person presses replaces the whole source, which gives every channel a new id. That
 * is tolerable while they are looking at it. Doing it every four days, unattended, is not: the
 * arrival dates the recently-added row is built from are destroyed with the ids — and on an M3U
 * playlist the provider supplies no date at all, so the only date there has ever been is when
 * *we* first saw the title. A rebuild would declare the whole catalogue new, every four days,
 * forever.
 *
 * Run by SQLite rather than reasoned about, for the reason [MigrationTest] gives: a merge that is
 * nearly right leaves a plausible catalogue of subtly wrong rows, which nobody can tell from a
 * correct one by looking.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class CatalogueMergeTest {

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
    fun `a title the provider still carries keeps its id`() = runTest {
        seed()
        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1", name = "Dune (2021) 4K")), NOW)

        val row = db.channelDao().findByStableKey(SOURCE_ID, "key-1")

        assertEquals(1L, row?.id)
        // The mutable half is rewritten: this is still a sync.
        assertEquals("Dune (2021) 4K", row?.name)
    }

    @Test
    fun `and the date it first appeared, when the provider supplies none`() = runTest {
        seed()
        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1", addedAt = null)), NOW)

        assertEquals(FIRST_SEEN, db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
    }

    /**
     * The whole reason an M3U playlist has a recently-added row at all.
     *
     * The provider dates nothing, so a title that has never been seen before is dated now — and a
     * title that was here last time keeps the date it was first seen. Get this wrong in either
     * direction and the row is either always empty or always the entire catalogue.
     */
    @Test
    fun `a title that has just arrived is dated now`() = runTest {
        seed()
        db.channelDao().mergeForSource(
            SOURCE_ID,
            listOf(arriving("key-1", addedAt = null), arriving("key-new", addedAt = null)),
            NOW,
        )

        assertEquals(FIRST_SEEN, db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
        assertEquals(NOW, db.channelDao().findByStableKey(SOURCE_ID, "key-new")?.addedAtEpochMillis)
    }

    /** BUG-118: the second launch dated everything, and *Recently added* was the whole playlist. */
    @Test
    fun `what was there on the first day is not new on the second`() = runTest {
        seed()
        val playlist = listOf(arriving("key-1", addedAt = null), arriving("key-2", addedAt = null))
        db.channelDao().replaceForSource(SOURCE_ID, playlist)

        db.channelDao().mergeForSource(SOURCE_ID, playlist + arriving("key-new", addedAt = null), NOW)

        assertNull(db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
        assertEquals(NOW, db.channelDao().findByStableKey(SOURCE_ID, "key-new")?.addedAtEpochMillis)
    }

    @Test
    fun `nor are the films whose list could not be read on the first day`() = runTest {
        seed()
        db.channelDao().replaceForSource(SOURCE_ID, listOf(arriving("channel", addedAt = null).copy(kind = "LIVE")))

        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1", addedAt = null)), NOW)

        assertNull(db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
    }

    @Test
    fun `the provider's own date wins over both`() = runTest {
        seed()
        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1", addedAt = PROVIDER_DATE)), NOW)

        assertEquals(PROVIDER_DATE, db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
    }

    @Test
    fun `a title the provider has dropped is removed`() = runTest {
        seed()
        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1")), NOW)

        // A catalogue that only ever grows is not a catalogue: a viewer would keep meeting titles
        // their provider stopped carrying, and pressing one plays nothing.
        assertNull(db.channelDao().findByStableKey(SOURCE_ID, "key-2"))
        assertNotNull(db.channelDao().findByStableKey(SOURCE_ID, "key-1"))
    }

    /**
     * A film missing from a list that never arrived has not been dropped (`BUG-071`).
     *
     * This runs on every launch, so one slow minute at the provider used to be the whole film
     * catalogue gone by the time the splash cleared.
     */
    @Test
    fun `nothing is removed of a kind the provider failed to answer about`() = runTest {
        seed()
        val live = arriving("live-1", name = "News").copy(kind = "LIVE")

        db.channelDao().mergeForSource(SOURCE_ID, listOf(live), NOW, unreadKinds = setOf("VOD"))

        assertEquals(1L, db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.id)
        assertNotNull(db.channelDao().findByStableKey(SOURCE_ID, "key-2"))
        assertNotNull(db.channelDao().findByStableKey(SOURCE_ID, "live-1"))
    }

    @Test
    fun `and neither does a refresh somebody pressed`() = runTest {
        seed()
        db.channelDao().insertAll(listOf(arriving("live-old").copy(kind = "LIVE")))
        val live = arriving("live-1", name = "News").copy(kind = "LIVE")

        db.channelDao().replaceForSource(SOURCE_ID, listOf(live), unreadKinds = setOf("VOD"))

        assertNotNull(db.channelDao().findByStableKey(SOURCE_ID, "key-1"))
        assertNull(db.channelDao().findByStableKey(SOURCE_ID, "live-old"))
        assertEquals(3, db.channelDao().countForSource(SOURCE_ID))
    }

    @Test
    fun `a refresh that read everything replaces everything`() = runTest {
        seed()

        db.channelDao().replaceForSource(SOURCE_ID, listOf(arriving("key-3")))

        assertEquals(1, db.channelDao().countForSource(SOURCE_ID))
    }

    /**
     * And the promise every refresh has always made, kept by a path that never deletes.
     *
     * Favourites and resume points are keyed by the provider's stable identity precisely so they
     * survive a rebuild. This asserts it for the merge as well, because "it survives the other
     * path" is not evidence about this one.
     */
    @Test
    fun `a favourite and a resume point survive it`() = runTest {
        seed()
        db.profileDao().insert(ProfileEntity(id = PROFILE_ID, name = "A viewer", createdAtEpochMillis = 0))
        db.favoriteDao().add(
            FavoriteEntity(
                profileId = PROFILE_ID,
                sourceId = SOURCE_ID,
                stableKey = "key-1",
                favoritedAtEpochMillis = 5,
            ),
        )
        db.resumePositionDao().upsert(
            ResumePositionEntity(
                stableKey = "key-1",
                profileId = PROFILE_ID,
                positionMillis = 90_000,
                updatedAtEpochMillis = 5,
                sourceId = SOURCE_ID,
                kind = "VOD",
                title = "Dune",
            ),
        )

        db.channelDao().mergeForSource(SOURCE_ID, listOf(arriving("key-1")), NOW)

        assertEquals(true, db.favoriteDao().isFavorite(PROFILE_ID, SOURCE_ID, "key-1"))
        assertEquals(90_000L, db.resumePositionDao().find(PROFILE_ID, SOURCE_ID, "key-1")?.positionMillis)
        // And it is this account's: the next one has a key-1 of its own (`BUG-073`).
        assertNull(db.resumePositionDao().find(PROFILE_ID, SOURCE_ID + 1, "key-1"))
    }

    @Test
    fun `a first sync of an empty source inserts everything`() = runTest {
        db.sourceDao().insert(
            SourceEntity(
                id = SOURCE_ID,
                name = "A panel",
                kind = "M3U",
                url = "http://host.invalid",
                createdAtEpochMillis = 0,
            ),
        )

        db.channelDao().mergeForSource(SOURCE_ID, (1..3).map { arriving("key-$it", addedAt = null) }, NOW)

        assertEquals(3, db.channelDao().countForSource(SOURCE_ID))
    }

    /**
     * What lets the app ask on every launch rather than every four days.
     *
     * The merge used to rewrite every row it was handed. That is a rewrite of the whole table and
     * of every index on it to record that nothing happened, and every write to this table re-runs
     * every catalogue query on screen — so a launch that found nothing new would have redrawn the
     * app it had just opened.
     */
    @Test
    fun `a provider with nothing new costs no write at all`() = runTest {
        seed()
        val same = listOf(arriving("key-1", sortIndex = 1), arriving("key-2", sortIndex = 2))

        assertEquals(0, db.channelDao().mergeForSource(SOURCE_ID, same, NOW))
    }

    @Test
    fun `one new title costs one row`() = runTest {
        seed()
        val grown = listOf(
            arriving("key-1", sortIndex = 1),
            arriving("key-2", sortIndex = 2),
            arriving("key-new", sortIndex = 3),
        )

        assertEquals(1, db.channelDao().mergeForSource(SOURCE_ID, grown, NOW))
        assertEquals(3, db.channelDao().countForSource(SOURCE_ID))
    }

    /**
     * A series that gained an episode: the same row, with a later date from the provider.
     *
     * This is the case the launch sync exists for, so it is asserted rather than assumed — a diff
     * that compared identities and not contents would call this row unchanged.
     */
    @Test
    fun `a title the provider has re-dated is written, and only that one`() = runTest {
        seed()
        val updated = listOf(
            arriving("key-1", sortIndex = 1, addedAt = PROVIDER_DATE),
            arriving("key-2", sortIndex = 2),
        )

        assertEquals(1, db.channelDao().mergeForSource(SOURCE_ID, updated, NOW))
        assertEquals(PROVIDER_DATE, db.channelDao().findByStableKey(SOURCE_ID, "key-1")?.addedAtEpochMillis)
    }

    /**
     * Two qualities of one channel under one guide id share a stable key (`BUG-075`).
     *
     * This used to assert that they fold onto one row, the later listing winning. A refresh
     * somebody presses stores both, so what a viewer saw depended on which of the two ran last.
     */
    @Test
    fun `a key the provider lists twice is two rows, and then stays put`() = runTest {
        seed()
        val twice = listOf(
            arriving("key-1", name = "Channel HD", sortIndex = 1),
            arriving("key-1", name = "Channel FHD", sortIndex = 2),
            arriving("key-2", sortIndex = 2),
        )

        assertEquals(2, db.channelDao().mergeForSource(SOURCE_ID, twice, NOW))
        assertEquals(listOf("Channel HD", "Channel FHD"), listings("key-1").map { it.name })
        assertEquals("the stored row was replaced", 1L, listings("key-1").first().id)

        assertEquals(0, db.channelDao().mergeForSource(SOURCE_ID, twice, NOW))
    }

    /** The fault as a viewer met it: the addresses in a playlist expire, and only one was renewed. */
    @Test
    fun `every quality of a channel gets its new address`() = runTest {
        seed()
        fun playlist(token: String) = listOf("HD", "FHD", "4K").mapIndexed { index, quality ->
            arriving("key-1", name = quality, sortIndex = index)
                .copy(streamUrl = "http://host.invalid/$quality?token=$token")
        }
        db.channelDao().replaceForSource(SOURCE_ID, playlist("old"))
        val ids = listings("key-1").map { it.id }

        db.channelDao().mergeForSource(SOURCE_ID, playlist("new"), NOW)

        assertEquals(playlist("new").map { it.streamUrl }, listings("key-1").map { it.streamUrl })
        assertEquals(ids, listings("key-1").map { it.id })
    }

    @Test
    fun `a quality the provider stops listing goes, and the others stay`() = runTest {
        seed()
        val both = listOf(arriving("key-1", name = "HD", sortIndex = 0), arriving("key-1", name = "FHD", sortIndex = 1))
        db.channelDao().replaceForSource(SOURCE_ID, both)

        db.channelDao().mergeForSource(SOURCE_ID, both.take(1), NOW)

        assertEquals(listOf("HD"), listings("key-1").map { it.name })
    }

    /** Every stored row of [stableKey], in the provider's order. */
    private suspend fun listings(stableKey: String): List<ChannelEntity> {
        val ids = db.channelDao().identitiesForSource(SOURCE_ID).filter { it.stableKey == stableKey }.map { it.id }
        return db.channelDao().rowsByIds(ids).sortedBy { it.sortIndex }
    }

    private suspend fun seed() {
        db.sourceDao().insert(
            SourceEntity(
                id = SOURCE_ID,
                name = "A panel",
                kind = "M3U",
                url = "http://host.invalid",
                createdAtEpochMillis = 0,
            ),
        )
        db.channelDao().insertAll(
            listOf(
                stored(id = 1, stableKey = "key-1"),
                stored(id = 2, stableKey = "key-2"),
            ),
        )
    }

    private fun stored(id: Long, stableKey: String) = ChannelEntity(
        id = id,
        sourceId = SOURCE_ID,
        name = "Dune",
        streamUrl = "http://host.invalid/$stableKey",
        kind = "VOD",
        groupTitle = "Films",
        stableKey = stableKey,
        sortIndex = id.toInt(),
        addedAtEpochMillis = FIRST_SEEN,
    )

    /** A row as a parser hands it over: no id, and whatever date the provider sent. */
    private fun arriving(
        stableKey: String,
        name: String = "Dune",
        addedAt: Long? = null,
        sortIndex: Int = 0,
    ) = ChannelEntity(
        sourceId = SOURCE_ID,
        name = name,
        streamUrl = "http://host.invalid/$stableKey",
        kind = "VOD",
        groupTitle = "Films",
        stableKey = stableKey,
        sortIndex = sortIndex,
        addedAtEpochMillis = addedAt,
    )

    private companion object {
        const val SOURCE_ID = 1L
        const val PROFILE_ID = 7L
        const val FIRST_SEEN = 1_000L
        const val PROVIDER_DATE = 2_000L
        const val NOW = 9_000L
    }
}
