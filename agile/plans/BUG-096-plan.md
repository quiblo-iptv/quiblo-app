# BUG-096 Implementation Plan

## Approach

Make the scope above the early return for "nobody is watching" instead of below it.

## Files Touched

- `app-tv/.../TvApp.kt`
- `agile/items|plans|testing/BUG-096-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
