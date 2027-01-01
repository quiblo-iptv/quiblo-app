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
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import dev.quiblo.core.database.entity.ChannelEntity
import dev.quiblo.core.database.entity.ProfileEntity
import dev.quiblo.core.database.entity.SourceEntity
import dev.quiblo.core.database.entity.WatchedTitleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** `FEAT-054`: the table of what was seen, as SQLite has it, and what an upgrade puts in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class WatchedTitlesTest {

    /**
     * Nobody's list starts empty. The films they finished before this version are in the resume points, and the
     * app has called them finished since `BUG-105`.
     */
    @Test
    fun `an upgrade carries over the films that were watched to the end`() {
        val helper = openExportedSchema(27)
        val db = helper.writableDatabase
        db.execSQL("INSERT INTO `profiles` (`id`, `name`, `createdAtEpochMillis`, `isGuest`) VALUES (1, 'Sam', 0, 0)")
        db.resumePoint("finished", position = 95, length = 100)
        db.resumePoint("half", position = 94, length = 100)
        db.resumePoint("no length", position = 95, length = 0)
        db.resumePoint("no name", position = 100, length = 100, title = "")
        // An episode's credits are not a series' credits, and this table does not say which episode is the last.
        db.resumePoint("episode", position = 100, length = 100, kind = "SERIES", series = "'series'")

        MIGRATION_27_28.migrate(db)

        assertEquals(
            listOf("1|7|finished|VOD|A Title|5"),
            db.strings(
                "SELECT `profileId` || '|' || `sourceId` || '|' || `stableKey` || '|' || `kind` || '|' || " +
                    "`title` || '|' || `watchedAtEpochMillis` FROM `watched_titles`",
            ),
        )
        assertEquals(listOf("5"), db.strings("SELECT COUNT(*) FROM `resume_positions`"))
        helper.close()
    }

    @Test
    fun `the list is one viewer's, last seen first, with what the catalogue says of each`() = runTest {
        val db = open()
        val dao = db.watchedTitleDao()
        dao.upsert(seen("old", at = 1, kind = "SERIES"))
        dao.upsert(seen("new", at = 3))
        dao.upsert(seen("dropped", at = 2))
        dao.upsert(seen("theirs", at = 4, profileId = 2))
        db.channelDao().insertAll(listOf(channel("old", addedAt = 50, kind = "SERIES"), channel("new", addedAt = 60)))

        val rows = dao.observeAll(1).first()

        assertEquals(listOf("new", "dropped", "old"), rows.map { it.title.stableKey })
        // A series alone: a film that the provider touched is the same film, so it is not looked up.
        assertEquals(listOf(null, null, 50L), rows.map { it.changedAtEpochMillis })
        db.close()
    }

    @Test
    fun `a viewer who is removed takes their list with them`() = runTest {
        val db = open()
        db.watchedTitleDao().upsert(seen("a", at = 1))
        db.watchedTitleDao().upsert(seen("b", at = 1, profileId = 2))

        db.openHelper.writableDatabase.execSQL("DELETE FROM `profiles` WHERE `id` = 1")

        assertTrue(db.watchedTitleDao().observeAll(1).first().isEmpty())
        assertEquals(1, db.watchedTitleDao().observeAll(2).first().size)
        db.close()
    }

    /** What a title seen on one account is looked for by on another, where the keys mean nothing. */
    @Test
    fun `a title is found again by its name`() = runTest {
        val db = open()
        db.channelDao().insertAll(
            listOf(
                channel("a").copy(name = "Night Ferry (2019)", searchTitle = "night ferry", identityYear = 2019),
                channel("b").copy(name = "Night Ferry", searchTitle = "night ferry", kind = "SERIES"),
                channel("c").copy(name = "ليالي", searchTitle = ""),
            ),
        )

        val found = db.channelDao().findAllBySearchTitles(1, SOURCE_ID, "VOD", listOf("night ferry", ""))

        assertEquals(listOf("a"), found.map { it.channel.stableKey })
        db.close()
    }

    private suspend fun open(): QuibloDatabase {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            QuibloDatabase::class.java,
        ).build()
        db.sourceDao().insert(
            SourceEntity(
                id = SOURCE_ID,
                name = "Panel",
                kind = "XTREAM",
                url = "panel.example.invalid",
                createdAtEpochMillis = 0,
            ),
        )
        listOf(1L, 2L).forEach {
            db.profileDao().insert(ProfileEntity(id = it, name = "Viewer $it", createdAtEpochMillis = 0))
        }
        return db
    }

    private fun seen(key: String, at: Long, profileId: Long = 1, kind: String = "VOD") = WatchedTitleEntity(
        profileId = profileId,
        sourceId = SOURCE_ID,
        stableKey = key,
        kind = kind,
        title = key,
        watchedAtEpochMillis = at,
    )

    private fun channel(key: String, addedAt: Long? = null, kind: String = "VOD") = ChannelEntity(
        sourceId = SOURCE_ID,
        name = key,
        streamUrl = "https://example.invalid/$key",
        kind = kind,
        groupTitle = "Films",
        stableKey = key,
        sortIndex = 0,
        addedAtEpochMillis = addedAt,
    )

    @Suppress("LongParameterList")
    private fun SupportSQLiteDatabase.resumePoint(
        key: String,
        position: Int,
        length: Int,
        title: String = "A Title",
        kind: String = "VOD",
        series: String = "NULL",
    ) = execSQL(
        "INSERT INTO `resume_positions` (`stableKey`, `profileId`, `sourceId`, `kind`, `title`, " +
            "`positionMillis`, `durationMillis`, `updatedAtEpochMillis`, `seriesStableKey`) " +
            "VALUES ('$key', 1, 7, '$kind', '$title', $position, $length, 5, $series)",
    )

    private companion object {
        const val SOURCE_ID = 7L
    }
}
