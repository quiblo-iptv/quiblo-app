# BUG-138 Implementation Plan

## Approach

`List<Source>.active()` in `:core:model` is the one place that says which source is on the screens. The four places
that took the first of the list ask it. `Sources.active()` does the same on the web, and shows the source again when
a load made another one the active one.

## Files Touched

- `core/model/src/main/kotlin/dev/quiblo/core/model/Media.kt`
- `CatalogueWarmup.kt`, `BrowseViewModel.kt`, `SearchViewModel.kt`, `SettingsViewModel.kt`
- `web/src/core/sources.ts`
- `ActiveSourceTest.kt`, `web/test/core/sources.test.ts`
- `agile/items|plans|testing/BUG-138-*`, `CHANGELOG.md`

## Risks & Rollback

- No change of the schema. Rollback: revert the commit.
