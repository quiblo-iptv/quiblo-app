# BUG-121 Implementation Plan

## Approach

The requester goes to *Add profile* when the list is empty, and `insistOnFocus`, which the rest of the app uses for
a tile that is not laid out yet, asks again whenever the list goes from empty to not.

## Files Touched

- `app-tv/.../ui/profiles/TvProfileScreen.kt`, `TvProfileFocusTest` (new)
- `agile/items|plans|testing/BUG-121-*`, `CHANGELOG.md`

## Risks & Rollback

- The list is empty for a moment on every launch, so the focus is on *Add profile* for that moment.
- Rollback: revert the commit.
