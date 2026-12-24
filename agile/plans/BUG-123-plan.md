# BUG-123 Implementation Plan

## Approach

Weights in the place of a fixed width, and no empty box where there is no programme.

## Files Touched

- `app-tv/.../ui/live/TvLiveScreen.kt`, `TvChannelRowTest` (new)
- `agile/items|plans|testing/BUG-123-*`, `CHANGELOG.md`

## Risks & Rollback

- A long name is cut a little shorter than before on a channel with a guide.
- Rollback: revert the commit.
