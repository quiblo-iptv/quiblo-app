# BUG-139 Implementation Plan

## Approach

`cleanedForDisplay()` in both rows. On the television the placeholder becomes a function, used for no address, while
loading and on an error, as in `ContinueWatchingRow.kt` of the phone.

## Files Touched

- `app-tv/src/main/kotlin/dev/quiblo/tv/ui/browse/TvContinueWatchingRow.kt`
- `feature/browse/src/main/kotlin/dev/quiblo/feature/browse/ContinueWatchingRow.kt`
- `TvContinueWatchingNameTest.kt`
- `agile/items|plans|testing/BUG-139-*`, `CHANGELOG.md`

## Risks & Rollback

- Only what is drawn. Rollback: revert the commit.
