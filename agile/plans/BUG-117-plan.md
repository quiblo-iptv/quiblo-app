# BUG-117 Implementation Plan

## Approach

`Modifier.downLandsOn(button)` makes the row a focus group that answers where a Down lands. It is one function in
`ui/common`, because a copy in each form is how a fix reaches four of the five.

## Files Touched

- `app-tv/.../ui/common/TvFormButtons.kt` (new)
- `app-tv/.../ui/sources/TvAddSourceForm.kt`, `profiles/TvProfileScreen.kt`, `settings/TvSettingsScreen.kt`
- `app-tv/.../ui/common/TvFormButtonsTest.kt` (new)
- `agile/items|plans|testing/BUG-117-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
