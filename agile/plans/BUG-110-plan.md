# BUG-110 Implementation Plan

## Approach

`PagingData.from` is given the states of a finished list. Since the screen now believes it, the list is not
handed over at all while it is still being read, or *nothing here* would flash up before the first answer.

## Files Touched

- `feature/browse/.../BrowseViewModel.kt`, `.../FavouritesListTest.kt` (new)
- `agile/items|plans|testing/BUG-110-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
