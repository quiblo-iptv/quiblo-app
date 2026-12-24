# BUG-104 Implementation Plan

## Approach

1. The end of a live item goes to `reconnectEndedChannel()`, which closes what is left and hands it to
   `scheduleRetry`, the way every other loss is mended.
2. The count of attempts is put back to zero whenever a stream plays, which is right for a drop and would
   make this a loop. Ends that come less than 30 seconds after playing began are counted by themselves.
3. `play()` goes back to the start first when the engine is at the end.
4. `PlaybackState.holdsScreenOn` is asked by both apps, which used to decide for themselves.

## Files Touched

- `core/media/.../Media3PlayerController.kt`, `.../PlayerController.kt`, `.../StreamThatEndsTest.kt` (new)
- `feature/player/.../PlayerScreen.kt`, `app-tv/.../TvPlayerScreen.kt`
- `agile/items|plans|testing/BUG-104-*`, `CHANGELOG.md`

## Risks & Rollback

- A channel that truly goes off the air is tried three more times before the error. That is six to nine
  seconds, and an error in place of a still picture.
- Rollback: revert the commit.
