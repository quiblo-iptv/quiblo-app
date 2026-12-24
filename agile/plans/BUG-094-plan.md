# BUG-094 Implementation Plan

## Approach

Work out the returning season inside the `remember` that is keyed on the arrangement, instead of in one of
its own that is not.

## Files Touched

- `app-tv/.../series/TvSeriesScreen.kt` (`Loaded` is internal now, for the test)
- `app-tv/.../series/TvSeasonsAfterReturningTest.kt` (new)
- `agile/items|plans|testing/BUG-094-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
