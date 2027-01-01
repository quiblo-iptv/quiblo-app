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

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN

/**
 * Schema migrations.
 *
 * Destructive migration is deliberately never enabled: dropping a user's configured
 * sources on a schema change would be silent data loss. Every version bump gets a real
 * migration, starting here, while the cost of writing one is trivial.
 */

/** Adds resume positions for VOD playback (AC-PLAY-03). */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `resume_positions` (
                `stableKey` TEXT NOT NULL,
                `positionMillis` INTEGER NOT NULL,
                `updatedAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`stableKey`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * Adds the electronic programme guide (AC-EPG-*) and the provider stream id that a
 * panel needs in order to be asked for one.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `channels` ADD COLUMN `providerStreamId` TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `programmes` (
                `id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                `sourceId` INTEGER NOT NULL,
                `channelKey` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT,
                `startEpochMillis` INTEGER NOT NULL,
                `endEpochMillis` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_programmes_sourceId_channelKey_startEpochMillis` " +
                "ON `programmes` (`sourceId`, `channelKey`, `startEpochMillis`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_programmes_sourceId_channelKey_endEpochMillis` " +
                "ON `programmes` (`sourceId`, `channelKey`, `endEpochMillis`)",
        )
    }
}

/**
 * Adds the provider's category ordering.
 *
 * Nullable with no default: existing rows genuinely do not know where their category sat,
 * and the query falls back to item order for them. The next refresh fills it in.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `channels` ADD COLUMN `categoryIndex` INTEGER")
    }
}

/** Adds the film metadata cache. Nothing to migrate — the table starts empty and refills. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `movie_metadata` (
                `searchTitle` TEXT NOT NULL,
                `overview` TEXT,
                `genres` TEXT,
                `ageRating` TEXT,
                `rating` REAL,
                `director` TEXT,
                `topCast` TEXT,
                `posterUrl` TEXT,
                `backdropUrl` TEXT,
                `fetchedAtEpochMillis` INTEGER NOT NULL,
                `isMiss` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`searchTitle`)
            )
            """.trimIndent(),
        )
    }
}

/** Adds the user's local category edits. Empty by default: no edit means no row. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `category_overrides` (
                `kind` TEXT NOT NULL,
                `originalTitle` TEXT NOT NULL,
                `customName` TEXT,
                `isHidden` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`kind`, `originalTitle`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * Widens the film metadata cache to cover series.
 *
 * The key becomes (title, kind) rather than title alone, because "Fargo" is a film and
 * "Fargo" is a series and they are not the same record. A column cannot be added to a
 * SQLite primary key, so the table is rebuilt.
 *
 * Existing rows are carried over as `VOD` and as complete records, which is what they are:
 * everything cached before this migration was fetched by the film detail screen, in full.
 * Throwing them away would have been easier and would have re-spent the user's rate limit
 * on answers already held.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `title_metadata` (
                `searchTitle` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `overview` TEXT,
                `genres` TEXT,
                `ageRating` TEXT,
                `rating` REAL,
                `author` TEXT,
                `topCast` TEXT,
                `posterUrl` TEXT,
                `backdropUrl` TEXT,
                `fetchedAtEpochMillis` INTEGER NOT NULL,
                `isMiss` INTEGER NOT NULL DEFAULT 0,
                `isPartial` INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(`searchTitle`, `kind`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO `title_metadata` (
                `searchTitle`, `kind`, `overview`, `genres`, `ageRating`, `rating`,
                `author`, `topCast`, `posterUrl`, `backdropUrl`, `fetchedAtEpochMillis`,
                `isMiss`, `isPartial`
            )
            SELECT
                `searchTitle`, 'VOD', `overview`, `genres`, `ageRating`, `rating`,
                `director`, `topCast`, `posterUrl`, `backdropUrl`, `fetchedAtEpochMillis`,
                `isMiss`, 0
            FROM `movie_metadata`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `movie_metadata`")
    }
}

/**
 * Widens resume positions into watch history.
 *
 * Added as columns on the existing table rather than as a second one, because a history
 * entry and a resume point are the same fact: "this was started and not finished". Two
 * tables would need a rule for what happens when they disagree, and there is no honest
 * answer to that question.
 *
 * Existing rows keep their position and resume exactly as before. They gain an empty title,
 * which is what excludes them from the history list — a tile with no name and no artwork is
 * worse than one absent row, and the next time anything is played the row is rewritten in
 * full.
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `sourceId` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `kind` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `title` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `artworkUrl` TEXT")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `durationMillis` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `seriesStableKey` TEXT")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `seasonNumber` INTEGER")
        db.execSQL("ALTER TABLE `resume_positions` ADD COLUMN `episodeNumber` INTEGER")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_resume_positions_sourceId_kind_updatedAtEpochMillis` " +
                "ON `resume_positions` (`sourceId`, `kind`, `updatedAtEpochMillis`)",
        )
    }
}

/**
 * Adds the channel logo index.
 *
 * Nothing to migrate: the table starts empty and stays empty unless the user turns the
 * feature on, at which point it is filled from a download. It is a cache of a public
 * catalogue, so losing it costs one refetch and nothing else.
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `channel_logos` (
                `matchKey` TEXT NOT NULL,
                `logoUrl` TEXT NOT NULL,
                PRIMARY KEY(`matchKey`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * Indexes the two queries that were reading whole tables.
 *
 * No data changes and no columns move — both statements are pure index creation, so this
 * migration cannot lose anything, and on an empty or small database it costs nothing.
 *
 * The browse query filters channels by source and kind and sorts by the provider's order;
 * the guide query asks what is on now across a source. Neither had an index that led with
 * the columns it actually filters on, so both scanned. On the account this project is
 * tested against — 67,567 channels in one source — the browse scan is the reason the
 * Movies and Series screens took as long to appear as they did, and the reason the phone
 * could be made to hang while scrolling.
 *
 * Building these over an existing large playlist takes a moment on first launch after
 * upgrading, once. That is the right trade against paying for the scan on every emission
 * from then on.
 */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_channels_sourceId_kind_sortIndex` " +
                "ON `channels` (`sourceId`, `kind`, `sortIndex`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_programmes_sourceId_startEpochMillis_endEpochMillis` " +
                "ON `programmes` (`sourceId`, `startEpochMillis`, `endEpochMillis`)",
        )
    }
}

