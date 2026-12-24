# BUG-116 Implementation Plan

## Approach

`Modifier.onFocusChanged` reports the present state to whoever attaches it, so there is nothing to miss. It takes
the place of `collectIsFocusedAsState` in the two shared controls, and nothing else about them changes.

## Files Touched

- `app-tv/.../ui/common/TvChip.kt`, `TvFocusRow.kt`
- `agile/items|plans|testing/BUG-116-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
