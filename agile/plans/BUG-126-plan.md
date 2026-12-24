# BUG-126 Implementation Plan

## Approach

`insistOnFocus` when each screen opens. The step beneath the playlists is told that they were open over it, as the
step beneath an episode is told which episode it was.

## Files Touched

- `app-tv/.../ui/TvApp.kt`, `ui/settings/TvSettingsScreen.kt`, `ui/sources/TvSourcesScreen.kt`
- `TvSettingsOpensWithTheRemoteTest` (new)
- `agile/items|plans|testing/BUG-126-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