/**
 * Profiles: favourites and resume positions become somebody's rather than the device's.
 *
 * Both tables are rebuilt rather than altered, because the profile belongs in their primary
 * key — two people may each favourite the same channel, and those are two rows. SQLite cannot
 * add a column to a primary key in place.
 *
 * **Everything already stored is adopted by a profile named "Default" rather than dropped.**
 * A viewer upgrading has favourites and half-watched films on this device already, and a
 * migration that quietly emptied them would be the data-loss bug the database is built to
 * avoid (AC-DATA-04). The Default profile is a real profile: it appears in the chooser, and
 * whoever was using the app before is still using it.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        createProfiles(db)
        rebuildFavourites(db)
        rebuildResumePositions(db)
    }

    private fun createProfiles(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `profiles` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`createdAtEpochMillis` INTEGER NOT NULL, " +
                "`isGuest` INTEGER NOT NULL)",
        )

        // Everything that exists now belongs to whoever has been using the app.
        db.execSQL(
            "INSERT INTO `profiles` (`id`, `name`, `createdAtEpochMillis`, `isGuest`) " +
                "VALUES (1, 'Default', 0, 0)",
        )
    }

    private fun rebuildFavourites(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `favorites_new` (" +
                "`sourceId` INTEGER NOT NULL, " +
                "`stableKey` TEXT NOT NULL, " +
                "`favoritedAtEpochMillis` INTEGER NOT NULL, " +
                "`profileId` INTEGER NOT NULL, " +
                "PRIMARY KEY(`profileId`, `sourceId`, `stableKey`), " +
                "FOREIGN KEY(`sourceId`) REFERENCES `sources`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "INSERT INTO `favorites_new` (`sourceId`, `stableKey`, `favoritedAtEpochMillis`, `profileId`) " +
                "SELECT `sourceId`, `stableKey`, `favoritedAtEpochMillis`, 1 FROM `favorites`",
        )
        db.execSQL("DROP TABLE `favorites`")
        db.execSQL("ALTER TABLE `favorites_new` RENAME TO `favorites`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_profileId` ON `favorites` (`profileId`)")
    }

    private fun rebuildResumePositions(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `resume_positions_new` (" +
                "`stableKey` TEXT NOT NULL, " +
                "`profileId` INTEGER NOT NULL, " +
                "`positionMillis` INTEGER NOT NULL, " +
                "`updatedAtEpochMillis` INTEGER NOT NULL, " +
                "`sourceId` INTEGER NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`artworkUrl` TEXT, " +
                "`durationMillis` INTEGER NOT NULL, " +
                "`seriesStableKey` TEXT, " +
                "`seasonNumber` INTEGER, " +
                "`episodeNumber` INTEGER, " +
                "PRIMARY KEY(`profileId`, `stableKey`), " +
                "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "INSERT INTO `resume_positions_new` (" +
                "`stableKey`, `profileId`, `positionMillis`, `updatedAtEpochMillis`, `sourceId`, " +
                "`kind`, `title`, `artworkUrl`, `durationMillis`, `seriesStableKey`, " +
                "`seasonNumber`, `episodeNumber`) " +
                "SELECT `stableKey`, 1, `positionMillis`, `updatedAtEpochMillis`, `sourceId`, " +
                "`kind`, `title`, `artworkUrl`, `durationMillis`, `seriesStableKey`, " +
                "`seasonNumber`, `episodeNumber` FROM `resume_positions`",
        )
        db.execSQL("DROP TABLE `resume_positions`")
        db.execSQL("ALTER TABLE `resume_positions_new` RENAME TO `resume_positions`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_resume_positions_profileId_sourceId_kind_updatedAtEpochMillis` " +
                "ON `resume_positions` (`profileId`, `sourceId`, `kind`, `updatedAtEpochMillis`)",
        )
    }
}

/**
 * #024: the metadata cache key gains the year, and the table gains the service's own id.
 *
 * The cache keyed rows on a cleaned search title, and the cleaner strips bracketed groups
 * whole — including the year, because a provider year is almost always in brackets. So
 * `Dune (1984)` and `Dune (2021)` were one row. The first fetched won, permanently, and the
 * other film showed the winner's poster, plot, rating and cast. Nothing was empty and nothing
 * errored; a viewer saw a catalogue that did not have their film.
 *
 * `year` belongs in the primary key, and SQLite cannot add a column to a primary key in place,
 * so the table is rebuilt — `MIGRATION_10_11`'s shape, which is the model for this.
 *
 * **Every existing row is dropped rather than adopted, and that is the opposite of what
 * `MIGRATION_10_11` does.** The difference is whose data it is. Favourites and resume points
 * are the viewer's and cannot be recovered by asking anyone; this table is a fortnight-long
 * cache of somebody else's answers, and `setApiKey` already empties it wholesale when the key
 * changes. More to the point, **these are the rows we have just established may hold the wrong
 * film's details** — carrying them across under a key that now claims to be precise would
 * launder a known-bad row into a trustworthy-looking one. Re-fetching costs a request per
 * title on next visit, which is what the cache is for.
 *
 * The cost is stated rather than hidden: the first browse after this upgrade is as slow as a
 * first install, and on a scanned catalogue the search screen's coverage figure reads 0% until
 * a scan is run again.
 */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `title_metadata`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `title_metadata` (" +
                "`searchTitle` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`year` INTEGER NOT NULL, " +
                "`tmdbId` INTEGER, " +
                "`overview` TEXT, " +
                "`genres` TEXT, " +
                "`ageRating` TEXT, " +
                "`rating` REAL, " +
                "`author` TEXT, " +
                "`topCast` TEXT, " +
                "`posterUrl` TEXT, " +
                "`backdropUrl` TEXT, " +
                "`fetchedAtEpochMillis` INTEGER NOT NULL, " +
                "`isMiss` INTEGER NOT NULL, " +
                "`isPartial` INTEGER NOT NULL, " +
                "PRIMARY KEY(`searchTitle`, `kind`, `year`))",
        )
    }
}

