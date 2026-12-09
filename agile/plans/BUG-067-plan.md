# BUG-067 Implementation Plan

## Approach

1. `MainActivity`: a full-size `Surface(color = background)` around `ConsentGate` and
   `ProfileGate`. It sets `LocalContentColor` to `onBackground` for every gate, and the app's
   `Scaffold` below sets its own as before.
2. `ConsentScreens` and `ProfileChooser`: `safeDrawingPadding()` before the content padding.

## Files Touched

- `app/.../MainActivity.kt`, `app/.../ui/ConsentGate.kt`, `app/.../ui/ProfileGate.kt`
- `agile/items|plans|testing/BUG-067-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: a screen below that relied on a transparent window shows the background instead. None
  does: the app's `Scaffold` already paints the same colour.
- Rollback: revert the branch commit.
