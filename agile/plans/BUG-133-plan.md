# BUG-133 Implementation Plan

## Approach

The two arrows become `MoveArrows`, which knows which of them has the remote and hands it over before letting one go.
`Modifier.staysInSight(index)` asks for the row to be shown when its place in the list changes while it has the remote.

## Files Touched

- `app-tv/src/main/kotlin/dev/quiblo/tv/ui/settings/TvSettingsScreen.kt`
- `app-tv/src/test/kotlin/dev/quiblo/tv/ui/settings/TvMovedCategoryKeepsTheRemoteTest.kt` (new)
- `agile/items|plans|testing/BUG-133-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
