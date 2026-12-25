# BUG-132 Implementation Plan

## Approach

Both places that release the engine and build another clear what it had put on the screen.

## Files Touched

- `core/media/src/main/kotlin/dev/quiblo/core/media/Media3PlayerController.kt`
- `core/media/src/test/kotlin/dev/quiblo/core/media/LastLineGoesWithTheFilmTest.kt` (new), `EngineFixture.kt`
- `agile/items|plans|testing/BUG-132-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
