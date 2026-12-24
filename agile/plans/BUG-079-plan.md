# BUG-079 Implementation Plan

## Approach

The one part of the engine told which file a load was for is its load error policy. The controller wraps
the policy it already chooses, changes none of its answers, and keeps the error when the file was a
subtitle. When the player then reports a failure, it carries that same object if it was about it.

## Files Touched

- `core/media/.../Media3PlayerController.kt`, `…/PlaybackDecisions.kt`, `…/PlayerController.kt`
- `core/media/.../SubtitleFailure.kt` (new), `core/media/.../SubtitleFailureTest.kt` (new)
- `agile/items|plans|testing/BUG-079-*`, `CHANGELOG.md`

## Risks & Rollback

- If an engine update stopped handing on the same object, a dead subtitle would stop its film again.
  Step 4 of the sweep is the check, and belongs with every update of Media3.
- Rollback: revert the commit.
