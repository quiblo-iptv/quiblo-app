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

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `BUG-073`: where each row goes when what a viewer did is filed under the account it was done on.
 *
 * Two sources, because one is what hid the fault: with a single account the title's own number was
 * enough to tell every film apart.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK])
class PerSourceHistoryMigrationTest {

    private val helper: SupportSQLiteOpenHelper = openExportedSchema(26)
    private lateinit var db: SupportSQLiteDatabase

    @Before
    fun seed() {
        db = helper.writableDatabase
        listOf(FIRST, SECOND).forEach { id ->
            db.execSQL(
                "INSERT INTO `sources` (`id`, `name`, `kind`, `url`, `createdAtEpochMillis`) " +
                    "VALUES ($id, 'Panel $id', 'XTREAM', 'panel-$id.example.invalid', $id)",
            )
        }
        db.execSQL("INSERT INTO `profiles` (`id`, `name`, `createdAtEpochMillis`, `isGuest`) VALUES (1, 'Sam', 0, 0)")
    }

    @After
    fun close() = helper.close()

    @Test
    fun `a resume point stays with the account it was made on`() {
        addResumePoint("film-42", sourceId = SECOND, position = 754_000)

        MIGRATION_26_27.migrate(db)

        assertEquals(
            listOf("$SECOND|754000|A Title"),
            db.strings("SELECT `sourceId` || '|' || `positionMillis` || '|' || `title` FROM `resume_positions`"),
        )
    }

    /** Before version 8 a row did not say. Asking every account finds it wherever it belongs. */
    @Test
    fun `one that names no account is kept for all of them`() {
        addResumePoint("film-42", sourceId = 0, position = 90_000)

        MIGRATION_26_27.migrate(db)

        assertEquals(
            listOf("$FIRST|90000", "$SECOND|90000"),
            db.strings("SELECT `sourceId` || '|' || `positionMillis` FROM `resume_positions` ORDER BY `sourceId`"),
        )
    }

    @Test
    fun `a picked subtitle goes where its title was watched`() {
        addResumePoint("film-42", sourceId = SECOND, position = 754_000)
        addSubtitle("film-42")
        addSubtitle("film-7")

        MIGRATION_26_27.migrate(db)

        assertEquals(
            // Nothing says where film 7 was played, so it is offered on both rather than lost.
            listOf("film-42|$SECOND", "film-7|$FIRST", "film-7|$SECOND"),
            db.strings(
                "SELECT `stableKey` || '|' || `sourceId` FROM `picked_subtitles` ORDER BY `stableKey`, `sourceId`",
            ),
        )
    }

    @Test
    fun `how a series is laid out is what it was, on every account`() {
        db.execSQL(
            "INSERT INTO `series_preferences` (`profileId`, `seriesKey`, `isMerged`, `isDescending`) " +
                "VALUES (1, 'series-12', 1, 0)",
        )

        MIGRATION_26_27.migrate(db)

        assertEquals(
            listOf("$FIRST|series-12|1|0", "$SECOND|series-12|1|0"),
            db.strings(
                "SELECT `sourceId` || '|' || `seriesKey` || '|' || `isMerged` || '|' || `isDescending` " +
                    "FROM `series_preferences` ORDER BY `sourceId`",
            ),
        )
    }

    /**
     * Room refuses to open a database whose tables are not exactly the ones it expects.
     *
     * `MigrationTest` asks Room itself, and cannot run on Windows. This asks SQLite for the same
     * facts about both, so the answer does not wait for CI.
     */
    @Test
    fun `the tables come out as a new installation's`() {
        MIGRATION_26_27.migrate(db)

        val fresh = openExportedSchema(27)
        try {
            listOf("resume_positions", "picked_subtitles", "series_preferences").forEach { table ->
                assertEquals(table, fresh.writableDatabase.describe(table), db.describe(table))
            }
        } finally {
            fresh.close()
        }
    }

    private fun SupportSQLiteDatabase.describe(table: String): List<String> =
        listOf("table_info", "foreign_key_list", "index_list").flatMap { pragma ->
            query("PRAGMA $pragma(`$table`)").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add((0 until cursor.columnCount).joinToString("|", "$pragma|") { "${cursor.getString(it)}" })
                    }
                }.sorted()
            }
        }

    private fun addResumePoint(key: String, sourceId: Long, position: Long) = db.execSQL(
        "INSERT INTO `resume_positions` (`stableKey`, `profileId`, `positionMillis`, `updatedAtEpochMillis`, " +
            "`sourceId`, `kind`, `title`, `durationMillis`) " +
            "VALUES ('$key', 1, $position, 5, $sourceId, 'VOD', 'A Title', 0)",
    )

    private fun addSubtitle(key: String) = db.execSQL(
        "INSERT INTO `picked_subtitles` (`stableKey`, `storedPath`, `label`, `mimeType`, `pickedAt`) " +
            "VALUES ('$key', '/data/$key.srt', 'x.srt', 'application/x-subrip', 0)",
    )

    private companion object {
        const val FIRST = 1L
        const val SECOND = 2L
    }
}
