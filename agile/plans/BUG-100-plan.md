# BUG-100 Implementation Plan

## Approach

The phone's player screen saves that it has opened its title. The flag is false on a new press of play and
true on a screen being put back, and `PlayerViewModel.load` takes it as `isRestored`.

Keeping the same fact in the view model's saved state was the other way. On the television that view model
belongs to the activity, so after a restart a new press of **Start from beginning** on the same film would
have looked like the old one.

## Files Touched

- `feature/player/.../PlayerViewModel.kt`, `.../PlayerScreen.kt`
- `feature/player/.../PlayerResumeWriteTest.kt`
- `agile/items|plans|testing/BUG-100-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
