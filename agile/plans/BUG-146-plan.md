# BUG-146 Implementation Plan

## Approach

The page says zero where it means zero. "Not said" keeps its meaning for the list of episodes.

## Files Touched

- `app-tv/.../ui/series/TvSeriesScreen.kt`
- `web/src/ui/series.tsx`, for the *Watch again* that `FEAT-054` adds

## Risks & Rollback

- None known. Rollback: revert the commit.
