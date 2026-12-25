# BUG-086 Implementation Plan

## Approach

The worker sorts its failures with one `when` that names every `SourceError`, so a new one does not
compile until it is put on a side. It answers *failure* where it will not try again. For periodic work
that ends the attempt and not the schedule.

## Files Touched

- `feature/sync/.../CatalogueSyncWorker.kt`, `feature/sync/.../SyncWorkersTest.kt`
- `agile/items|plans|testing/BUG-086-*`, `CHANGELOG.md`

## Risks & Rollback

- A provider that is down for more than half an hour is not asked again until the app is opened, or for
  four days. Opening it always asks (`LaunchSync`).
- Rollback: revert the commit.