/**
 * Profiles gain an avatar.
 *
 * One nullable column, and nothing is rebuilt: `avatar` is not part of any key, so SQLite can
 * add it in place. That makes this the cheapest migration in the file and the one least likely
 * to lose anything — which matters more than usual here, because `AC-PROF-05` is the criterion
 * that upgrades a build with profiles in it and it has never been run on a device.
 *
 * Null is the value every existing profile gets, and it means "chose no face" rather than
 * "chose the first one". The chooser draws the viewer's initial on a colour derived from their
 * name for those, so a profile that predates this column still has a picture — it simply has
 * one nobody picked.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `profiles` ADD COLUMN `avatar` TEXT")
    }
}

/**
 * How a viewer likes one series laid out.
 *
 * A new table and nothing else — no existing row is read, rewritten or dropped, which makes this
 * the safest kind of migration there is. Absence of a row means the defaults, so an upgrade
 * changes nothing anybody sees until they press one of the two new controls.
 */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `series_preferences` (" +
                "`profileId` INTEGER NOT NULL, " +
                "`seriesKey` TEXT NOT NULL, " +
                "`isMerged` INTEGER NOT NULL, " +
                "`isDescending` INTEGER NOT NULL, " +
                "PRIMARY KEY(`profileId`, `seriesKey`), " +
                "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

/**
 * Where a picked subtitle file lives, and which title it belongs to.
 *
 * A new table and nothing else, the same safe shape as `MIGRATION_13_14`. Nobody has picked a
 * subtitle before this version, so the table starts empty on every device and the upgrade
 * changes nothing anyone sees.
 */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `picked_subtitles` (" +
                "`stableKey` TEXT NOT NULL, " +
                "`storedPath` TEXT NOT NULL, " +
                "`label` TEXT NOT NULL, " +
                "`mimeType` TEXT NOT NULL, " +
                "`language` TEXT, " +
                "`pickedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`stableKey`) )",
        )
    }
}

