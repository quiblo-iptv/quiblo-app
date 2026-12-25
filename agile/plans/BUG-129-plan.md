# BUG-129 Implementation Plan

## Approach

`MediaKind.labelRes`, which every other screen uses, and three strings for the buffer.

## Files Touched

- `app-tv/.../ui/settings/TvSettingsScreen.kt`, `app-tv/src/main/res/values/strings.xml`
- `TvSettingsOpensWithTheRemoteTest`
- `agile/items|plans|testing/BUG-129-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
