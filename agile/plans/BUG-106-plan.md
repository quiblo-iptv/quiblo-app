# BUG-106 Implementation Plan

## Approach

`PlayerViewModel.placeIn(item)` is asked by all three. A film that has played answers with its position, zero
included, so a viewer who went back to 0:00 stays there. One that has not answers with where it was going.

## Files Touched

- `feature/player/.../PlayerViewModel.kt`, `.../PlayerOffersPanelSubtitlesTest.kt`
- `agile/items|plans|testing/BUG-106-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
