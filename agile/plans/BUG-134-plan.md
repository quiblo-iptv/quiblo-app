# BUG-134 Implementation Plan

## Approach

`PlayerViewModel.load` calls `rememberPosition` and `recordOccasion` when there is a title already. The new
`PlayingItem` goes to `prepare`, which sets it in the same step as `prepared`. Where a title was chosen from is part of
it, so that it cannot be the next one's either.

## Files Touched

- `feature/player/src/main/kotlin/dev/quiblo/feature/player/PlayerViewModel.kt`
- `feature/player/src/test/kotlin/dev/quiblo/feature/player/PlayerResumeWriteTest.kt`
- `agile/items|plans|testing/BUG-134-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
