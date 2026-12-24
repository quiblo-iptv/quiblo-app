# BUG-125 Implementation Plan

## Approach

`onFocusChanged` in the place of `collectIsFocusedAsState`, as `TvChip` has it since `BUG-116`.

## Files Touched

- `app-tv/.../ui/TvApp.kt`
- `TvBarShowsItsFocusTest` (new)
- `agile/items|plans|testing/BUG-125-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
