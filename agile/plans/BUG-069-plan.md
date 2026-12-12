# BUG-069 Implementation Plan

## Approach

1. `ChannelDao.mergeForSource`: read the stored rows a chunk at a time and write only the merged
   rows that differ from them. A stable key listed twice keeps resolving to its later listing; the
   earlier ones are skipped rather than written and overwritten. Returns removed + written.
2. `LaunchSync`: `check()` runs `SourceRepository.refresh(id, merge = true)` for every source on a
   scope of its own, shared between concurrent callers, and swallows a failure per source.
3. `TvApp`: started beside the warm-up when the splash is showing; `isReady = warm && asked`.
4. `MainActivity`: the same, with the splash given a floor of 2.3s and a ceiling of 5s.
5. `TvAppBehindConsent` and `QuibloApp`: on `ON_START`, `checkOnReturn()` unless the player is on
   top. It skips when the last run ended under fifteen minutes ago.

## Files Touched

- `core/database/.../dao/Daos.kt`, `core/data/.../LaunchSync.kt`, `.../SourceRepository.kt`,
  `.../di/DataModule.kt`
- `app-tv/.../ui/TvApp.kt`, `app/.../MainActivity.kt`, `app/.../ui/QuibloApp.kt`
- `core/database/.../CatalogueMergeTest.kt`, `core/data/.../LaunchSyncTest.kt`
- `agile/items|plans|testing/BUG-069-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: seven requests to the panel on every launch, where there were seven every four days. They
  go through the source's rate limiter and its refusal gate like any refresh, and a panel that
  refuses is not asked again until its back-off ends.
- Risk: an account too large to answer inside the splash makes every launch last the full five
  seconds rather than 2.3. The sync still lands, behind the app.
- Risk: a sync landing behind a screen reorders a list somebody is reading. Only when the provider
  changed something, which is the point.
- Rollback: revert the branch commit. The merge's diff stands on its own and can stay.
