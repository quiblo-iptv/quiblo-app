# BUG-090 Implementation Plan

## Approach

`forYouRows` drops a tile whose key the row already has, in all four of its rows, as `homeRows` does on
the phone.

## Files Touched

- `app-tv/.../browse/TvForYouScreen.kt`, `app-tv/.../browse/TvForYouRowsTest.kt` (new)
- `agile/items|plans|testing/BUG-090-*`, `CHANGELOG.md`

## Risks & Rollback

- The ranking skips a number where a tile was dropped. The phone's does too.
- Rollback: revert the commit.
