# BUG-108 Implementation Plan

## Approach

1. `PlaybackState.wantsToPlay` is set from the engine's own record of it.
2. `isPlayingOrStarting` is what the button is drawn from on both apps, and what `togglePlayPause` changes.
   Pausing during a stall now pauses.
3. `isUnderWay` is what the controls time out by. It is not true before the first picture, so a viewer waiting
   for a channel still sees which one.
4. The engine's *stopped* is not passed on while the screen is saying *failed* or *waiting*. `stop()`, the one
   case where it should be, says so itself.

## Files Touched

- `core/media/.../PlayerController.kt`, `.../Media3PlayerController.kt`
- `feature/player/.../PlayerScreen.kt`, `.../PlayerViewModel.kt`, `app-tv/.../TvPlayerScreen.kt`
- `StalledIsStillPlayingTest` (new), `EngineFixture`
- `agile/items|plans|testing/BUG-108-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