/**
 * When the provider added each film and series, and the index the newest-first row reads.
 *
 * **Nothing backfills the column, and nothing needs to.** `ChannelDao.replaceForSource` deletes
 * every row for a source and rewrites it on each refresh, so the nulls this migration leaves
 * behind survive exactly until the viewer next refreshes their playlist — at which point the
 * dates arrive from the same `get_vod_streams` and `get_series` responses the app was already
 * making. A migration that tried to invent dates for existing rows would be inventing the one
 * thing the screen above it promises is true.
 *
 * The column is added rather than the table rebuilt, which `MIGRATION_10_11` had to do: adding
 * a nullable column with no default is the one schema change SQLite performs in place, so no
 * channel row is copied and nobody's catalogue is at risk during the upgrade.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `channels` ADD COLUMN `addedAtEpochMillis` INTEGER")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_channels_sourceId_kind_addedAtEpochMillis` " +
                "ON `channels` (`sourceId`, `kind`, `addedAtEpochMillis`)",
        )
    }
}

/**
 * The metadata cache learns a year and a running time.
 *
 * **Two columns added in place, and not one row rewritten.** `MIGRATION_11_12` rebuilt this table
 * and dropped everything in it, which was defensible then and is the last thing this table needs
 * now: an upgrade that empties it costs an hour of somebody's scanning and their rate limit to
 * earn back, and that is exactly the complaint this round of work started from. A nullable column
 * with no default is the one schema change SQLite makes without copying anything.
 *
 * Existing rows keep every fact they hold and gain these two as null, which reads on screen as a
 * film that does not say how long it is — the same as before this migration. They fill in when the
 * row is next fetched, which the panel's own fields make unnecessary for most catalogues anyway:
 * an Xtream account supplies both a release date and a length of its own, and those are preferred
 * over the service's wherever they exist.
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `title_metadata` ADD COLUMN `releaseYear` INTEGER")
        db.execSQL("ALTER TABLE `title_metadata` ADD COLUMN `runtimeMinutes` INTEGER")
    }
}

/**
 * A table for the week's popular lists.
 *
 * **A new table, so nothing existing is touched at all.** It holds a cache of an answer from a
 * service rather than anything the viewer owns, and it starts empty: the first composition of the
 * For You tab fetches it, or does not and draws no row. An upgrade therefore cannot lose anything
 * here, and cannot cost anything either — unlike the metadata cache, which the same week's work
 * went to some trouble to stop rebuilding.
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `popular_titles` (
                `kind` TEXT NOT NULL,
                `rank` INTEGER NOT NULL,
                `tmdbId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `year` INTEGER,
                `posterUrl` TEXT,
                `fetchedAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`kind`, `rank`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * The catalogue learns its own cleaned title and its own writing systems.
 *
 * **Three columns and two indexes, and not one row read.** Cleaning a title is eight regex passes
 * and reading its scripts is a full codepoint walk, so filling fifty thousand rows here would be
 * ten to twenty seconds of a television frozen on its own splash — a migration runs on the first
 * access to the database, and every screen is behind it. The value that says "nobody has computed
 * this yet" is what buys the alternative: rows arrive carrying [SCRIPT_MASK_UNKNOWN] and a blank
 * identity, `CatalogueIdentityBackfill` fills them in the background afterwards, and every query
 * that reads them treats an unfilled row exactly as schema 18 did.
 *
 * That last part is the property worth stating plainly. A migration that left the columns merely
 * *empty* would make a hidden writing system stop hiding for as long as the backfill ran — and
 * "hidden means hidden" is the defect the release before this one was spent fixing. Unknown is a
 * third value precisely so it can be told apart from "no scripts", and the Kotlin filter is kept
 * alive for exactly the rows that still carry it.
 *
 * The indexes are created here rather than left to the backfill because an index on a column of
 * identical values costs nothing to build and is wanted the moment the first row is filled.
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `channels` ADD COLUMN `searchTitle` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `channels` ADD COLUMN `identityYear` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "ALTER TABLE `channels` ADD COLUMN `scriptMask` INTEGER NOT NULL DEFAULT $SCRIPT_MASK_UNKNOWN",
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_channels_sourceId_kind_scriptMask_sortIndex`
            ON `channels` (`sourceId`, `kind`, `scriptMask`, `sortIndex`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_channels_searchTitle_identityYear_kind`
            ON `channels` (`searchTitle`, `identityYear`, `kind`)
            """.trimIndent(),
        )
    }
}

/**
 * 19 to 20: a category can be moved.
 *
 * One nullable column on the table that already holds the other two local edits. Nullable is the
 * whole design: `NULL` means "this viewer never moved this one", which is a different fact from
 * "they moved it to position zero" and has to stay different, because the browse order falls back
 * to the provider's own for everything unmoved.
 *
 * Nothing is read and nothing is rewritten. An installation upgrading through this has exactly
 * the category order it had before, because every row arrives with no position.
 */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `category_overrides` ADD COLUMN `userOrder` INTEGER DEFAULT NULL")
    }
}

