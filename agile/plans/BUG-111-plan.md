# BUG-111 Implementation Plan

## Approach

One line where the engine is built: `setHandleAudioBecomingNoisy(true)`. The listener is the engine's own and
exists only while something plays. No permission is needed.

## Files Touched

- `core/media/.../Media3PlayerController.kt`, `.../PausedStaysPausedTest.kt`
- `agile/items|plans|testing/BUG-111-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
