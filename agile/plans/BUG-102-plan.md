# BUG-102 Implementation Plan

## Approach

1. `Media3PlayerController.seekTo` publishes the position it was given, inside the film's length. The engine
   says the same as soon as it is next looked at.
2. The phone's timeline moves to `SeekBar`, which keeps the finger's place to itself until it lifts.
3. The controls' timer does not run while a finger is on the bar. Before, losing the bar in the middle of a
   drag cost nothing, because every step had already been sent.

## Files Touched

- `core/media/.../Media3PlayerController.kt`, `.../SeekIsShownAtOnceTest.kt` (new)
- `feature/player/.../SeekBar.kt` (new), `.../PlayerScreen.kt`, `.../SeekBarTest.kt` (new)
- `agile/items|plans|testing/BUG-102-*`, `CHANGELOG.md`

## Risks & Rollback

- The film no longer moves under the finger. Over a network it did not show anything until the end anyway.
- Rollback: revert the commit.
