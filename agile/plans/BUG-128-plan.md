# BUG-128 Implementation Plan

## Approach

`onExit` on the row's focus group turns down the two directions along it.

## Files Touched

- `app-tv/.../ui/browse/TvPosterRows.kt`
- `TvResultsRowEndsTest` (new)
- `agile/items|plans|testing/BUG-128-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
