# BUG-101 Implementation Plan

## Approach

Take *play* out of `restart()` and put it in `retry()`, the only caller that is a person's request.

The controller had no test of its own, because it builds its engine itself. `EngineFixture` gives it one that
a test can drive, with nothing in the controller changed for the sake of it. It needs an Android to build
on, so `:core:media`'s tests take Robolectric, which `:core:database` and both apps already use. No library
is added to what ships.

## Files Touched

- `core/media/.../Media3PlayerController.kt`
- `core/media/.../EngineFixture.kt`, `.../PausedStaysPausedTest.kt` (new), `core/media/build.gradle.kts`
- `agile/items|plans|testing/BUG-101-*`, `CHANGELOG.md`

## Risks & Rollback

- An engine paused by the system, for a call, is no longer started early by a retry. That is the same rule.
- Rollback: revert the commit.