/**
 * 20 to 21: the For You rows are remembered.
 *
 * A new empty table and nothing else read or rewritten. There is nothing of the viewer's in it —
 * every row is arithmetic that can be done again — so an installation upgrading through this
 * loses nothing and simply recomputes its rows once, exactly as it did on every open before.
 */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `feed_rows` (
                `profileId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `rowId` TEXT NOT NULL,
                `position` INTEGER NOT NULL,
                `stableKey` TEXT,
                `title` TEXT NOT NULL,
                `posterUrl` TEXT,
                `kind` TEXT NOT NULL,
                `rank` INTEGER,
                `becauseOf` TEXT,
                `builtAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `sourceId`, `rowId`, `position`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * 21 to 22: what was watched, when, and what the viewer thought of it.
 *
 * Two new empty tables and three columns on the metadata cache. Nothing is read and nothing is
 * rewritten, so an upgrade costs an installation nothing — and the suggestions row simply has no
 * events to reason about until somebody watches something, which is the same state a fresh install
 * is in and is handled by the same cold-start rule.
 *
 * The three columns are `originalLanguage`, `popularity` and `overview` keywords' source — all
 * three already arrive in the metadata payloads this app parses and were being discarded. They
 * default to null rather than to a value, because "we have not fetched this since the column
 * existed" and "the service does not know" have to stay distinguishable: the first is refilled by
 * the ordinary fourteen-day refresh, and the second never will be.
 */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `watch_events` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `stableKey` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `startedAtEpochMillis` INTEGER NOT NULL,
                `fraction` REAL NOT NULL,
                `origin` TEXT NOT NULL,
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_watch_events_profileId_sourceId_startedAtEpochMillis`
            ON `watch_events` (`profileId`, `sourceId`, `startedAtEpochMillis`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_watch_events_profileId_stableKey`
            ON `watch_events` (`profileId`, `stableKey`)
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `title_opinions` (
                `profileId` INTEGER NOT NULL,
                `titleKey` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `opinion` TEXT NOT NULL,
                `decidedAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `titleKey`)
            )
            """.trimIndent(),
        )
        db.execSQL("ALTER TABLE `title_metadata` ADD COLUMN `originalLanguage` TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE `title_metadata` ADD COLUMN `popularity` REAL DEFAULT NULL")
    }
}

/**
 * Category edits become one viewer's rather than the whole household's.
 *
 * Hiding, renaming and reordering a shelf are the same kind of statement a favourite is — this is
 * what *I* want my list to look like — and until now one person hiding the adult categories, or
 * renaming a shelf into their own language, decided it for everybody who used the television.
 *
 * **Every existing edit is copied to every existing profile**, so nobody's list changes on the way
 * over and they diverge from there. The alternative — attaching them to whoever happens to be
 * signed in — would silently empty the list for everybody else, which is the same fault seen from
 * the other side.
 *
 * A table is rebuilt rather than altered because the primary key changes, and SQLite cannot add a
 * column to one. The copy runs before the old table is dropped, and both are inside the
 * migration's own transaction, so an interrupted upgrade leaves the old table intact.
 *
 * An installation with no profile row at all loses its edits here, and there is no way around it:
 * the rows have nowhere to go. It also cannot happen in practice — the profile gate is the first
 * thing after the terms, and nothing can reach the category editor without passing it.
 */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `category_overrides_new` (
                `profileId` INTEGER NOT NULL,
                `kind` TEXT NOT NULL,
                `originalTitle` TEXT NOT NULL,
                `customName` TEXT DEFAULT NULL,
                `isHidden` INTEGER NOT NULL,
                `userOrder` INTEGER DEFAULT NULL,
                PRIMARY KEY(`profileId`, `kind`, `originalTitle`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO `category_overrides_new`
                (`profileId`, `kind`, `originalTitle`, `customName`, `isHidden`, `userOrder`)
            SELECT p.`id`, o.`kind`, o.`originalTitle`, o.`customName`, o.`isHidden`, o.`userOrder`
            FROM `category_overrides` o CROSS JOIN `profiles` p
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `category_overrides`")
        db.execSQL("ALTER TABLE `category_overrides_new` RENAME TO `category_overrides`")
    }
}

/**
 * 23 to 24: merging a title listed four times stops being quadratic.
 *
 * One index, no data touched. `0.25.0` shipped the merge predicate — one correlated subquery per
 * row, asking whether this row is the provider's first listing of its identity — against an index
 * that covered the equality columns but not the order. SQLite answered it by sorting each identity
 * group in a temporary B-tree once for every row in that group.
 *
 * A film listed in SD, HD, FHD and 4K is a group of four and costs nothing. The groups that
 * matter are the ones a real live list is full of: the separator rows a panel pads its categories
 * with — `### SPORTS ###` a thousand times over — clean to one identity between them. Ten
 * thousand rows in one group took 6.7 seconds per emission on a desktop, and Room re-runs these
 * queries on every write to `channels`. On a television it is a tab that never finishes loading.
 *
 * With `sortIndex` on the end of the index the subquery reads the first entry rather than sorting
 * the group: the same query over the same rows drops to 21 milliseconds.
 */
val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_channels_sourceId_kind_searchTitle_identityYear_sortIndex`
            ON `channels` (`sourceId`, `kind`, `searchTitle`, `identityYear`, `sortIndex`)
            """.trimIndent(),
        )
    }
}

/**
 * Takes the Xtream password out of every stored stream URL (`BUG-041`).
 *
 * Every live channel, film and episode used to be stored with `http://host/live/user/pass/101.ts`
 * as its stream URL, and an episode's URL is also its key in every history table — so the account's
 * password sat in plain text in SQLite, in several tables, beside the encrypted store that exists to
 * keep it out. From 25 a locator is stored (`xtream:live/101`) and the URL is built at play time.
 *
 * **No column changes**: this is a data migration, and the schema at 25 is the schema at 24. It
 * rewrites rather than deletes, so a resume point keyed by an episode's old URL is still that
 * episode's resume point afterwards. See [rewriteStoredXtreamUrls] for which rows it touches.
 */
val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val ids = mutableSetOf<Long>()
        val hosts = mutableSetOf<String>()
        db.query("SELECT `id`, `url` FROM `sources` WHERE `kind` = 'XTREAM'").use { cursor ->
            while (cursor.moveToNext()) {
                ids += cursor.getLong(0)
                cursor.getString(1)?.let(::hostOfUrl)?.let(hosts::add)
            }
        }
        if (ids.isEmpty()) return

        STORED_URL_COLUMNS.forEach { db.rewriteStoredXtreamUrls(it, ids, hosts) }
    }
}

