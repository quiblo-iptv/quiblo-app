# BUG-073 Implementation Plan

## Approach

1. `sourceId` joins the primary key of the three tables. SQLite cannot add a column to a primary key,
   so `MIGRATION_26_27` rebuilds each: create, copy, drop, rename, in the migration's own transaction.
2. The queries, the repositories over them and their callers name the source. Each caller already
   holds the channel, so none has to look it up.
3. `SubtitleRepository` names its copy of a file by source and key. A copy under the older name is
   found through its row, and deleted when it is replaced.
4. The two detail caches are keyed by source and key.

## Files Touched

- `core/database`: `Entities.kt`, `Daos.kt`, `Migrations.kt`, `QuibloDatabase.kt`, `schemas/…/27.json`
- `core/data`: `WatchHistoryRepository.kt`, `SubtitleRepository.kt`, `SeriesPreferenceRepository.kt`,
  `ChannelRepository.kt`
- `PlayerViewModel.kt`, `MovieDetailViewModel.kt`, `SeriesDetailViewModel.kt`, `BrowseViewModel.kt`
- the test files named in `agile/testing/BUG-073-automated.md`
- `agile/items|plans|testing/BUG-073-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: a migration that leaves a table Room does not expect stops the app from opening. Checked twice:
  `PerSourceHistoryMigrationTest` compares the result with a new installation's tables, and
  `MigrationTest` has Room itself validate it.
- **Rollback is not a revert.** A build with schema 26 will not open a database at 27. Going back
  needs a new version that migrates forward.
