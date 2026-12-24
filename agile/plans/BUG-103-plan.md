# BUG-103 Implementation Plan

## Approach

`heroFor(sourceId)` leaves out every title whose playlist is not that one. Nothing else is needed: an empty
slider is already chosen again as soon as there is something to choose from.

## Files Touched

- `feature/browse/.../BrowseViewModel.kt`, `.../BrowseViewModelTest.kt`
- `agile/items|plans|testing/BUG-103-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