/**
 * 25 to 26: which container a source's live channels are asked for (`BUG-043`).
 *
 * Two columns on `sources`, and nothing read or rewritten. Every existing source becomes `AUTO`,
 * which — until a refresh says the account may use HLS — asks for TS exactly as before, so nothing
 * changes for anybody until the next refresh.
 */
val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `sources` ADD COLUMN `liveFormat` TEXT NOT NULL DEFAULT 'AUTO'")
        db.execSQL("ALTER TABLE `sources` ADD COLUMN `allowedLiveFormats` TEXT DEFAULT NULL")
    }
}

/**
 * 26 to 27: what a viewer did with a title belongs to the account the title came from (`BUG-073`).
 *
 * Resume points, picked subtitles and series arrangements were filed under the provider's own
 * identity for a title, and every panel numbers its titles from one. A household that changed
 * provider was offered "Resume" in films it had never opened, at the minute it left a different one.
 *
 * Three tables are rebuilt, because the source joins each primary key and SQLite cannot add a
 * column to one. **Nothing anybody has is lost**, which is what decides where a row goes:
 *
 * - A resume point already names its source, and stays with it. The ones from before version 8
 *   name none, and go to every source.
 * - A subtitle goes to the source its title was played from, and to every source where no resume
 *   point says which that was.
 * - A series arrangement goes to every source, and they diverge from there, as `22 to 23` did for
 *   category edits.
 *
 * Resume points go first: the subtitles are placed by reading them.
 */
