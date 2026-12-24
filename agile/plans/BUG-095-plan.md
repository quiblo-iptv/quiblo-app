# BUG-095 Implementation Plan

## Approach

`SearchViewModel` watches the id of the active profile and calls its own `clear()` whenever it changes from
what it was when the view model was made. The id and not the profile, so an edit is not a change of person.

Tying the view model to the profile instead would clear it as well, at the price of a different key on
each screen that opens one, on both apps.

## Files Touched

- `feature/browse/.../SearchViewModel.kt`, `.../di/BrowseModule.kt`
- `feature/browse/.../SearchViewModelTest.kt`
- `agile/items|plans|testing/BUG-095-*`, `CHANGELOG.md`

## Risks & Rollback

- Coming back to the same profile through the chooser clears the search as well. That is a new visit.
- Rollback: revert the commit.
