# BUG-136 Implementation Plan

## Approach

`source_number` on a favourite and `live_format` on a source, both with a default. That is no change of the schema version
by the rule in `BackupFormat.kt`: an older build ignores them. `BackupRepository` numbers sources with one address in the
order they are in, in the file and in the database, and matches one with the other.

## Files Touched

- `core/data/src/main/kotlin/dev/quiblo/core/data/backup/BackupFormat.kt`
- `core/data/src/main/kotlin/dev/quiblo/core/data/backup/BackupRepository.kt`
- `core/data/src/test/kotlin/dev/quiblo/core/data/backup/BackupRepositoryTest.kt`
- `agile/items|plans|testing/BUG-136-*`, `CHANGELOG.md`

## Risks & Rollback

- With only the second of two accounts configured, a file with both takes it for the first. It cannot know better.
- Rollback: revert the commit. Files written meanwhile can still be read.