val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        rebuildResumePositions(db)
        rebuildPickedSubtitles(db)
        rebuildSeriesPreferences(db)
    }

    private fun rebuildResumePositions(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `resume_positions_new` (
                `stableKey` TEXT NOT NULL,
                `profileId` INTEGER NOT NULL,
                `positionMillis` INTEGER NOT NULL,
                `updatedAtEpochMillis` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `kind` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `artworkUrl` TEXT,
                `durationMillis` INTEGER NOT NULL,
                `seriesStableKey` TEXT,
                `seasonNumber` INTEGER,
                `episodeNumber` INTEGER,
                PRIMARY KEY(`profileId`, `sourceId`, `stableKey`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `resume_positions_new` (`stableKey`, `profileId`, `positionMillis`, `updatedAtEpochMillis`,
                `sourceId`, `kind`, `title`, `artworkUrl`, `durationMillis`, `seriesStableKey`, `seasonNumber`,
                `episodeNumber`)
            SELECT `stableKey`, `profileId`, `positionMillis`, `updatedAtEpochMillis`, `sourceId`, `kind`,
                `title`, `artworkUrl`, `durationMillis`, `seriesStableKey`, `seasonNumber`, `episodeNumber`
            FROM `resume_positions` WHERE `sourceId` != 0
            UNION ALL
            SELECT r.`stableKey`, r.`profileId`, r.`positionMillis`, r.`updatedAtEpochMillis`, s.`id`, r.`kind`,
                r.`title`, r.`artworkUrl`, r.`durationMillis`, r.`seriesStableKey`, r.`seasonNumber`,
                r.`episodeNumber`
            FROM `resume_positions` r CROSS JOIN `sources` s WHERE r.`sourceId` = 0
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `resume_positions`")
        db.execSQL("ALTER TABLE `resume_positions_new` RENAME TO `resume_positions`")
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_resume_positions_profileId_sourceId_kind_updatedAtEpochMillis`
            ON `resume_positions` (`profileId`, `sourceId`, `kind`, `updatedAtEpochMillis`)
            """.trimIndent(),
        )
    }

    private fun rebuildPickedSubtitles(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `picked_subtitles_new` (
                `sourceId` INTEGER NOT NULL,
                `stableKey` TEXT NOT NULL,
                `storedPath` TEXT NOT NULL,
                `label` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `language` TEXT,
                `pickedAt` INTEGER NOT NULL,
                PRIMARY KEY(`sourceId`, `stableKey`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `picked_subtitles_new`
                (`sourceId`, `stableKey`, `storedPath`, `label`, `mimeType`, `language`, `pickedAt`)
            SELECT s.`id`, p.`stableKey`, p.`storedPath`, p.`label`, p.`mimeType`, p.`language`, p.`pickedAt`
            FROM `picked_subtitles` p CROSS JOIN `sources` s
            WHERE EXISTS (
                    SELECT 1 FROM `resume_positions` r WHERE r.`stableKey` = p.`stableKey` AND r.`sourceId` = s.`id`
                )
                OR NOT EXISTS (SELECT 1 FROM `resume_positions` r WHERE r.`stableKey` = p.`stableKey`)
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `picked_subtitles`")
        db.execSQL("ALTER TABLE `picked_subtitles_new` RENAME TO `picked_subtitles`")
    }

    private fun rebuildSeriesPreferences(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `series_preferences_new` (
                `profileId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `seriesKey` TEXT NOT NULL,
                `isMerged` INTEGER NOT NULL,
                `isDescending` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `sourceId`, `seriesKey`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `series_preferences_new` (`profileId`, `sourceId`, `seriesKey`, `isMerged`, `isDescending`)
            SELECT p.`profileId`, s.`id`, p.`seriesKey`, p.`isMerged`, p.`isDescending`
            FROM `series_preferences` p CROSS JOIN `sources` s
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `series_preferences`")
        db.execSQL("ALTER TABLE `series_preferences_new` RENAME TO `series_preferences`")
    }
}

/**
 * Adds the list of what each viewer has seen (`FEAT-054`).
 *
 * **Filled from the resume points, so nobody's list starts empty.** A film watched to its credits before this
 * version is one the app already knows was seen: it is the rule *Continue watching* has used since `BUG-105`,
 * and the same number. Series are not carried over, because a resume point says which episode was finished and
 * not whether another one came after it.
 *
 * The resume points stay where they are.
 */
val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `watched_titles` (
                `profileId` INTEGER NOT NULL,
                `sourceId` INTEGER NOT NULL,
                `stableKey` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `artworkUrl` TEXT,
                `watchedAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `sourceId`, `stableKey`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_watched_titles_profileId_watchedAtEpochMillis` " +
                "ON `watched_titles` (`profileId`, `watchedAtEpochMillis`)",
        )
        db.execSQL(
            """
            INSERT OR IGNORE INTO `watched_titles`
                (`profileId`, `sourceId`, `stableKey`, `kind`, `title`, `artworkUrl`, `watchedAtEpochMillis`)
            SELECT `profileId`, `sourceId`, `stableKey`, `kind`, `title`, `artworkUrl`, `updatedAtEpochMillis`
            FROM `resume_positions`
            WHERE `kind` = 'VOD' AND `seriesStableKey` IS NULL AND `title` != ''
              AND `durationMillis` > 0 AND `positionMillis` >= `durationMillis` * 0.95
            """.trimIndent(),
        )
    }
}
